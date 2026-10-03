package app.docvault.data.documents

import app.docvault.data.remote.ApiJson
import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.sse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

/** `document.progress` (packages/contracts/schemas/events.schema.json). */
@Serializable
data class DocumentProgress(
    val documentId: String,
    val stage: String,
    val detail: String? = null,
    val pagesDone: Int? = null,
    val pagesTotal: Int? = null,
    val etaSeconds: Int? = null,
)

/** Live processing hints keyed by document id. Hints only: the card's truth is the synced document. */
class ProgressTracker {
    private val _progress = MutableStateFlow<Map<String, DocumentProgress>>(emptyMap())
    val progress: StateFlow<Map<String, DocumentProgress>> = _progress.asStateFlow()

    fun update(p: DocumentProgress) = _progress.update { it + (p.documentId to p) }
    fun clear() = _progress.update { emptyMap() }
}

/**
 * The per-user SSE stream (`GET /v1/events`). Reconnects with capped backoff; the server sends a
 * `sync` event on every connect, so nothing missed while disconnected is lost (ADR-0008).
 */
class EventsClient(private val client: HttpClient, private val progress: ProgressTracker) {
    suspend fun run(onSync: () -> Unit) {
        var backoffMs = 1_000L
        while (true) {
            try {
                client.sse("v1/events") {
                    backoffMs = 1_000L
                    incoming.collect { event ->
                        when (event.event) {
                            "sync" -> onSync()
                            "document.progress" -> event.data?.let { data ->
                                runCatching { ApiJson.decodeFromString(DocumentProgress.serializer(), data) }
                                    .onSuccess(progress::update)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.d { "events stream dropped: ${e.message}" }
            }
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }
}
