package com.pockethost.app.tunnel

import android.content.Context
import com.pockethost.app.data.HostRepository
import com.pockethost.app.data.LogCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages the lifecycle of the bundled `libcloudflared.so` native executable extracted to
 * `applicationInfo.nativeLibraryDir` for Cloudflare Quick Tunnels and Named (Custom Domain) Tunnels.
 */
class CloudflaredManager(
    private val context: Context,
    private val repository: HostRepository,
    private val edgeDnsResolver: EdgeDnsResolver = EdgeDnsResolver(),
    private val quickTunnelClient: QuickTunnelClient = QuickTunnelClient()
) {
    companion object {
        private const val BINARY_NAME = "libcloudflared.so"
        private const val QUICK_CREDS_FILE = "quick_tunnel_creds.json"
        private const val QUICK_CONFIG_FILE = "quick_tunnel_config.yml"
        private val TOKEN_LOG_REDACT_REGEX = Regex("eyJ[A-Za-z0-9+/=_-]{20,}")

        fun getBinaryFile(context: Context): File =
            File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)

        fun isBinaryAvailable(context: Context): Boolean {
            val file = getBinaryFile(context)
            return file.exists() && file.canExecute()
        }
    }

    @Volatile
    private var process: Process? = null
    private var monitorJob: Job? = null
    private var dnsWaitJob: Job? = null
    private val intentionalStop = AtomicBoolean(false)

    suspend fun startQuickTunnel(
        scope: CoroutineScope,
        localPort: Int,
        onPublicUrlReady: (String) -> Unit,
        onConnected: () -> Unit,
        onUnexpectedExit: (exitCode: Int, isFatalAuthError: Boolean) -> Unit
    ) {
        stop()
        val binary = requireBinary()

        repository.log(LogCategory.TUNNEL, "Resolving Cloudflare edge IPs via Android DNS...")
        val edgeEndpoints = edgeDnsResolver.resolveEdgeEndpoints()
        if (edgeEndpoints.isEmpty()) {
            throw IOException("Failed to resolve Cloudflare edge DNS (check internet connection)")
        }
        repository.log(LogCategory.TUNNEL, "Resolved ${edgeEndpoints.size} edge IPs: ${edgeEndpoints.joinToString(", ")}")

        repository.log(LogCategory.TUNNEL, "Registering temporary tunnel via api.trycloudflare.com...")
        val quickTunnel = quickTunnelClient.registerQuickTunnel()
        val publicUrl = "https://${quickTunnel.hostname}"
        repository.log(LogCategory.TUNNEL, "Assigned Quick Tunnel URL: $publicUrl")
        onPublicUrlReady(publicUrl)

        val credsFile = File(context.cacheDir, QUICK_CREDS_FILE)
        val configFile = File(context.cacheDir, QUICK_CONFIG_FILE)
        withContext(Dispatchers.IO) {
            writeOwnerOnlyFile(credsFile, QuickTunnelClient.buildCredentialsJson(quickTunnel))
            writeOwnerOnlyFile(
                configFile,
                QuickTunnelClient.buildConfigYaml(
                    tunnelId = quickTunnel.id,
                    credentialsFilePath = credsFile.absolutePath,
                    localPort = localPort
                )
            )
        }

        val command = buildList {
            add(binary.absolutePath)
            add("tunnel")
            add("--no-autoupdate")
            add("--protocol")
            add("http2")
            add("--metrics")
            add("127.0.0.1:0")
            edgeEndpoints.forEach { endpoint ->
                add("--edge")
                add(endpoint)
            }
            add("--config")
            add(configFile.absolutePath)
            add("run")
            add(quickTunnel.id)
        }

        launchProcess(
            scope = scope,
            command = command,
            publicHostname = quickTunnel.hostname,
            secretToRedact = quickTunnel.secret,
            onConnected = onConnected,
            onUnexpectedExit = onUnexpectedExit
        )
    }

    suspend fun startNamedTunnel(
        scope: CoroutineScope,
        rawToken: String,
        customDomainUrl: String?,
        onConnected: () -> Unit,
        onUnexpectedExit: (exitCode: Int, isFatalAuthError: Boolean) -> Unit
    ) {
        stop()
        val binary = requireBinary()

        val cleanToken = TunnelTokenParser.extractToken(rawToken)
        if (!TunnelTokenParser.isValidToken(cleanToken)) {
            throw IllegalArgumentException("Invalid Cloudflare Tunnel Token. Paste the token from Cloudflare Zero Trust.")
        }

        repository.log(LogCategory.TUNNEL, "Resolving Cloudflare edge IPs via Android DNS...")
        val edgeEndpoints = edgeDnsResolver.resolveEdgeEndpoints()
        if (edgeEndpoints.isEmpty()) {
            throw IOException("Failed to resolve Cloudflare edge DNS (check internet connection)")
        }
        repository.log(LogCategory.TUNNEL, "Resolved ${edgeEndpoints.size} edge IPs: ${edgeEndpoints.joinToString(", ")}")
        repository.log(LogCategory.TUNNEL, "Starting Cloudflare Custom Domain tunnel (token via secure env)...")

        val command = buildList {
            add(binary.absolutePath)
            add("tunnel")
            add("--no-autoupdate")
            add("--protocol")
            add("http2")
            add("--metrics")
            add("127.0.0.1:0")
            edgeEndpoints.forEach { endpoint ->
                add("--edge")
                add(endpoint)
            }
            add("run")
        }

        launchProcess(
            scope = scope,
            command = command,
            extraEnv = mapOf("TUNNEL_TOKEN" to cleanToken),
            publicHostname = TunnelTokenParser.extractHost(customDomainUrl),
            secretToRedact = cleanToken,
            onConnected = onConnected,
            onUnexpectedExit = onUnexpectedExit
        )
    }

    fun stop() {
        intentionalStop.set(true)
        dnsWaitJob?.cancel()
        dnsWaitJob = null
        monitorJob?.cancel()
        monitorJob = null

        val proc = process
        process = null
        if (proc != null) {
            try {
                proc.destroy()
                if (!proc.waitFor(500L, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                }
                repository.log(LogCategory.TUNNEL, "cloudflared process stopped")
            } catch (t: Throwable) {
                repository.log(LogCategory.ERROR, "Error stopping cloudflared: ${t.message}")
            }
        }
        cleanupTempFiles()
    }

    private fun requireBinary(): File {
        val binary = getBinaryFile(context)
        if (!binary.exists()) {
            throw IOException(
                "libcloudflared.so not found in ${context.applicationInfo.nativeLibraryDir}. " +
                    "Run scripts/download-cloudflared.ps1 and rebuild the APK."
            )
        }
        if (!binary.canExecute()) {
            throw IOException(
                "libcloudflared.so is not executable. Ensure packaging.jniLibs.useLegacyPackaging = true."
            )
        }
        return binary
    }

    private fun launchProcess(
        scope: CoroutineScope,
        command: List<String>,
        extraEnv: Map<String, String> = emptyMap(),
        publicHostname: String? = null,
        secretToRedact: String?,
        onConnected: () -> Unit,
        onUnexpectedExit: (exitCode: Int, isFatalAuthError: Boolean) -> Unit
    ) {
        intentionalStop.set(false)
        val builder = ProcessBuilder(command).apply {
            redirectErrorStream(true)
            directory(context.cacheDir)
            environment().apply {
                put("HOME", context.filesDir.absolutePath)
                put("TMPDIR", context.cacheDir.absolutePath)
                put("SSL_CERT_DIR", "/system/etc/security/cacerts")
                put("NO_AUTOUPDATE", "true")
                putAll(extraEnv)
            }
        }

        val spawned = builder.start()
        process = spawned

        monitorJob = scope.launch(Dispatchers.IO) {
            var connectedNotified = false
            var fatalAuthError = false
            try {
                BufferedReader(InputStreamReader(spawned.inputStream)).use { reader ->
                    while (true) {
                        val rawLine = reader.readLine() ?: break
                        val partiallyRedacted = if (!secretToRedact.isNullOrBlank()) {
                            rawLine.replace(secretToRedact, "[REDACTED]")
                        } else {
                            rawLine
                        }
                        val safeLine = partiallyRedacted.replace(TOKEN_LOG_REDACT_REGEX, "[REDACTED_TOKEN]")

                        if (safeLine.contains("Provided Tunnel token is not valid", ignoreCase = true) ||
                            safeLine.contains("invalid tunnel token", ignoreCase = true) ||
                            safeLine.contains("failed to decode tunnel token", ignoreCase = true) ||
                            safeLine.contains("Unauthorized: Invalid tunnel secret", ignoreCase = true)
                        ) {
                            fatalAuthError = true
                        }

                        val category = if (
                            safeLine.contains(" ERR ", ignoreCase = false) ||
                            safeLine.contains("error=", ignoreCase = true) ||
                            fatalAuthError
                        ) {
                            LogCategory.ERROR
                        } else {
                            LogCategory.TUNNEL
                        }
                        repository.log(category, safeLine)

                        if (!connectedNotified &&
                            safeLine.contains("Registered tunnel connection", ignoreCase = true)
                        ) {
                            connectedNotified = true
                            dnsWaitJob?.cancel()
                            dnsWaitJob = scope.launch(Dispatchers.IO) {
                                waitForDnsPropagation(publicHostname)
                                if (!intentionalStop.get() && process === spawned) {
                                    onConnected()
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                // Expected when process stream closes on stop()
            }

            val exitCode = try {
                spawned.waitFor()
            } catch (_: InterruptedException) {
                -1
            }

            if (!intentionalStop.get() && process === spawned) {
                repository.log(LogCategory.ERROR, "cloudflared exited unexpectedly (code=$exitCode)")
                onUnexpectedExit(exitCode, fatalAuthError)
            }
        }
    }

    private suspend fun waitForDnsPropagation(hostname: String?) {
        if (hostname.isNullOrBlank()) return
        // Give Cloudflare DNS a brief moment to propagate so tapping Open immediately doesn't cache NXDOMAIN
        repeat(6) { attempt ->
            if (intentionalStop.get()) return
            val resolved = runCatching {
                InetAddress.getByName(hostname)
            }.isSuccess
            if (resolved) {
                repository.log(LogCategory.TUNNEL, "Public DNS ready for $hostname")
                return
            }
            if (attempt == 0) {
                repository.log(LogCategory.TUNNEL, "Waiting for DNS propagation ($hostname)...")
            }
            delay(1_000L)
        }
    }

    private fun writeOwnerOnlyFile(file: File, content: String) {
        if (file.exists()) {
            file.delete()
        }
        file.createNewFile()
        file.setReadable(false, false)
        file.setWritable(false, false)
        file.setExecutable(false, false)
        file.setReadable(true, true)
        file.setWritable(true, true)
        file.writeText(content)
    }

    private fun cleanupTempFiles() {
        runCatching {
            val creds = File(context.cacheDir, QUICK_CREDS_FILE)
            if (creds.exists()) {
                val len = creds.length().coerceIn(0L, 64L * 1024L).toInt()
                if (len > 0) {
                    creds.writeBytes(ByteArray(len))
                }
                creds.delete()
            }
        }
        runCatching { File(context.cacheDir, QUICK_CONFIG_FILE).delete() }
    }
}
