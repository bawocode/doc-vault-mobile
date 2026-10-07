package app.docvault.data.notify

import app.docvault.data.auth.AuthApi
import app.docvault.data.auth.SessionStore
import app.docvault.data.offline.OfflineStore
import app.docvault.data.remote.ApiException
import app.docvault.platform.PushTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps the server's record of this phone current (PUT /v1/devices): the push token while
 * notifications are allowed, null otherwise. Sends only when something changed.
 */
class DeviceSync(
    private val api: AuthApi,
    private val sessions: SessionStore,
    private val store: OfflineStore,
    private val push: PushTokens,
    private val platform: String,
    private val appVersion: String,
) {
    suspend fun sync() {
        if (sessions.load() == null) return
        val token = if (push.configured && push.notificationsAllowed()) runCatching { push.token() }.getOrNull() else null
        val sent = "${token.orEmpty()}|$appVersion"
        if (store.setting(KEY) == sent) return
        try {
            api.putDevice(sessions.installId(), platform, token, appVersion)
            store.putSetting(KEY, sent)
        } catch (e: ApiException) {
            // Next app start or token change tries again.
        }
    }

    private companion object {
        const val KEY = "device_sent"
    }
}

/** Notification taps (and later deep links) that should open a document once the shell is up. */
object AppLinks {
    private val _document = MutableStateFlow<String?>(null)
    val document: StateFlow<String?> = _document.asStateFlow()

    fun openDocument(id: String) {
        _document.value = id
    }

    fun consumed() {
        _document.value = null
    }

    /** "New documents found" notification tapped: open the review list. */
    private val _importReview = MutableStateFlow(false)
    val importReview: StateFlow<Boolean> = _importReview.asStateFlow()
    fun openImportReview() { _importReview.value = true }
    fun importReviewShown() { _importReview.value = false }
}
