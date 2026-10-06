package app.docvault.platform

import android.content.Context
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

    override suspend fun doWork(): Result = try {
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
