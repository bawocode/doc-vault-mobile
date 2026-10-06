package app.docvault.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine

const val DOCUMENTS_CHANNEL = "documents"

/** Called from Application.onCreate: the channel FCM and local notifications post to. */
fun createNotificationChannels(context: Context) {
    val channel = NotificationChannel(DOCUMENTS_CHANNEL, "Documents", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "When documents you added are ready, and when an export is ready"
    }
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

internal object TokenEvents {
    val flow = MutableSharedFlow<String>(extraBufferCapacity = 4)
}

/** FCM, active only when the build carries a Firebase config (google-services.json). */
class FirebasePushTokens(private val context: Context) : PushTokens {
    override val configured: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()
    override fun notificationsAllowed() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    override val refreshed: Flow<String> = TokenEvents.flow.asSharedFlow()

    override suspend fun token(): String? {
        if (!configured) return null
        return suspendCancellableCoroutine { cont ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
                if (cont.isActive) cont.resume(if (t.isSuccessful) t.result else null)
            }
        }
    }
}

/**
 * Receives token rotations, and shows notifications that arrive while DocVault is open (in the
 * background FCM shows them itself). A tap opens the app with the document id as an extra.
 */
class DocVaultMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        TokenEvents.flow.tryEmit(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val n = message.notification ?: return
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            message.data.forEach { (k, v) -> putExtra(k, v) }
        } ?: return
        val tap = PendingIntent.getActivity(this, message.messageId.hashCode(), launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(this, DOCUMENTS_CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(n.title)
            .setContentText(n.body)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        @Suppress("MissingPermission") // checked above
        NotificationManagerCompat.from(this).notify(message.messageId.hashCode(), notification)
    }
}

@Composable
actual fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> onResult(granted) }
    return {
        if (Build.VERSION.SDK_INT < 33 || NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            onResult(NotificationManagerCompat.from(context).areNotificationsEnabled())
        } else {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
