package app.docvault.platform

import androidx.compose.runtime.Composable

/** Outcome of a system sign-in sheet. `Unavailable` covers "no account / passkey on this phone". */
sealed interface NativeResult {
    data class Ok(val value: String) : NativeResult
    data object Cancelled : NativeResult
    data class Unavailable(val reason: String) : NativeResult
}

/**
 * The phone's own sign-in UI (Stage 9): Google accounts and passkeys through Android's Credential
 * Manager. iOS (Sign in with Apple, ASAuthorization passkeys) waits for the Apple Developer Program.
 */
interface NativeAuth {
    /** Google sign-in can be offered: this build has a client id and the platform supports it. */
    val google: Boolean
    val passkeys: Boolean
    /** Returns the Google ID token for `nonce`. */
    suspend fun googleIdToken(nonce: String): NativeResult
    /** `optionsJson` = PublicKeyCredentialCreationOptionsJSON; returns RegistrationResponseJSON. */
    suspend fun createPasskey(optionsJson: String): NativeResult
    /** `optionsJson` = PublicKeyCredentialRequestOptionsJSON; returns AuthenticationResponseJSON. */
    suspend fun getPasskey(optionsJson: String): NativeResult
}

@Composable
expect fun rememberNativeAuth(googleServerClientId: String?): NativeAuth
