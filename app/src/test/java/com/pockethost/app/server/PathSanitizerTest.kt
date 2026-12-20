package com.pockethost.app.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PathSanitizerTest {

    @Test
    fun `root path resolves to empty segment list`() {
        assertEquals(emptyList<String>(), PathSanitizer.toSafeSegments("/"))
        assertEquals(emptyList<String>(), PathSanitizer.toSafeSegments("/?foo=bar#top"))
    }

    @Test
    fun `normal nested paths and URL-encoded spaces decode cleanly`() {
        assertEquals(
            listOf("assets", "my image+1.png"),
            PathSanitizer.toSafeSegments("/assets/my%20image+1.png?v=2")
        )
    }

    @Test
    fun `traversal attacks, dotfiles, backslashes, and control characters are rejected`() {
        assertNull(PathSanitizer.toSafeSegments("/../etc/passwd"))
        assertNull(PathSanitizer.toSafeSegments("/assets/../../secret.txt"))
        assertNull(PathSanitizer.toSafeSegments("/%2e%2e/secret"))
        assertNull(PathSanitizer.toSafeSegments("/.env"))
        assertNull(PathSanitizer.toSafeSegments("/.git/config"))
        assertNull(PathSanitizer.toSafeSegments("/assets/.hidden"))
        assertNull(PathSanitizer.toSafeSegments("/foo\\bar"))
        assertNull(PathSanitizer.toSafeSegments("/%2fsecret"))
        assertNull(PathSanitizer.toSafeSegments("/index.html%00.png"))
        assertNull(PathSanitizer.toSafeSegments("/index.html\r\nInjected"))
    }

    @Test
    fun `excessively deep or overly long paths are rejected`() {
        val tooDeep = "/" + (1..20).joinToString("/") { "dir$it" }
        assertNull(PathSanitizer.toSafeSegments(tooDeep))
        val tooLong = "/" + "a".repeat(1200)
        assertNull(PathSanitizer.toSafeSegments(tooLong))
    }

    @Test
    fun `HTML escaping neutralizes reflected XSS payloads`() {
        val escaped = PathSanitizer.escapeHtml("/<script>alert('xss')</script>&\"test\"")
        assertFalse(escaped.contains("<script>"))
        assertTrue(escaped.contains("&lt;script&gt;"))
        assertTrue(escaped.contains("&#39;xss&#39;"))
        assertTrue(escaped.contains("&amp;&quot;test&quot;"))
    }

    @Test
    fun `log sanitization strips CRLF injection and caps length`() {
        val cleaned = PathSanitizer.sanitizeForLog("/ok\r\n20:00:00 [SYS] Fake log")
        assertFalse(cleaned.contains("\r"))
        assertFalse(cleaned.contains("\n"))
        assertTrue(PathSanitizer.sanitizeForLog("a".repeat(500)).length <= 256)
    }

    @Test
    fun `common web MIME types resolve accurately`() {
        assertEquals("text/html; charset=utf-8", PathSanitizer.detectMimeType("index.html"))
        assertEquals("text/css; charset=utf-8", PathSanitizer.detectMimeType("styles.css"))
        assertEquals("application/javascript; charset=utf-8", PathSanitizer.detectMimeType("app.mjs"))
        assertEquals("image/svg+xml", PathSanitizer.detectMimeType("logo.svg"))
        assertEquals("application/wasm", PathSanitizer.detectMimeType("core.wasm"))
        assertEquals("application/octet-stream", PathSanitizer.detectMimeType("unknown.binxyz"))
    }

    @Test
    fun `isLikelySpaRoute distinguishes client-side routes from static assets and unsafe paths`() {
        assertTrue(PathSanitizer.isLikelySpaRoute("/"))
        assertTrue(PathSanitizer.isLikelySpaRoute("/dashboard"))
        assertTrue(PathSanitizer.isLikelySpaRoute("/users/42/settings/"))
        assertFalse(PathSanitizer.isLikelySpaRoute("/assets/app.js"))
        assertFalse(PathSanitizer.isLikelySpaRoute("/images/hero.jpg"))
        assertFalse(PathSanitizer.isLikelySpaRoute("/.env"))
        assertFalse(PathSanitizer.isLikelySpaRoute("/../etc/passwd"))
    }

    @Test
    fun `RangeParser parses standard, open-ended, suffix, and invalid byte ranges`() {
        assertEquals(ByteRangeResult.None, RangeParser.parse(null, 1000L))
        assertEquals(ByteRangeResult.Valid(0L, 99L), RangeParser.parse("bytes=0-99", 1000L))
        assertEquals(ByteRangeResult.Valid(500L, 999L), RangeParser.parse("bytes=500-", 1000L))
        assertEquals(ByteRangeResult.Valid(750L, 999L), RangeParser.parse("bytes=-250", 1000L))
        assertEquals(ByteRangeResult.Valid(50L, 999L), RangeParser.parse("bytes=50-9999", 1000L))
        assertEquals(ByteRangeResult.None, RangeParser.parse("bytes=0-10, 20-30", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, RangeParser.parse("bytes=1000-1200", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, RangeParser.parse("bytes=500-200", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, RangeParser.parse("bytes=-0", 1000L))
    }

    @Test
    fun `directoryRedirectLocation appends trailing slash safely and blocks open redirects or CRLF`() {
        assertNull(PathSanitizer.directoryRedirectLocation("/"))
        assertNull(PathSanitizer.directoryRedirectLocation("/site1/"))
        assertNull(PathSanitizer.directoryRedirectLocation("/../secret"))
        assertNull(PathSanitizer.directoryRedirectLocation("/site1?a=1\r\nSet-Cookie: pwn=1"))
        assertEquals("/site1/", PathSanitizer.directoryRedirectLocation("/site1"))
        // Protocol-relative //evil.com MUST be normalized to a single leading slash, never //evil.com/
        assertEquals("/evil.com/", PathSanitizer.directoryRedirectLocation("//evil.com"))
        assertEquals("/a/b/?tab=2", PathSanitizer.directoryRedirectLocation("/a/b?tab=2#section"))
        assertEquals(ByteRangeResult.None, RangeParser.parse("bytes=" + "0".repeat(200), 1000L))
    }
}
