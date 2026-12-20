package com.pockethost.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pockethost.app.MainActivity
import com.pockethost.app.PocketHostApp
import com.pockethost.app.R
import com.pockethost.app.data.HostConfig
import com.pockethost.app.data.LogCategory
import com.pockethost.app.data.ServerMode
import com.pockethost.app.data.ServiceStatus
import com.pockethost.app.data.SourceMode
import com.pockethost.app.server.LocalWebServer
import com.pockethost.app.tunnel.CloudflaredManager
import com.pockethost.app.tunnel.TunnelTokenParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import kotlin.math.min

/**
 * Persistent 24/7 ForegroundService hosting both the Ktor CIO static web server and
 * the Cloudflare Tunnel subprocess, protected by a partial WakeLock, WifiLock, and
 * automatic network-drop recovery.
 */
class HostForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.pockethost.app.action.START"
        const val ACTION_STOP = "com.pockethost.app.action.STOP"

        private const val NOTIFICATION_CHANNEL_ID = "pockethost_server_channel"
        private const val NOTIFICATION_ID = 1001
        private val BACKOFF_DELAYS_MS = longArrayOf(2_000L, 4_000L, 8_000L, 15_000L, 30_000L)

        fun start(context: Context) {
            val intent = Intent(context, HostForegroundService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, HostForegroundService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var webServer: LocalWebServer
    private lateinit var cloudflaredManager: CloudflaredManager
    private var networkWatchdog: NetworkWatchdog? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private var activeConfig: HostConfig? = null
    private var startJob: Job? = null
    private var restartJob: Job? = null
    @Volatile
    private var isStopping = false
    @Volatile
    private var backoffAttempt = 0

    private val app: PocketHostApp
        get() = application as PocketHostApp

    override fun onCreate() {
        super.onCreate()
        webServer = LocalWebServer(this, app.repository)
        cloudflaredManager = CloudflaredManager(this, app.repository)
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopHostingAndSelf()
                return START_NOT_STICKY
            }

            ACTION_START, null -> {
                promoteToForeground("Starting PocketHost...")
                startHosting()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        cleanupEverything(updateStoppedState = true)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startHosting() {
        startJob?.cancel()
        restartJob?.cancel()
        networkWatchdog?.stop()
        networkWatchdog = null
        cloudflaredManager.stop()
        webServer.stop()
        isStopping = false
        backoffAttempt = 0

        startJob = serviceScope.launch {
            val repo = app.repository
            val config = app.preferences.getCurrentConfig()
            activeConfig = config

            val binaryReady = CloudflaredManager.isBinaryAvailable(this@HostForegroundService)
            val effectiveMode = resolveEffectiveMode(config)

            repo.updateState {
                it.copy(
                    status = ServiceStatus.STARTING,
                    activeMode = effectiveMode,
                    activeSourceMode = config.sourceMode,
                    localUrl = null,
                    lanUrl = null,
                    publicUrl = null,
                    requestCount = 0L,
                    statusDetail = "Initializing server...",
                    cloudflaredBinaryReady = binaryReady
                )
            }

            if (effectiveMode != ServerMode.LOCAL_ONLY && !binaryReady) {
                failAndStop(
                    "libcloudflared.so is missing. Run scripts/download-cloudflared.ps1 and rebuild."
                )
                return@launch
            }

            if (effectiveMode == ServerMode.CUSTOM_DOMAIN && !TunnelTokenParser.isValidToken(config.tunnelToken)) {
                failAndStop("Please paste a valid Cloudflare Tunnel Token in Configuration first.")
                return@launch
            }

            if (config.sourceMode == SourceMode.PORT_FORWARD) {
                acquireLocks()
                val targetPort = config.targetBackendPort
                val targetUrl = "http://127.0.0.1:$targetPort"
                val backendReachable = isLocalPortOpen(targetPort)
                if (backendReachable) {
                    repo.log(LogCategory.SYSTEM, "Local backend detected on $targetUrl")
                } else {
                    repo.log(
                        LogCategory.SYSTEM,
                        "No listener on $targetUrl yet — start your Termux/Node/Python/PHP server on port $targetPort"
                    )
                }

                val customUrl = if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                    TunnelTokenParser.normalizeCustomDomainUrl(config.customDomainUrl)
                } else {
                    null
                }
                val connectingText = if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                    "Connecting Custom Domain tunnel → 127.0.0.1:$targetPort..."
                } else {
                    "Tunneling 127.0.0.1:$targetPort to Cloudflare Edge..."
                }

                repo.updateState {
                    it.copy(
                        status = ServiceStatus.CONNECTING_TUNNEL,
                        localUrl = targetUrl,
                        lanUrl = null,
                        publicUrl = customUrl,
                        statusDetail = connectingText
                    )
                }
                updateNotification(
                    if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                        "Connecting Custom Domain → 127.0.0.1:$targetPort"
                    } else {
                        "Connecting Tunnel → 127.0.0.1:$targetPort"
                    }
                )

                startNetworkWatchdog()
                launchTunnelOnce(config, effectiveMode, targetPort)
                return@launch
            }

            val rootUriString = config.rootUri
            if (rootUriString.isNullOrBlank()) {
                failAndStop("Please select a web root folder first.")
                return@launch
            }

            val rootTreeUri = Uri.parse(rootUriString)
            val rootDoc = androidx.documentfile.provider.DocumentFile.fromTreeUri(
                this@HostForegroundService,
                rootTreeUri
            )
            if (rootDoc == null || !rootDoc.exists() || !rootDoc.canRead()) {
                failAndStop("Cannot read selected folder. Please tap Choose to re-select your web root.")
                return@launch
            }

            acquireLocks()

            val bindHost = if (config.mode == ServerMode.LOCAL_ONLY) "0.0.0.0" else "127.0.0.1"
            try {
                webServer.start(bindHost, config.port, rootTreeUri, spaFallback = config.spaFallback)
            } catch (t: Throwable) {
                failAndStop("Failed to start local server on port ${config.port}: ${t.message}")
                return@launch
            }

            val localUrl = "http://127.0.0.1:${config.port}"
            val lanIp = findLanIpv4Address()
            val lanUrl = lanIp?.let { "http://$it:${config.port}" }

            if (config.mode == ServerMode.LOCAL_ONLY) {
                val activeDisplayUrl = lanUrl ?: localUrl
                repo.updateState {
                    it.copy(
                        status = ServiceStatus.RUNNING_LOCAL,
                        localUrl = localUrl,
                        lanUrl = lanUrl,
                        publicUrl = null,
                        statusDetail = "Serving on local network ($activeDisplayUrl)"
                    )
                }
                updateNotification("Local Only • $activeDisplayUrl")
                return@launch
            }

            // Quick Public HTTPS or Custom Domain tunnel mode
            val customUrl = if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                TunnelTokenParser.normalizeCustomDomainUrl(config.customDomainUrl)
            } else {
                null
            }
            repo.updateState {
                it.copy(
                    status = ServiceStatus.CONNECTING_TUNNEL,
                    localUrl = localUrl,
                    lanUrl = lanUrl,
                    publicUrl = customUrl,
                    statusDetail = if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                        "Connecting Custom Domain tunnel..."
                    } else {
                        "Connecting to Cloudflare Edge..."
                    }
                )
            }
            updateNotification(
                if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                    "Connecting Custom Domain Tunnel..."
                } else {
                    "Connecting Cloudflare Tunnel..."
                }
            )

            startNetworkWatchdog()
            launchTunnelOnce(config, effectiveMode, config.port)
        }
    }

    private fun resolveEffectiveMode(config: HostConfig): ServerMode {
        return if (config.sourceMode == SourceMode.PORT_FORWARD) {
            if (config.mode == ServerMode.CUSTOM_DOMAIN) {
                ServerMode.CUSTOM_DOMAIN
            } else {
                ServerMode.QUICK_TUNNEL
            }
        } else {
            config.mode
        }
    }

    private suspend fun launchTunnelOnce(
        config: HostConfig,
        effectiveMode: ServerMode,
        tunnelTargetPort: Int
    ) {
        val repo = app.repository
        try {
            if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                val normalizedDomain = TunnelTokenParser.normalizeCustomDomainUrl(config.customDomainUrl)
                cloudflaredManager.startNamedTunnel(
                    scope = serviceScope,
                    rawToken = config.tunnelToken,
                    customDomainUrl = normalizedDomain,
                    onConnected = {
                        backoffAttempt = 0
                        val detail = if (config.sourceMode == SourceMode.PORT_FORWARD) {
                            "Custom Domain tunnel active → 127.0.0.1:$tunnelTargetPort"
                        } else {
                            "Custom Domain HTTPS tunnel active"
                        }
                        repo.updateState {
                            it.copy(
                                status = ServiceStatus.LIVE_HTTPS,
                                publicUrl = normalizedDomain,
                                statusDetail = detail
                            )
                        }
                        updateNotification("Live Custom Domain • ${normalizedDomain ?: "Connected"}")
                    },
                    onUnexpectedExit = { _, isFatalAuthError ->
                        if (isFatalAuthError) {
                            failAndStop("Cloudflare rejected the Tunnel Token. Check or regenerate it in Cloudflare Zero Trust.")
                        } else {
                            scheduleTunnelRestart("Custom Domain tunnel exited unexpectedly")
                        }
                    }
                )
                return
            }

            cloudflaredManager.startQuickTunnel(
                scope = serviceScope,
                localPort = tunnelTargetPort,
                onPublicUrlReady = { url ->
                    repo.updateState {
                        it.copy(
                            publicUrl = url,
                            statusDetail = "Tunnel assigned, completing handshake..."
                        )
                    }
                    updateNotification("Connecting • $url")
                },
                onConnected = {
                    backoffAttempt = 0
                    val url = repo.runtimeState.value.publicUrl
                    val detail = if (config.sourceMode == SourceMode.PORT_FORWARD) {
                        "Forwarding public HTTPS → 127.0.0.1:$tunnelTargetPort"
                    } else {
                        "Public HTTPS tunnel active"
                    }
                    repo.updateState {
                        it.copy(
                            status = ServiceStatus.LIVE_HTTPS,
                            statusDetail = detail
                        )
                    }
                    updateNotification("Live HTTPS • ${url ?: "Connected"}")
                },
                onUnexpectedExit = { _, _ ->
                    scheduleTunnelRestart("Tunnel process exited unexpectedly")
                }
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            repo.log(LogCategory.ERROR, "Tunnel startup failed: ${t.message}")
            scheduleTunnelRestart(t.message ?: "Tunnel connection failed")
        }
    }

    private fun startNetworkWatchdog() {
        networkWatchdog?.stop()
        networkWatchdog = NetworkWatchdog(
            context = this,
            onNetworkLost = {
                if (!isStopping) {
                    app.repository.log(LogCategory.SYSTEM, "Network connection lost — waiting to reconnect...")
                    app.repository.updateState {
                        it.copy(
                            status = ServiceStatus.RECONNECTING,
                            statusDetail = "Network offline — waiting for connection..."
                        )
                    }
                    updateNotification("Network offline • Waiting...")
                }
            },
            onNetworkRestored = {
                if (!isStopping) {
                    app.repository.log(LogCategory.SYSTEM, "Network restored — restarting Cloudflare Tunnel...")
                    backoffAttempt = 0
                    scheduleTunnelRestart("Network changed/restored", immediateDelayMs = 1_500L)
                }
            }
        ).also { it.start() }
    }

    private fun scheduleTunnelRestart(reason: String, immediateDelayMs: Long? = null) {
        if (isStopping) return
        val config = activeConfig ?: return
        val effectiveMode = resolveEffectiveMode(config)
        if (effectiveMode == ServerMode.LOCAL_ONLY) return

        val tunnelTargetPort = if (config.sourceMode == SourceMode.PORT_FORWARD) {
            config.targetBackendPort
        } else {
            config.port
        }

        restartJob?.cancel()
        restartJob = serviceScope.launch {
            val delayMs = immediateDelayMs
                ?: BACKOFF_DELAYS_MS[min(backoffAttempt, BACKOFF_DELAYS_MS.lastIndex)]
            backoffAttempt++

            app.repository.updateState {
                it.copy(
                    status = ServiceStatus.RECONNECTING,
                    statusDetail = "Reconnecting in ${delayMs / 1000}s ($reason)"
                )
            }
            updateNotification("Reconnecting tunnel in ${delayMs / 1000}s...")
            app.repository.log(LogCategory.TUNNEL, "Restarting tunnel in ${delayMs / 1000}s ($reason)")

            cloudflaredManager.stop()
            delay(delayMs)
            if (!isStopping) {
                launchTunnelOnce(config, effectiveMode, tunnelTargetPort)
            }
        }
    }

    private fun failAndStop(message: String) {
        app.repository.log(LogCategory.ERROR, message)
        cleanupEverything(updateStoppedState = false)
        app.repository.updateState {
            it.copy(
                status = ServiceStatus.ERROR,
                statusDetail = message,
                publicUrl = null,
                localUrl = null,
                lanUrl = null
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopHostingAndSelf() {
        cleanupEverything(updateStoppedState = true)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanupEverything(updateStoppedState: Boolean) {
        isStopping = true
        startJob?.cancel()
        restartJob?.cancel()
        networkWatchdog?.stop()
        networkWatchdog = null
        cloudflaredManager.stop()
        webServer.stop()
        releaseLocks()

        if (updateStoppedState) {
            app.repository.updateState {
                it.copy(
                    status = ServiceStatus.STOPPED,
                    localUrl = null,
                    lanUrl = null,
                    publicUrl = null,
                    statusDetail = "Server is stopped"
                )
            }
        }
    }

    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "PocketHost::ServerWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        if (wifiLock?.isHeld != true) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(lockMode, "PocketHost::ServerWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null

        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun promoteToForeground(contentText: String) {
        val notification = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, HostForegroundService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle("PocketHost Web Server")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop Server", stopPending)
            .build()
    }

    private fun isLocalPortOpen(port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 400)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun findLanIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }
}
