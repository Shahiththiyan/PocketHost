package com.pockethost.app.tunnel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelTokenParserTest {

    private val sampleToken = "eyJhIjoiYWJjZGVmMTIzNDU2Nzg5MCIsInQiOiIxMTExMTExMS0yMjIyLTMzMzMtNDQ0NC01NTU1NTU1NTU1NTUiLCJzIjoiU2VjcmV0VG9rZW5WYWx1ZTEyMzQ1In0="

    @Test
    fun `extractToken accepts raw base64 token`() {
        assertEquals(sampleToken, TunnelTokenParser.extractToken("  $sampleToken  "))
        assertTrue(TunnelTokenParser.isValidToken(sampleToken))
    }

    @Test
    fun `extractToken strips cloudflared service install command`() {
        val pasted = "sudo cloudflared service install $sampleToken"
        assertEquals(sampleToken, TunnelTokenParser.extractToken(pasted))
        assertTrue(TunnelTokenParser.isValidToken(pasted))
    }

    @Test
    fun `extractToken strips cloudflared tunnel run --token command`() {
        val pastedSpace = "cloudflared tunnel run --token $sampleToken"
        val pastedEquals = "cloudflared tunnel run --token=$sampleToken"
        assertEquals(sampleToken, TunnelTokenParser.extractToken(pastedSpace))
        assertEquals(sampleToken, TunnelTokenParser.extractToken(pastedEquals))
        assertTrue(TunnelTokenParser.isValidToken(pastedSpace))
        assertTrue(TunnelTokenParser.isValidToken(pastedEquals))
    }

    @Test
    fun `isValidToken rejects blank short or malformed tokens`() {
        assertFalse(TunnelTokenParser.isValidToken(""))
        assertFalse(TunnelTokenParser.isValidToken("short"))
        assertFalse(TunnelTokenParser.isValidToken("two words here"))
        assertFalse(TunnelTokenParser.isValidToken("bad;injection$(whoami)1234567890"))
    }

    @Test
    fun `normalizeCustomDomainUrl prepends https and validates safely`() {
        assertEquals("https://mysite.com", TunnelTokenParser.normalizeCustomDomainUrl("mysite.com"))
        assertEquals("https://app.mysite.com", TunnelTokenParser.normalizeCustomDomainUrl("  https://app.mysite.com/ "))
        assertEquals("http://sub.example.org", TunnelTokenParser.normalizeCustomDomainUrl("http://sub.example.org"))
        assertEquals("app.mysite.com", TunnelTokenParser.extractHost("https://app.mysite.com"))
    }

    @Test
    fun `normalizeCustomDomainUrl rejects unsafe schemes and invalid hosts`() {
        assertNull(TunnelTokenParser.normalizeCustomDomainUrl(""))
        assertNull(TunnelTokenParser.normalizeCustomDomainUrl("javascript:alert(1)"))
        assertNull(TunnelTokenParser.normalizeCustomDomainUrl("file:///etc/passwd"))
        assertNull(TunnelTokenParser.normalizeCustomDomainUrl("localhost"))
        assertNull(TunnelTokenParser.normalizeCustomDomainUrl("my site.com"))
    }
}
