package com.pockethost.app.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Watches Android network connectivity transitions so the foreground service can automatically
 * restart the Cloudflare Tunnel whenever Wi-Fi or cellular drops and comes back online.
 */
class NetworkWatchdog(
    context: Context,
    private val onNetworkLost: () -> Unit,
    private val onNetworkRestored: () -> Unit
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val registered = AtomicBoolean(false)
    @Volatile
    private var initialCallbackSeen = false
    @Volatile
    private var lastActiveNetwork: Network? = null
    @Volatile
    private var networkWasLost = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!initialCallbackSeen) {
                initialCallbackSeen = true
                lastActiveNetwork = network
                return
            }

            val switchedNetwork = lastActiveNetwork != null && lastActiveNetwork != network
            lastActiveNetwork = network
            if (networkWasLost || switchedNetwork) {
                networkWasLost = false
                onNetworkRestored()
            }
        }

        override fun onLost(network: Network) {
            if (lastActiveNetwork == network || connectivityManager.activeNetwork == null) {
                networkWasLost = true
                onNetworkLost()
            }
        }
    }

    fun start() {
        if (registered.compareAndSet(false, true)) {
            initialCallbackSeen = false
            networkWasLost = false
            lastActiveNetwork = connectivityManager.activeNetwork
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        }
    }

    fun stop() {
        if (registered.compareAndSet(true, false)) {
            runCatching {
                connectivityManager.unregisterNetworkCallback(callback)
            }
        }
    }
}
