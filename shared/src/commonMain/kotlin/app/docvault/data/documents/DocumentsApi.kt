package app.docvault.data.documents

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import app.docvault.data.remote.toApiException
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent

/** `/v1/sync`, `/v1/documents/...` and `/v1/uploads/...` (api-contract.md §4–5). */
class DocumentsApi(private val client: HttpClient, private val transfer: HttpClient) {
    // Thumbnails answer 302 → presigned S3 URL. The redirect must not be followed by the authed client
    // (S3 rejects a request that carries both a signature and a bearer token).
    private val noRedirect by lazy { client.config { followRedirects = false } }

    suspend fun sync(cursor: String?, limit: Int = 500): SyncResponseDto =
        apiCall {
            client.get("v1/sync") {
                if (cursor != null) parameter("cursor", cursor)
                parameter("limit", limit)
            }
        }.bodyOrThrow()

    suspend fun detail(id: String): DocumentDetailDto = apiCall { client.get("v1/documents/$id") }.bodyOrThrow()

    suspend fun delete(id: String) {
        apiCall { client.delete("v1/documents/$id") }
    }

    suspend fun retry(id: String): DocumentDto = apiCall { client.post("v1/documents/$id/retry") }.bodyOrThrow()

    suspend fun keepFileOnly(id: String): DocumentDto =
        apiCall { client.post("v1/documents/$id/keep-file-only") }.bodyOrThrow()

    /** Signed thumbnail URL from the 302, or null when the document has none yet (404). */
    suspend fun thumbnailUrl(id: String, size: String): String? {
        val response: HttpResponse = try {
            noRedirect.get("v1/documents/$id/thumbnail") { parameter("size", size) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw app.docvault.data.remote.ApiException.Network(e)
        }
        return when (response.status) {
            HttpStatusCode.Found, HttpStatusCode.SeeOther, HttpStatusCode.TemporaryRedirect -> response.headers[HttpHeaders.Location]
            HttpStatusCode.NotFound -> null
            else -> throw response.toApiException()
        }
    }

    /** Plain GET of a presigned URL (no bearer token). */
    suspend fun download(url: String): ByteArray = apiCall { transfer.get(url) }.bodyOrThrow()

    // --- uploads -----------------------------------------------------------------------------------

    suspend fun initiateUpload(request: InitiateUploadRequest): InitiateUploadResponseDto =
        apiCall { client.post("v1/uploads") { jsonBody(request) } }.bodyOrThrow()

    suspend fun uploadStatus(uploadId: String): UploadStatusDto =
        apiCall { client.get("v1/uploads/$uploadId") }.bodyOrThrow()

    suspend fun partUrls(uploadId: String, partNumbers: List<Int>): List<PresignedPartDto> =
        apiCall { client.post("v1/uploads/$uploadId/parts") { jsonBody(PartNumbersRequest(partNumbers)) } }
            .bodyOrThrow<PartsResponseDto>().parts

    suspend fun completeUpload(uploadId: String): DocumentDto =
        apiCall { client.post("v1/uploads/$uploadId/complete") }.bodyOrThrow<CompleteUploadResponseDto>().document

    suspend fun abortUpload(uploadId: String) {
        apiCall { client.delete("v1/uploads/$uploadId") }
    }

    /** PUTs one part straight to S3 with its presigned URL, as data-flows §1 describes. */
    suspend fun putPart(url: String, bytes: ByteArray) {
        apiCall { transfer.put(url) { setBody(ByteArrayContent(bytes)) } }
    }
}
