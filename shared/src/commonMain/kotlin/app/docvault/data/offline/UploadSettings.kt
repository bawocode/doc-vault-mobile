package app.docvault.data.offline

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** "Upload on mobile data" (SCR-p42). On by default; off means uploads wait for Wi-Fi. */
class UploadSettings(private val store: OfflineStore, scope: CoroutineScope) {
    val uploadOnMobileData: StateFlow<Boolean> =
        store.settingFlow(KEY).map { it != "false" }.stateIn(scope, SharingStarted.Eagerly, true)
    val wifiOnly: StateFlow<Boolean> =
        store.settingFlow(KEY).map { it == "false" }.stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun setUploadOnMobileData(on: Boolean) = store.putSetting(KEY, on.toString())

    private companion object {
        const val KEY = "upload_on_mobile_data"
    }
}

/** Keeps uploads (and queued edits) going when the app isn't on screen (Stage 7). */
interface BackgroundUploader {
    /** Makes sure background work is scheduled; [wifiOnly] sets its network constraint. */
    fun schedule(wifiOnly: Boolean, replace: Boolean = false)
    fun cancel()
}

/** No background execution (iOS for now, tests): uploads run while the app is open. */
object ForegroundOnlyUploader : BackgroundUploader {
    override fun schedule(wifiOnly: Boolean, replace: Boolean) = Unit
    override fun cancel() = Unit
}
