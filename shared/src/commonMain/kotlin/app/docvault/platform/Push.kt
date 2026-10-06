package app.docvault.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow

/**
 * This phone's push channel (Stage 9): FCM on Android when the build has a Firebase config, nothing
 * yet on iOS (APNs needs the Apple Developer Program). `configured = false` means no token, ever.
 */
interface PushTokens {
    val configured: Boolean
    /** Notifications allowed for DocVault in the phone's settings (Android 13+ asks; iOS asks). */
    fun notificationsAllowed(): Boolean
    suspend fun token(): String?
    /** The push service rotated the token. */
    val refreshed: Flow<String>
}

object NoPushTokens : PushTokens {
    override val configured = false
    override fun notificationsAllowed() = false
    override suspend fun token(): String? = null
    override val refreshed: Flow<String> = kotlinx.coroutines.flow.emptyFlow()
}

/** Asks for permission to show notifications; `onResult(true)` when allowed (or no prompt needed). */
@Composable
expect fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit
