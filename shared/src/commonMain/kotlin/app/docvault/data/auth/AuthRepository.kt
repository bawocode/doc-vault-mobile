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

/** Shown once after "Delete all data and close account" (SCR-p41), after this phone has been wiped. */
data class ClosedAccount(val reference: String, val email: String, val documents: Int)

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
    private val _closed = MutableStateFlow<ClosedAccount?>(null)
    val closed: StateFlow<ClosedAccount?> = _closed.asStateFlow()

    suspend fun requestCode(email: String) = api().startEmail(email.trim())

    suspend fun verifyCode(email: String, code: String) {
        complete(api().verifyEmail(email.trim(), code, device()))
    }

    /** Sign-in methods this server offers ("email" always; Stage 9 adds google / passkey / apple). */
    suspend fun providers(): List<String> = runCatching { api().providers() }.getOrDefault(listOf("email"))

    suspend fun signInWithGoogle(idToken: String, nonce: String) = complete(api().google(idToken, nonce, device()))

    suspend fun passkeyChallenge(): PasskeyLoginOptionsDto = api().passkeyLoginOptions()

    /** Passkey sign-in: the system sheet already answered the server's challenge. */
    suspend fun signInWithPasskey(challengeId: String, response: kotlinx.serialization.json.JsonObject) =
        complete(api().passkeyLogin(challengeId, response, device()))

    private fun device(): DeviceDto {
        val platform = if (currentPlatform == PlatformKind.Ios) "ios" else "android"
        return DeviceDto(sessions.installId(), platform, appVersion)
    }

    private suspend fun complete(s: SessionDto) {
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

    /**
     * The server accepted the account deletion: wipe this phone now (so nothing syncs or retries with
     * the revoked session), keeping only the receipt for the completion screen.
     */
    suspend fun accountClosed(receipt: ClosedAccount) {
        _closed.value = receipt
        wipeLocal()
    }

    fun dismissClosed() {
        _closed.value = null
    }

    private suspend fun wipeLocal() {
        sessions.clear()
        local.wipe()
        runCatching { api().resetAuthCache() }
        _state.value = AuthState.SignedOut
    }
}
