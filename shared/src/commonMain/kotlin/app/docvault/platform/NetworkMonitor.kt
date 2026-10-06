package app.docvault.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The device's connection (Stage 7): offline state and the "uploads wait for Wi-Fi" rule use it. */
data class NetworkStatus(val online: Boolean, val unmetered: Boolean) {
    companion object {
        /** Before the first callback, or where no monitor exists (tests): assume a usable connection. */
        val Unknown = NetworkStatus(online = true, unmetered = true)
        val Offline = NetworkStatus(online = false, unmetered = false)
    }
}

interface NetworkMonitor {
    val status: StateFlow<NetworkStatus>
}

/** Fixed status, for tests and previews. */
class FixedNetworkMonitor(initial: NetworkStatus = NetworkStatus.Unknown) : NetworkMonitor {
    override val status = MutableStateFlow(initial)
}
