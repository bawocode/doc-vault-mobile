package app.docvault.data.remote

import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** The API error envelope (api-contract.md §1). */
@Serializable
internal data class ErrorEnvelope(val error: ErrorBody)

@Serializable
internal data class ErrorBody(val code: String, val message: String, val details: JsonObject? = null, val requestId: String? = null)

/**
 * A failed API call. `code` drives app copy (the app owns user-facing text); `message` from the
 * server is only a fallback. `Network` covers no connection, timeouts and unreadable responses.
 */
sealed class ApiException(message: String) : Exception(message) {
    class Http(val status: Int, val code: String, serverMessage: String, val details: JsonObject?) : ApiException(serverMessage) {
        fun intDetail(name: String): Int? = details?.get(name)?.jsonPrimitive?.let { runCatching { it.int }.getOrNull() }
    }
    class Network(cause: Throwable?) : ApiException(cause?.message ?: "network error")
}

/** Returns the body for 2xx, otherwise throws [ApiException.Http] parsed from the envelope. */
internal suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T {
    if (status.isSuccess()) return body()
    throw toApiException()
}

internal suspend fun HttpResponse.toApiException(): ApiException.Http {
    val env = runCatching { body<ErrorEnvelope>() }.getOrNull()
    return ApiException.Http(status.value, env?.error?.code ?: "HTTP_${status.value}", env?.error?.message ?: "", env?.error?.details)
}
