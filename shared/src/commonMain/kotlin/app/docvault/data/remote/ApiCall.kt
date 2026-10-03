package app.docvault.data.remote

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/** Runs one request: transport failures become [ApiException.Network], non-2xx [ApiException.Http]. */
internal suspend fun apiCall(block: suspend () -> HttpResponse): HttpResponse {
    val response = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        throw e
    } catch (e: Exception) {
        throw ApiException.Network(e)
    }
    if (!response.status.isSuccess()) throw response.toApiException()
    return response
}

internal inline fun <reified T> HttpRequestBuilder.jsonBody(body: T) {
    contentType(ContentType.Application.Json)
    setBody(body)
}
