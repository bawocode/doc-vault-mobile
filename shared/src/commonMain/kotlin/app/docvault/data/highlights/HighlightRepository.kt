package app.docvault.data.highlights

import app.docvault.data.highlights.SqlHighlightStore.Companion.DELETE
import app.docvault.data.highlights.SqlHighlightStore.Companion.SAVE
import app.docvault.data.remote.ApiException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Highlights and notes, offline-first like document edits (OFF-7): a change shows on this phone at once,
 * is queued, and goes to the server now or after reconnecting. Per highlight the latest change wins
 * (a save after a save replaces it; a delete replaces a queued save).
 */
class HighlightRepository(
    private val store: HighlightStore,
    private val api: HighlightsApi,
    private val now: () -> Long,
    private val newId: () -> String,
) {
    private val mutex = Mutex()
    private val _refused = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Text of highlights the server refused (snackbar). */
    val refused: SharedFlow<String> = _refused.asSharedFlow()

    fun forDocument(documentId: String): Flow<List<HighlightDto>> = store.forDocument(documentId)
    fun documentsWithHighlights(): Flow<Set<String>> = store.documentsWithHighlights()

    /** Server copy, keeping this phone's queued changes on top. Offline: the cache stays. */
    suspend fun refresh(documentId: String) {
        val remote = try {
            api.list(documentId)
        } catch (e: ApiException) {
            return
        }
        val pending = store.pendingFor(documentId).associateBy { it.id }
        val merged = remote.filter { it.id !in pending } + pending.values.mapNotNull { it.highlight }
        store.replaceFor(documentId, merged.sortedWith(compareBy({ it.page }, { it.startOffset })))
    }

    suspend fun create(documentId: String, page: Int, start: Int, end: Int, text: String, color: HighlightColor, note: String? = null): HighlightDto {
        val h = HighlightDto(newId(), documentId, page, start, end, text, color.key, note?.trim()?.ifEmpty { null })
        save(h)
        return h
    }

    suspend fun save(h: HighlightDto) {
        store.upsert(h)
        store.putPending(PendingHighlight(h.id, h.documentId, SAVE, h, now()))
        flush()
    }

    suspend fun delete(h: HighlightDto) {
        store.delete(h.id)
        store.putPending(PendingHighlight(h.id, h.documentId, DELETE, null, now()))
        flush()
    }

    /** Sends queued changes. Returns false if the network failed (they stay queued). */
    suspend fun flush(): Boolean = mutex.withLock {
        for (p in store.pending()) {
            try {
                when (p.op) {
                    SAVE -> p.highlight?.let { store.upsert(api.save(it)) }
                    DELETE -> try {
                        api.delete(p.id)
                    } catch (e: ApiException.Http) {
                        if (e.status != 404) throw e // already gone is fine
                    }
                }
                store.deletePending(p) // a newer change made meanwhile has a new timestamp and stays
            } catch (e: ApiException.Network) {
                return@withLock false
            } catch (e: ApiException.Http) {
                // Refused (document deleted, invalid): drop it rather than retry forever.
                store.deletePending(p)
                if (p.op == SAVE) {
                    store.delete(p.id)
                    if (e.status != 404) p.highlight?.let { _refused.tryEmit(it.text) }
                }
            }
        }
        true
    }

    suspend fun clear() = store.clear()
}
