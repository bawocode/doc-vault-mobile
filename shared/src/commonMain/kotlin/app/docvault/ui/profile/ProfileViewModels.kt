package app.docvault.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.auth.AuthApi
import app.docvault.data.auth.AuthRepository
import app.docvault.data.auth.ClosedAccount
import app.docvault.data.auth.MeDto
import app.docvault.data.db.LocalData
import app.docvault.data.offline.OfflineStore
import app.docvault.data.privacy.AppLock
import app.docvault.data.privacy.ExportDto
import app.docvault.data.privacy.PrivacyApi
import app.docvault.data.privacy.ShareLinkDto
import app.docvault.data.remote.ApiException
import app.docvault.data.viewer.DocumentCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }
private const val ME_KEY = "account_me"

/** The last `/v1/me`, kept in app settings (wiped on sign-out) so Profile shows offline too. */
private suspend fun cachedMe(store: OfflineStore): MeDto? =
    store.setting(ME_KEY)?.let { runCatching { json.decodeFromString(MeDto.serializer(), it) }.getOrNull() }

private suspend fun fetchMe(api: AuthApi, store: OfflineStore, local: LocalData): MeDto {
    val me = api.me()
    store.putSetting(ME_KEY, json.encodeToString(MeDto.serializer(), me))
    local.saveAccount(me)
    return me
}

data class ProfileState(
    val me: MeDto? = null,
    val offlineFiles: Pair<Int, Long>? = null,
    val lockOn: Boolean = false,
    val refreshFailed: Boolean = false,
)

/** Profile (SCR-p38, PROF-1). */
class ProfileViewModel(
    private val api: AuthApi,
    private val store: OfflineStore,
    private val local: LocalData,
    private val cache: DocumentCache,
    private val lock: AppLock,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    init {
        viewModelScope.launch { lock.enabled.collect { on -> _state.update { it.copy(lockOn = on == true) } } }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            cachedMe(store)?.let { me -> _state.update { it.copy(me = me) } }
            _state.update { it.copy(offlineFiles = cache.usage()) }
            try {
                val me = fetchMe(api, store, local)
                _state.update { it.copy(me = me, refreshFailed = false) }
            } catch (e: ApiException) {
                _state.update { it.copy(refreshFailed = true) }
            }
        }
    }

    fun clearOffline() {
        viewModelScope.launch {
            cache.clear()
            _state.update { it.copy(offlineFiles = cache.usage()) }
        }
    }

    /** Called after the phone's own check succeeded (turning on) or directly (turning off). */
    fun setLock(on: Boolean) {
        viewModelScope.launch { lock.setEnabled(on) }
    }
}

data class PrivacyState(val links: List<ShareLinkDto>? = null, val export: ExportDto? = null, val offline: Boolean = false)

/** Privacy and your data (SCR-p39, PRIV-1): the shared-links and export summaries. */
class PrivacyViewModel(private val api: PrivacyApi) : ViewModel() {
    private val _state = MutableStateFlow(PrivacyState())
    val state: StateFlow<PrivacyState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            try {
                val links = api.shareLinks()
                val export = api.exports().firstOrNull()
                _state.value = PrivacyState(links, export)
            } catch (e: ApiException) {
                _state.update { it.copy(offline = e is ApiException.Network) }
            }
        }
    }
}

data class ExportState(val export: ExportDto? = null, val loading: Boolean = true, val busy: Boolean = false, val error: String? = null)

/** Export all (SCR-p41, PRIV-2): the latest export, polled while it runs. */
class ExportViewModel(private val api: PrivacyApi) : ViewModel() {
    private val _state = MutableStateFlow(ExportState())
    val state: StateFlow<ExportState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            load { api.exports().firstOrNull() }
            while (isActive) {
                delay(POLL_MS)
                val e = _state.value.export
                if (e != null && e.active) load(quiet = true) { api.export(e.id) }
            }
        }
    }

    fun start() = act { api.startExport() }
    fun cancel() = _state.value.export?.let { e -> act { api.cancelExport(e.id) } }
    fun resume() = _state.value.export?.let { e -> act { api.resumeExport(e.id) } }

    private fun act(call: suspend () -> ExportDto?) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            load(call = call)
            _state.update { it.copy(busy = false) }
        }
    }

    private suspend fun load(quiet: Boolean = false, call: suspend () -> ExportDto?) {
        try {
            val e = call()
            _state.update { it.copy(export = e, loading = false, error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (!quiet) _state.update { it.copy(loading = false, error = PrivacyCopy.error(e)) }
        }
    }

    private companion object {
        const val POLL_MS = 2_000L
    }
}

data class LinksState(val links: List<ShareLinkDto>? = null, val error: String? = null)

/** Privacy › Shared links (PRIV-5): active and recently ended links, revocable. */
class SharedLinksViewModel(private val api: PrivacyApi) : ViewModel() {
    private val _state = MutableStateFlow(LinksState())
    val state: StateFlow<LinksState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                _state.value = LinksState(api.shareLinks())
            } catch (e: ApiException) {
                _state.update { it.copy(error = PrivacyCopy.error(e)) }
            }
        }
    }

    fun revoke(id: String) {
        viewModelScope.launch {
            try {
                api.revokeShareLink(id)
                _state.update { s -> s.copy(links = s.links?.filterNot { it.id == id }, error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(error = PrivacyCopy.error(e)) }
            }
        }
    }
}

