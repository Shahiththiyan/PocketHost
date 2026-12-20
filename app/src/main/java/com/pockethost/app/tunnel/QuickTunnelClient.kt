package com.pockethost.app.tunnel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class QuickTunnelApiResponse(
    val success: Boolean = false,
    val result: QuickTunnelResult? = null,
    val errors: List<QuickTunnelApiError> = emptyList()
)

@Serializable
data class QuickTunnelResult(
    val id: String,
    val name: String = "",
    val hostname: String,
    @SerialName("account_tag")
    val accountTag: String = "",
    val secret: String
)

@Serializable
data class QuickTunnelApiError(
    val code: Int = 0,
    val message: String = ""
)

@Serializable
data class CloudflaredCredentialsFile(
    @SerialName("AccountTag")
    val accountTag: String,
    @SerialName("TunnelID")
    val tunnelId: String,
    @SerialName("TunnelSecret")
    val tunnelSecret: String
)

/**
 * Registers ephemeral Cloudflare Quick Tunnels via `https://api.trycloudflare.com/tunnel`
 * using OkHttp (Android native DNS + TLS) and formats credentials/config files for `cloudflared`.
 */
class QuickTunnelClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    companion object {
        const val QUICK_TUNNEL_API_URL = "https://api.trycloudflare.com/tunnel"
        private const val MAX_RESPONSE_BYTES = 64L * 1024L

        private val UUID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        private val TRYCLOUDFLARE_HOST_REGEX =
            Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.trycloudflare\\.com$")

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        fun parseResponse(body: String): QuickTunnelResult {
            val parsed = json.decodeFromString<QuickTunnelApiResponse>(body)
            if (!parsed.success || parsed.result == null) {
                val errDetail = parsed.errors.joinToString("; ") { "${it.code}: ${it.message}" }
                    .ifBlank { "Unknown Quick Tunnel API error" }
                throw IOException("Quick Tunnel registration failed: $errDetail")
            }
            if (parsed.result.hostname.isBlank() || parsed.result.id.isBlank() || parsed.result.secret.isBlank()) {
                throw IOException("Quick Tunnel API returned incomplete tunnel credentials")
            }
            val normalizedHost = parsed.result.hostname.trim().lowercase()
            if (!UUID_REGEX.matches(parsed.result.id.trim())) {
                throw IOException("Quick Tunnel API returned an invalid tunnel ID format")
            }
            if (!TRYCLOUDFLARE_HOST_REGEX.matches(normalizedHost)) {
                throw IOException("Quick Tunnel API returned an unexpected hostname")
            }
            return parsed.result.copy(
                id = parsed.result.id.trim(),
                hostname = normalizedHost
            )
        }

        fun buildCredentialsJson(tunnel: QuickTunnelResult): String {
            val creds = CloudflaredCredentialsFile(
                accountTag = tunnel.accountTag,
                tunnelId = tunnel.id,
                tunnelSecret = tunnel.secret
            )
            return json.encodeToString(creds)
        }

        fun buildConfigYaml(
            tunnelId: String,
            credentialsFilePath: String,
            localPort: Int
        ): String {
            val escapedCredsPath = credentialsFilePath.replace("\\", "/")
            return buildString {
                appendLine("tunnel: $tunnelId")
                appendLine("credentials-file: $escapedCredsPath")
                appendLine("ingress:")
                appendLine("  - service: http://127.0.0.1:$localPort")
            }
        }
    }

    suspend fun registerQuickTunnel(): QuickTunnelResult = withContext(Dispatchers.IO) {
        val emptyJsonBody = "{}".toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(QUICK_TUNNEL_API_URL)
            .post(emptyJsonBody)
            .header("Accept", "application/json")
            .header("User-Agent", "cloudflared/android-pockethost")
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.peekBody(MAX_RESPONSE_BYTES).string()
            if (!response.isSuccessful) {
                throw IOException("TryCloudflare HTTP ${response.code}: ${body.take(240)}")
            }
            parseResponse(body)
        }
    }
}
