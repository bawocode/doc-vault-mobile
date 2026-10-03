package app.docvault.data.auth

import app.docvault.data.db.LocalData
import app.docvault.platform.PlatformKind
import app.docvault.platform.currentPlatform
import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthState {
    data object SignedOut : AuthState
    data class SignedIn(val userId: String, val email: String) : AuthState
}

/**
 * Owns the session lifecycle: sign-in, the refresh hook used by the HTTP client, and sign-out,
 * which wipes all local data (OFF-8). UI observes [state] to switch between auth and the app.
 */
class AuthRepository(
    private val api: () -> AuthApi, // lazy: the HTTP client depends on this repository for refresh
    private val sessions: SessionStore,
    private val local: LocalData,
    private val appVersion: String,
) {
    private val _state = MutableStateFlow<AuthState>(
        sessions.load()?.let { AuthState.SignedIn(it.userId, it.email) } ?: AuthState.SignedOut,
    )
    val state: StateFlow<AuthState> = _state.asStateFlow()

    suspend fun requestCode(email: String) = api().startEmail(email.trim())

    suspend fun verifyCode(email: String, code: String) {
        val platform = if (currentPlatform == PlatformKind.Ios) "ios" else "android"
        val s = api().verifyEmail(email.trim(), code, DeviceDto(sessions.installId(), platform, appVersion))
        sessions.save(StoredSession(s.accessToken, s.refreshToken, s.user.id, s.user.email))
        api().resetAuthCache()
        _state.value = AuthState.SignedIn(s.user.id, s.user.email)
        runCatching { refreshAccount() }.onFailure { Logger.w { "account refresh failed after sign-in" } }
    }

    suspend fun refreshAccount() {
        local.saveAccount(api().me())
    }

    /** Called by the HTTP client when the refresh token was rejected: the session is over. */
    suspend fun sessionEnded() = wipeLocal()

    /** Best-effort server logout, then a full local wipe regardless of the network. */
    suspend fun signOut() {
        sessions.load()?.let { s -> runCatching { api().logout(s.refreshToken) } }
        wipeLocal()
    }

    private suspend fun wipeLocal() {
        sessions.clear()
        local.wipe()
        runCatching { api().resetAuthCache() }
        _state.value = AuthState.SignedOut
    }
}
