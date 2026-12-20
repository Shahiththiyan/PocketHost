package com.pockethost.app.tunnel

import java.net.URI

/**
 * Pure-Kotlin parsing and validation helpers for Cloudflare Zero Trust Tunnel Tokens
 * and optional user-entered custom domain display URLs.
 */
object TunnelTokenParser {

    private val TOKEN_PATTERN = Regex("^[A-Za-z0-9+/=_-]{20,}$")
    private val TOKEN_EQUALS_PATTERN = Regex("--token=([^\\s\"']+)")
    private val WHITESPACE_PATTERN = Regex("\\s+")

    /**
     * Extracts a clean Cloudflare Tunnel Token whether the user pasted the raw token
     * (`eyJh...`) or the full command copied from the Cloudflare Zero Trust dashboard
     * (e.g., `cloudflared service install eyJh...` or `cloudflared tunnel run --token eyJh...`).
     */
    fun extractToken(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        // Handle `--token=<TOKEN>` form
        val equalsMatch = TOKEN_EQUALS_PATTERN.find(trimmed)
        if (equalsMatch != null) {
            return unquote(equalsMatch.groupValues[1])
        }

        // Split by whitespace and pick token after `--token` or `install`
        val parts = trimmed.split(WHITESPACE_PATTERN).filter { it.isNotEmpty() }
        val tokenFlagIndex = parts.indexOf("--token")
        if (tokenFlagIndex >= 0 && tokenFlagIndex + 1 < parts.size) {
            return unquote(parts[tokenFlagIndex + 1])
        }

        val installIndex = parts.indexOf("install")
        if (installIndex >= 0 && installIndex + 1 < parts.size) {
            return unquote(parts[installIndex + 1])
        }

        // Otherwise treat single-token input (stripped of surrounding quotes) as the token
        return if (parts.size == 1) unquote(parts[0]) else ""
    }

    fun isValidToken(raw: String): Boolean {
        val extracted = extractToken(raw)
        return TOKEN_PATTERN.matches(extracted)
    }

    /**
     * Normalizes an optional custom domain input (e.g. `mysite.com` or `https://app.mysite.com`)
     * into a safe `https://` or `http://` URL for display, copying, opening, and QR codes.
     * Returns `null` if blank or unsafe (e.g. `javascript:` scheme or invalid host).
     */
    fun normalizeCustomDomainUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 }) return null

        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null

        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty() || !host.contains('.')) return null

        return candidate
    }

    fun extractHost(normalizedUrl: String?): String? {
        if (normalizedUrl.isNullOrBlank()) return null
        return runCatching { URI(normalizedUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun unquote(value: String): String =
        value.trim().trim('"', '\'')
}
