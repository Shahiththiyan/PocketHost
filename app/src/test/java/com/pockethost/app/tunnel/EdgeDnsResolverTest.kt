package com.pockethost.app.tunnel

import org.junit.Assert.assertEquals
import org.junit.Test

class EdgeDnsResolverTest {

    @Test
    fun `formats IPv4 and IPv6 edge endpoints with port 7844`() {
        assertEquals(
            "198.41.192.107:7844",
            EdgeDnsResolver.formatEdgeEndpoint("198.41.192.107", isIpv6 = false)
        )
        assertEquals(
            "[2606:4700:a0::1]:7844",
            EdgeDnsResolver.formatEdgeEndpoint("2606:4700:a0::1%wlan0", isIpv6 = true)
        )
    }

    @Test
    fun `interleaves region endpoints and deduplicates up to maxTotal`() {
        val region1 = listOf("198.41.192.7:7844", "198.41.192.47:7844", "198.41.192.67:7844")
        val region2 = listOf("198.41.200.13:7844", "198.41.192.7:7844", "198.41.200.23:7844")

        val selected = EdgeDnsResolver.selectBalancedEndpoints(
            regionLists = listOf(region1, region2),
            maxTotal = 4
        )

        assertEquals(
            listOf(
                "198.41.192.7:7844",
                "198.41.200.13:7844",
                "198.41.192.47:7844",
                "198.41.192.67:7844"
            ),
            selected
        )
    }
}
