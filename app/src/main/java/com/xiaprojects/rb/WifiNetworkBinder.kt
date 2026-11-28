package com.xiaprojects.rb

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Binds the whole app process to the Wi-Fi network, even when that Wi-Fi has no internet access.
 *
 * The RB-01/RB-03 access point is a local network without internet. When mobile data is on,
 * Android keeps the Wi-Fi connected but makes the cellular network the default route, so
 * 192.168.10.1 becomes unreachable. Binding the process with
 * [ConnectivityManager.bindProcessToNetwork] makes the WebView and OkHttp use Wi-Fi, while
 * the rest of the phone keeps using mobile data.
 */
object WifiNetworkBinder {
    private const val TAG = "WifiNetworkBinder"

    private var callback: ConnectivityManager.NetworkCallback? = null
    private val _boundNetwork = MutableStateFlow<Network?>(null)
    val boundNetwork: StateFlow<Network?> = _boundNetwork

    val isActive: Boolean
        @Synchronized get() = callback != null

    @Synchronized
    fun start(context: Context) {
        if (callback != null) return
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            // Accept a Wi-Fi network that has no internet access (the RB access point)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Log.i(TAG, "Wi-Fi available, binding process to $network")
                cm.bindProcessToNetwork(network)
                _boundNetwork.value = network
            }

            override fun onLost(network: Network) {
                if (_boundNetwork.value == network) {
                    Log.i(TAG, "Wi-Fi lost, unbinding process")
                    cm.bindProcessToNetwork(null)
                    _boundNetwork.value = null
                }
            }
        }
        try {
            cm.requestNetwork(request, cb)
            callback = cb
        } catch (e: Exception) {
            Log.e(TAG, "Unable to request the Wi-Fi network", e)
        }
    }

    @Synchronized
    fun stop(context: Context) {
        val cb = callback ?: return
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        try {
            cm.unregisterNetworkCallback(cb)
        } catch (e: Exception) {
            Log.w(TAG, "unregisterNetworkCallback failed", e)
        }
        cm.bindProcessToNetwork(null)
        _boundNetwork.value = null
        callback = null
    }

    /** Waits until Wi-Fi is bound, or until [timeoutMs] runs out. Returns immediately when inactive. */
    suspend fun awaitBound(timeoutMs: Long): Network? {
        if (!isActive) return null
        return withTimeoutOrNull(timeoutMs) { boundNetwork.filterNotNull().first() }
    }
}
