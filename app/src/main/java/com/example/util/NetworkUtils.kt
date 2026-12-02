package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.Inet4Address
import java.net.NetworkInterface

data class NetworkInfo(
    val ipAddress: String?,
    val interfaceName: String?,
    val isEthernet: Boolean,
    val isConnected: Boolean
)

object NetworkUtils {

    fun getLocalNetworkInfo(): NetworkInfo {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return disconnected()
            val list = interfaces.toList()

            // 1. Try Ethernet first (eth0, etc.)
            for (intf in list) {
                if (intf.isLoopback || !intf.isUp) continue
                val name = intf.name.lowercase()
                if (name.contains("eth")) {
                    val ip = getIpv4FromInterface(intf)
                    if (ip != null) {
                        return NetworkInfo(
                            ipAddress = ip,
                            interfaceName = intf.displayName ?: intf.name,
                            isEthernet = true,
                            isConnected = true
                        )
                    }
                }
            }

            // 2. Try Wi-Fi (wlan0, etc.)
            for (intf in list) {
                if (intf.isLoopback || !intf.isUp) continue
                val name = intf.name.lowercase()
                if (name.contains("wlan") || name.contains("wifi")) {
                    val ip = getIpv4FromInterface(intf)
                    if (ip != null) {
                        return NetworkInfo(
                            ipAddress = ip,
                            interfaceName = intf.displayName ?: intf.name,
                            isEthernet = false,
                            isConnected = true
                        )
                    }
                }
            }

            // 3. Fallback to any active non-loopback site-local IPv4
            for (intf in list) {
                if (intf.isLoopback || !intf.isUp || intf.isPointToPoint) continue
                val name = intf.name.lowercase()
                if (name.contains("dummy") || name.contains("p2p") || name.contains("tun")) continue
                val ip = getIpv4FromInterface(intf)
                if (ip != null) {
                    val isEth = name.contains("eth")
                    return NetworkInfo(
                        ipAddress = ip,
                        interfaceName = intf.displayName ?: intf.name,
                        isEthernet = isEth,
                        isConnected = true
                    )
                }
            }
        } catch (_: Exception) {
        }
        return disconnected()
    }

    private fun disconnected(): NetworkInfo = NetworkInfo(
        ipAddress = null,
        interfaceName = null,
        isEthernet = false,
        isConnected = false
    )

    private fun getIpv4FromInterface(intf: NetworkInterface): String? {
        val addrs = intf.inetAddresses ?: return null
        for (addr in addrs) {
            if (!addr.isLoopbackAddress && addr is Inet4Address) {
                val host = addr.hostAddress
                if (!host.isNullOrEmpty() && !host.startsWith("127.")) {
                    return host
                }
            }
        }
        return null
    }

    fun observeNetwork(context: Context): Flow<NetworkInfo> = callbackFlow {
        val connectivityManager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

        // Emit initial status
        trySend(getLocalNetworkInfo())

        if (connectivityManager == null) {
            awaitClose { }
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(getLocalNetworkInfo())
            }

            override fun onLost(network: Network) {
                trySend(getLocalNetworkInfo())
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                trySend(getLocalNetworkInfo())
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            try {
                connectivityManager.registerDefaultNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }

        awaitClose {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }
}
