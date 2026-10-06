package app.docvault.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Follows the default network: online = has internet; unmetered = Wi-Fi or another not-metered link. */
class AndroidNetworkMonitor(context: Context) : NetworkMonitor {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _status = MutableStateFlow(current())
    override val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                _status.value = caps.toStatus()
            }

            override fun onLost(network: Network) {
                _status.value = NetworkStatus.Offline
            }
        })
    }

    private fun current(): NetworkStatus =
        cm.getNetworkCapabilities(cm.activeNetwork)?.toStatus() ?: NetworkStatus.Offline

    private fun NetworkCapabilities.toStatus() = NetworkStatus(
        online = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        unmetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
    )
}
