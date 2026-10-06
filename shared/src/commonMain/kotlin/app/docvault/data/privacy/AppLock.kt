package app.docvault.data.privacy

import app.docvault.data.offline.OfflineStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class LockState { Loading, Locked, Open }

/**
 * "Lock with Face ID — ask every time the app opens" (AUTH-9). Off by default. When on, the app starts
 * locked and locks again after [graceMs] in the background, so a trip to the share sheet or file picker
 * doesn't ask again. Local only: it gates the UI, nothing is encrypted with it.
 */
class AppLock(
    private val store: OfflineStore,
    scope: CoroutineScope,
    private val now: () -> Long,
    private val graceMs: Long = 30_000,
) {
    val enabled: StateFlow<Boolean?> =
        store.settingFlow(KEY).map { it == "true" }.stateIn(scope, SharingStarted.Eagerly, null)
    private val unlocked = MutableStateFlow(false)
    private var backgroundedAt: Long? = null

    val state: StateFlow<LockState> = combine(enabled, unlocked) { on, open ->
        when {
            on == null -> LockState.Loading
            on && !open -> LockState.Locked
            else -> LockState.Open
        }
    }.stateIn(scope, SharingStarted.Eagerly, LockState.Loading)

    fun unlock() {
        unlocked.value = true
    }

    fun onBackground() {
        backgroundedAt = now()
    }

    fun onForeground() {
        val at = backgroundedAt ?: return
        backgroundedAt = null
        if (now() - at >= graceMs) unlocked.value = false
    }

    /** Turning it on happens right after a successful check, so the app stays open. */
    suspend fun setEnabled(on: Boolean) {
        if (on) unlocked.value = true
        store.putSetting(KEY, on.toString())
    }

    private companion object {
        const val KEY = "app_lock"
    }
}
