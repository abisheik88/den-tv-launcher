package com.abisheik.den.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper

/** Calls [onLabel] on the main thread with the Wi-Fi pill's text, between [start] and [stop]. */
class NetworkWatcher(context: Context, private val onLabel: (String) -> Unit) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = post()
        override fun onLost(network: Network) = post()
    }

    fun start() {
        if (started) return
        started = true
        post()
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { connectivity.unregisterNetworkCallback(callback) }
    }

    private fun post() {
        main.post { if (started) onLabel(current()) }
    }

    @Suppress("DEPRECATION")
    private fun current(): String {
        val caps = connectivity.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val transport = when {
            caps == null -> Transport.NONE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
            else -> Transport.NONE
        }
        val ssid = if (transport == Transport.WIFI) wifi?.connectionInfo?.ssid else null
        return NetworkLabel.of(transport, ssid)
    }
}
