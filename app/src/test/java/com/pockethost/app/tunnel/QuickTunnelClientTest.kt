package com.pockethost.app.tunnel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class QuickTunnelClientTest {

    @Test
    fun `parses valid trycloudflare API response and generates credentials and config`() {
        val sampleJson = """
            {
              "success": true,
              "result": {
                "id": "11111111-2222-3333-4444-555555555555",
                "name": "quick-tunnel",
                "hostname": "sunny-river-demo.trycloudflare.com",
                "account_tag": "abcdef123456",
                "secret": "c2VjcmV0LWJhc2U2NA=="
              },
              "errors": []
            }
        """.trimIndent()

        val tunnel = QuickTunnelClient.parseResponse(sampleJson)
        assertEquals("11111111-2222-3333-4444-555555555555", tunnel.id)
        assertEquals("sunny-river-demo.trycloudflare.com", tunnel.hostname)
        assertEquals("abcdef123456", tunnel.accountTag)
        assertEquals("c2VjcmV0LWJhc2U2NA==", tunnel.secret)

        val credsJson = QuickTunnelClient.buildCredentialsJson(tunnel)
        assertTrue(credsJson.contains("\"AccountTag\":\"abcdef123456\""))
        assertTrue(credsJson.contains("\"TunnelID\":\"11111111-2222-3333-4444-555555555555\""))
        assertTrue(credsJson.contains("\"TunnelSecret\":\"c2VjcmV0LWJhc2U2NA==\""))

        val yaml = QuickTunnelClient.buildConfigYaml(
            tunnelId = tunnel.id,
            credentialsFilePath = "/data/user/0/com.pockethost.app/cache/quick_tunnel_creds.json",
            localPort = 8080
        )
        assertTrue(yaml.contains("tunnel: 11111111-2222-3333-4444-555555555555"))
        assertTrue(yaml.contains("credentials-file: /data/user/0/com.pockethost.app/cache/quick_tunnel_creds.json"))
        assertTrue(yaml.contains("- service: http://127.0.0.1:8080"))
    }

    @Test(expected = IOException::class)
    fun `throws IOException on unsuccessful trycloudflare API response`() {
        val errorJson = """
            {
              "success": false,
              "result": null,
              "errors": [{"code": 1001, "message": "rate limited"}]
            }
        """.trimIndent()

        QuickTunnelClient.parseResponse(errorJson)
    }

    @Test(expected = IOException::class)
    fun `rejects non-UUID tunnel ID to prevent YAML or CLI flag injection`() {
        val maliciousJson = """
            {
              "success": true,
              "result": {
                "id": "--metrics 0.0.0.0:9999\ningress: evil",
                "hostname": "demo-test.trycloudflare.com",
                "account_tag": "abc",
                "secret": "c2VjcmV0"
              },
              "errors": []
            }
        """.trimIndent()

        QuickTunnelClient.parseResponse(maliciousJson)
    }

    @Test(expected = IOException::class)
    fun `rejects unexpected non-trycloudflare hostname`() {
        val maliciousJson = """
            {
              "success": true,
              "result": {
                "id": "11111111-2222-3333-4444-555555555555",
                "hostname": "evil.example.com",
                "account_tag": "abc",
                "secret": "c2VjcmV0"
              },
              "errors": []
            }
        """.trimIndent()

        QuickTunnelClient.parseResponse(maliciousJson)
    }
}