sealed interface DeleteStep {
    /** Consequences, tick box and typed DELETE (SCR-p40). */
    data object Form : DeleteStep
    data object SendingCode : DeleteStep
    data class EnterCode(val sentTo: String) : DeleteStep
    data object Deleting : DeleteStep
}

data class DeleteState(
    val step: DeleteStep = DeleteStep.Form,
    val me: MeDto? = null,
    val ticked: Boolean = false,
    val typed: String = "",
    val error: String? = null,
) {
    val canDelete get() = ticked && typed.trim() == "DELETE"
}

/**
 * Delete all data and close account (PRIV-4). After the form and the phone's own check (done by the
 * screen), the server wants a fresh emailed code before it accepts the deletion.
 */
class DeleteAllViewModel(
    private val api: PrivacyApi,
    private val authApi: AuthApi,
    private val store: OfflineStore,
    private val local: LocalData,
    private val auth: AuthRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DeleteState())
    val state: StateFlow<DeleteState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            cachedMe(store)?.let { me -> _state.update { it.copy(me = me) } }
            runCatching { fetchMe(authApi, store, local) }.onSuccess { me -> _state.update { it.copy(me = me) } }
        }
    }

    fun tick(on: Boolean) = _state.update { it.copy(ticked = on) }
    fun type(text: String) = _state.update { it.copy(typed = text.take(12)) }
    fun back() = _state.update { it.copy(step = DeleteStep.Form, error = null) }

    /** The phone's own check passed (or the phone has none): email a code. */
    fun confirmed() {
        if (!_state.value.canDelete) return
        viewModelScope.launch {
            _state.update { it.copy(step = DeleteStep.SendingCode, error = null) }
            try {
                api.startReauth()
                _state.update { it.copy(step = DeleteStep.EnterCode(it.me?.email ?: "your email address")) }
            } catch (e: ApiException) {
                _state.update { it.copy(step = DeleteStep.Form, error = PrivacyCopy.error(e)) }
            }
        }
    }

    fun submitCode(code: String) {
        val entering = _state.value.step as? DeleteStep.EnterCode ?: return
        viewModelScope.launch {
            _state.update { it.copy(step = DeleteStep.Deleting, error = null) }
            try {
                val token = api.verifyReauth(code)
                val receipt = api.deleteAccount(token.reauthToken)
                val me = _state.value.me
                auth.accountClosed(ClosedAccount(receipt.reference, me?.email ?: entering.sentTo, me?.documentCount ?: 0))
            } catch (e: ApiException) {
                _state.update { it.copy(step = entering, error = PrivacyCopy.error(e)) }
            }
        }
    }
}

data class NotificationsState(
    val settings: app.docvault.data.auth.NotificationSettings = app.docvault.data.auth.NotificationSettings(),
    val pushConfigured: Boolean = false,
    val systemAllowed: Boolean = false,
    val error: String? = null,
) {
    val documentReady get() = settings.documentReady != false
    val showTitles get() = settings.showTitles != false
}

/** Profile › Notifications (SCR-p44, OQ-15): the server-side switches plus the phone's own permission. */
class NotificationsViewModel(
    private val api: AuthApi,
    private val store: OfflineStore,
    private val local: LocalData,
    private val push: app.docvault.platform.PushTokens,
    private val devices: app.docvault.data.notify.DeviceSync,
) : ViewModel() {
    private val _state = MutableStateFlow(NotificationsState())
    val state: StateFlow<NotificationsState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(pushConfigured = push.configured, systemAllowed = push.notificationsAllowed()) }
            cachedMe(store)?.let { me -> _state.update { it.copy(settings = me.settings.notifications) } }
            runCatching { fetchMe(api, store, local) }.onSuccess { me -> _state.update { it.copy(settings = me.settings.notifications) } }
            devices.sync()
        }
    }

    fun setDocumentReady(on: Boolean) = save(_state.value.settings.copy(documentReady = on))
    fun setShowTitles(on: Boolean) = save(_state.value.settings.copy(showTitles = on))

    private fun save(next: app.docvault.data.auth.NotificationSettings) {
        val before = _state.value.settings
        _state.update { it.copy(settings = next, error = null) }
        viewModelScope.launch {
            try {
                val me = api.updateNotifications(next)
                store.putSetting(ME_KEY, json.encodeToString(MeDto.serializer(), me))
            } catch (e: ApiException) {
                _state.update { it.copy(settings = before, error = PrivacyCopy.error(e)) }
            }
        }
    }
}
