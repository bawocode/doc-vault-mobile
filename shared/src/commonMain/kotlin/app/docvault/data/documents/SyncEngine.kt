package app.docvault.data.documents

import app.docvault.data.remote.ApiException
import co.touchlab.kermit.Logger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pulls `/v1/sync` into the local store (ADR-0008, data-flows §12). Requests coalesce: any number of
 * `request()` calls while a sync runs produce exactly one more pass. `410 SYNC_RESET` (cursor older
 * than tombstone retention) triggers a full sync that drops anything the server no longer has —
 * without blanking the feed first.
 */
class SyncEngine(
    private val api: DocumentsApi,
    private val store: LibraryStore,
    /** After each page: re-applies edits still waiting in the outbox, so a sync never undoes them on screen. */
    private val afterPage: suspend (SyncResponseDto) -> Unit = {},
    /** After a successful pass: things synced alongside the library (reminders). Failures don't fail the sync. */
    private val afterSync: suspend () -> Unit = {},
) {
    sealed interface Status {
        data object Idle : Status
        data object Syncing : Status
        data class Failed(val offline: Boolean) : Status
    }

    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val mutex = Mutex()
    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()

    fun request() {
        requests.trySend(Unit)
    }

    /** Serves requests until cancelled (runs while the app is in the foreground). */
    suspend fun loop() {
        for (unit in requests) {
            runCatching { syncNow() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        }
    }

    suspend fun syncNow() = mutex.withLock {
        _status.value = Status.Syncing
        try {
            pull(store.cursor())
            _status.value = Status.Idle
            runCatching { afterSync() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        } catch (e: ApiException.Http) {
            if (e.status == 410) {
                Logger.i { "sync cursor expired: full resync" }
                store.saveCursor(null)
                pull(null)
                _status.value = Status.Idle
            } else {
                _status.value = Status.Failed(offline = false)
                throw e
            }
        } catch (e: ApiException.Network) {
            _status.value = Status.Failed(offline = true)
            throw e
        }
    }

    private suspend fun pull(start: String?) {
        val full = start == null
        val seen = mutableSetOf<String>()
        var cursor = start
        do {
            val page = api.sync(cursor)
            store.applySyncPage(page)
            afterPage(page)
            page.documents.mapTo(seen) { it.id }
            cursor = page.nextCursor
        } while (page.hasMore)
        if (full) store.retainDocuments(seen)
    }
}
