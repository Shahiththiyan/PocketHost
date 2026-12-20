package com.pockethost.app.tunnel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Resolves Cloudflare Tunnel edge endpoints using Android's native Bionic DNS stack.
 * Passing the resolved IPs to cloudflared via `--edge <ip>:7844` bypasses Go's DNS
 * lookup bug on Android (where `/etc/resolv.conf` is absent and `[::1]:53` fails).
 */
class EdgeDnsResolver {

    companion object {
        const val EDGE_PORT = 7844
        val EDGE_HOSTNAMES = listOf(
            "region1.v2.argotunnel.com",
            "region2.v2.argotunnel.com"
        )

        fun formatEdgeEndpoint(hostAddress: String, isIpv6: Boolean, port: Int = EDGE_PORT): String {
            val cleaned = hostAddress.substringBefore('%').trim()
            return if (isIpv6) "[$cleaned]:$port" else "$cleaned:$port"
        }

        /**
         * Interleaves resolved endpoints from multiple Cloudflare regions (preferring IPv4)
         * and caps the total count so cloudflared gets diverse, redundant edge IPs.
         */
        fun selectBalancedEndpoints(
            regionLists: List<List<String>>,
            maxTotal: Int = 4
        ): List<String> {
            val selected = LinkedHashSet<String>()
            val maxSize = regionLists.maxOfOrNull { it.size } ?: 0
            for (index in 0 until maxSize) {
                for (list in regionLists) {
                    if (index < list.size) {
                        selected.add(list[index])
                        if (selected.size >= maxTotal) {
                            return selected.toList()
                        }
                    }
                }
            }
            return selected.toList()
        }
    }

    suspend fun resolveEdgeEndpoints(maxTotal: Int = 4): List<String> = withContext(Dispatchers.IO) {
        val regionResults = coroutineScope {
            EDGE_HOSTNAMES.map { hostname ->
                async {
                    try {
                        val addresses = InetAddress.getAllByName(hostname).toList()
                        val ipv4 = addresses.filterIsInstance<Inet4Address>()
                            .mapNotNull { it.hostAddress }
                            .map { formatEdgeEndpoint(it, isIpv6 = false) }
                        val ipv6 = addresses.filterIsInstance<Inet6Address>()
                            .mapNotNull { it.hostAddress }
                            .map { formatEdgeEndpoint(it, isIpv6 = true) }
                        // Prefer IPv4 on Android networks; keep IPv6 as fallback
                        ipv4 + ipv6
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        selectBalancedEndpoints(regionResults, maxTotal = maxTotal)
    }
}
