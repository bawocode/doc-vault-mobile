package app.docvault.data.ask

import app.docvault.data.remote.ApiJson
import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import app.docvault.data.remote.toApiException
import app.docvault.data.remote.ApiException
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json

/** Ask endpoints (api-contract §Ask). */
class AskApi(private val client: HttpClient) {
    private val events = Json(ApiJson) { classDiscriminator = "type" }

    suspend fun suggestions(): AskSuggestionsDto = apiCall { client.get("v1/ask/suggestions") }.bodyOrThrow()

    suspend fun createConversation(scope: ScopeDto): ConversationDto =
        apiCall { client.post("v1/conversations") { jsonBody(CreateConversationRequest(scope)) } }.bodyOrThrow()

    suspend fun conversations(cursor: String? = null): ConversationListDto =
        apiCall { client.get("v1/conversations") { cursor?.let { parameter("cursor", it) } } }.bodyOrThrow()

    suspend fun conversation(id: String): ConversationDetailDto = apiCall { client.get("v1/conversations/$id") }.bodyOrThrow()

    suspend fun deleteConversation(id: String) {
        apiCall { client.delete("v1/conversations/$id") }
    }

    suspend fun feedback(messageId: String, request: FeedbackRequest) {
        apiCall { client.post("v1/messages/$messageId/feedback") { jsonBody(request) } }
    }

    /**
     * Streams one answer. Cancelling the collector closes the connection; the server then stops the
     * model and saves what was shown as a partial answer (ASK-8). The same [clientMessageId] replays a
     * saved answer instead of generating a new one.
     */
    fun ask(conversationId: String, question: String, clientMessageId: String): Flow<AskEvent> = flow {
        try {
            client.preparePost("v1/conversations/$conversationId/messages") {
                header(HttpHeaders.Accept, "text/event-stream")
                jsonBody(AskRequest(question, clientMessageId))
                // A self-hosted model can take minutes; heartbeats every 15 s keep the socket alive.
                timeout {
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    socketTimeoutMillis = 60_000
                }
            }.execute { response ->
                if (!response.status.isSuccess()) throw response.toApiException()
                val channel = response.bodyAsChannel()
                val data = StringBuilder()
                while (true) {
                    val line = channel.readUTF8Line() ?: break
                    when {
                        line.isEmpty() -> {
                            if (data.isNotEmpty()) emit(events.decodeFromString(AskEvent.serializer(), data.toString()))
                            data.clear()
                        }
                        line.startsWith("data:") -> data.append(line.removePrefix("data:").trimStart())
                        else -> Unit // "event:" names repeat the type; ":" lines are heartbeats
                    }
                }
                if (data.isNotEmpty()) emit(events.decodeFromString(AskEvent.serializer(), data.toString()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException.Network(e)
        }
    }
}
