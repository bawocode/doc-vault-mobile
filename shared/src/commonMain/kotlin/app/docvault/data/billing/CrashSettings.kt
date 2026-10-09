package app.docvault.data.billing

import app.docvault.data.offline.OfflineStore
import app.docvault.platform.CrashReporting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

/**
 * "Send crash reports" (Privacy settings), on by default. Reports carry the crash and device model,
 * never the account's email or any document content.
 */
class CrashSettings(private val store: OfflineStore, reporter: CrashReporting, scope: CoroutineScope) {
    val enabled: StateFlow<Boolean> = store.settingFlow(KEY).map { it != "false" }
        .onEach(reporter::setEnabled)
        .stateIn(scope, SharingStarted.Eagerly, true)

    suspend fun set(on: Boolean) = store.putSetting(KEY, on.toString())

    private companion object {
        const val KEY = "crash_reports"
    }
}
