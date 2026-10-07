package app.docvault.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.docvault.data.auth.SessionStore
import app.docvault.data.device.DeviceImporter
import app.docvault.data.device.DeviceScheduler
import app.docvault.data.device.Reminder
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

private const val REMINDERS_CHANNEL = "reminders"
private const val FOLDER_CHECK = "docvault-folder-check"
private const val IMPORT_NOTIFICATION_ID = 4201

/** WorkManager scheduling for folder checks and reminders (survives reboots; battery-friendly). */
class AndroidDeviceScheduler(context: Context) : DeviceScheduler {
    private val work = WorkManager.getInstance(context.applicationContext)

    override fun scheduleFolderChecks(enabled: Boolean) {
        if (!enabled) return run { work.cancelUniqueWork(FOLDER_CHECK) }
        // First run after a full period: not while you're reviewing the folder you just added.
        val request = PeriodicWorkRequestBuilder<FolderCheckWorker>(6, TimeUnit.HOURS)
            .setInitialDelay(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        work.enqueueUniquePeriodicWork(FOLDER_CHECK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    override fun scheduleReminder(r: Reminder, body: String) {
        val delay = (r.notifyAt - System.currentTimeMillis()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to r.id, "title" to r.title, "body" to body, "documentId" to r.documentId))
            .build()
        work.enqueueUniqueWork("reminder-${r.id}", ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelReminder(id: String) {
        work.cancelUniqueWork("reminder-$id")
    }
}

private fun notify(context: Context, id: Int, channel: String, title: String, body: String, extras: Map<String, String>) {
    val nm = NotificationManagerCompat.from(context)
    if (!nm.areNotificationsEnabled()) return
    val system = context.getSystemService(NotificationManager::class.java)
    if (system.getNotificationChannel(REMINDERS_CHANNEL) == null) {
        system.createNotificationChannel(NotificationChannel(REMINDERS_CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Due dates you asked DocVault to remind you about"
        })
    }
    createNotificationChannels(context) // "Documents": new documents found
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        extras.forEach { (k, v) -> putExtra(k, v) }
    } ?: return
    val tap = PendingIntent.getActivity(context, id, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val n = NotificationCompat.Builder(context, channel)
        .setSmallIcon(context.applicationInfo.icon)
        .setContentTitle(title)
        .setContentText(body)
        .setAutoCancel(true)
        .setContentIntent(tap)
        .build()
    @Suppress("MissingPermission") // checked above
    nm.notify(id, n)
}

/** Looks in the watched folders; "3 new documents found · Review" once per new set. Signed-in only. */
class FolderCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val importer: DeviceImporter by inject()
    private val sessions: SessionStore by inject()

    override suspend fun doWork(): Result {
        if (sessions.load() == null) return Result.success()
        val found = runCatching { importer.findNew().newFiles }.getOrElse { return Result.retry() }
        if (importer.shouldNotify(found)) {
            val n = found.size
            notify(
                applicationContext, IMPORT_NOTIFICATION_ID, DOCUMENTS_CHANNEL,
                if (n == 1) "1 new document found" else "$n new documents found",
                "In your DocVault folders · tap to review and add", mapOf("importReview" to "1"),
            )
        }
        return Result.success()
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.success()
        notify(
            applicationContext, id.hashCode(), REMINDERS_CHANNEL,
            inputData.getString("title") ?: "Reminder", inputData.getString("body") ?: "",
            listOfNotNull(inputData.getString("documentId")?.let { "documentId" to it }).toMap(),
        )
        return Result.success()
    }
}
