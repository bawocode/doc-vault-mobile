package app.docvault.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.docvault.data.documents.UploadQueue
import app.docvault.data.offline.BackgroundUploader
import app.docvault.data.offline.Outbox
import app.docvault.data.remote.ApiException
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * Android background uploads (Stage 7): WorkManager runs the upload queue and the outbox when the app is
 * in the background or was killed, with a network constraint (any connection, or unmetered when uploads
 * wait for Wi-Fi). Uploads resume from the last completed part; the queue's mutex keeps the foreground
 * loop and this worker from uploading at the same time.
 */
private const val CHANNEL = "uploads"
private const val NOTIFICATION_ID = 4101

private fun foregroundInfo(context: Context): ForegroundInfo {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (nm.getNotificationChannel(CHANNEL) == null) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Uploads", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shown while documents upload in the background"
        })
    }
    val notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_upload)
        .setContentTitle("Uploading documents")
        .setContentText("DocVault is uploading your files")
        .setOngoing(true)
        .setSilent(true)
        .build()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
        ForegroundInfo(NOTIFICATION_ID, notification)
    }
}

class WorkManagerUploader(context: Context) : BackgroundUploader {
    private val work = WorkManager.getInstance(context.applicationContext)

    override fun schedule(wifiOnly: Boolean, replace: Boolean) {
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        work.enqueueUniqueWork(NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
    }

    override fun cancel() {
        work.cancelUniqueWork(NAME)
    }

    private companion object {
        const val NAME = "docvault-uploads"
    }
}

class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val uploads: UploadQueue by inject()
    private val outbox: Outbox by inject()

    /**
     * Uploads are user-initiated work: run as a foreground service with a quiet "Uploading documents"
     * notification, so they keep going when the app is swiped away and the system rarely stops them.
     */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(applicationContext)

    override suspend fun doWork(): Result = try {
        if (uploads.hasWork()) runCatching { setForeground(foregroundInfo(applicationContext)) }
            .onFailure { Logger.w { "uploads continue without a foreground service: ${it.message}" } }
        val finished = uploads.drain()
        val sent = outbox.flush()
        // Held back (connection dropped, or mobile data with Wi-Fi-only): WorkManager tries again later.
        if (finished && sent) Result.success() else Result.retry()
    } catch (e: CancellationException) {
        throw e // stopped by the system: the next run resumes from the last part
    } catch (e: ApiException) {
        Logger.w { "background upload run failed: ${e.message}" }
        Result.retry()
    }
}
