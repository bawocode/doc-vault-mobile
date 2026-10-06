package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// Sign in with Apple and iOS passkeys need the Apple Developer Program (OQ-16): hidden until then.
@Composable
actual fun rememberNativeAuth(googleServerClientId: String?): NativeAuth = remember {
    object : NativeAuth {
        override val google = false
        override val passkeys = false
        override suspend fun googleIdToken(nonce: String) = NativeResult.Unavailable("not on iOS yet")
        override suspend fun createPasskey(optionsJson: String) = NativeResult.Unavailable("not on iOS yet")
        override suspend fun getPasskey(optionsJson: String) = NativeResult.Unavailable("not on iOS yet")
    }
}
