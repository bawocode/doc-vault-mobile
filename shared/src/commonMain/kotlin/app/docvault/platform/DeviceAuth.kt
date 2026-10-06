package app.docvault.platform

import androidx.compose.runtime.Composable

enum class AuthOutcome { Success, Cancelled, Unavailable }

/**
 * The phone's own lock: Face ID / fingerprint, falling back to the device passcode (AUTH-9, PRIV-4).
 * Gates the app's UI only; nothing is encrypted with it.
 */
interface DeviceAuth {
    /** A biometric or a screen lock is set up on this phone. */
    val available: Boolean
    /** "Face ID" on iPhone, "fingerprint or face" on Android: used in labels. */
    val label: String
    suspend fun authenticate(title: String, subtitle: String): AuthOutcome
}

@Composable
expect fun rememberDeviceAuth(): DeviceAuth

/** Opens the system share sheet with plain text (a shared link). */
@Composable
expect fun rememberShareText(): (text: String) -> Unit
