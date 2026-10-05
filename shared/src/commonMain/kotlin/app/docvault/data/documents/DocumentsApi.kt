package app.docvault.data.documents

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import app.docvault.data.remote.toApiException
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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

    /**
     * Streams a presigned URL into [sink] (no bearer token), reporting bytes so far and the total when
     * known. Large files never sit in memory.
     */
    suspend fun downloadTo(url: String, sink: FileSink, onProgress: (Long, Long?) -> Unit = { _, _ -> }) {
        try {
            transfer.prepareGet(url).execute { response ->
                if (!response.status.isSuccess()) throw response.toApiException()
                val total = response.contentLength()
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = channel.readAvailable(buffer, 0, buffer.size)
                    if (n < 0) break
                    if (n == 0) continue
                    sink.write(buffer, n)
                    done += n
                    onProgress(done, total)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: app.docvault.data.remote.ApiException) {
            throw e
        } catch (e: Exception) {
            throw app.docvault.data.remote.ApiException.Network(e)
        }
    }

    /** Plain GET of a presigned URL (no bearer token). */
    suspend fun download(url: String): ByteArray = apiCall { transfer.get(url) }.bodyOrThrow()

    // --- search and viewer -------------------------------------------------------------------------

    /** Search Mode A, server keyword part (ADR-0002). Callers cancel the previous call per keystroke. */
    suspend fun searchLexical(query: String, filters: SearchFilters, limit: Int = 20): SearchResponseDto =
        apiCall { client.get("v1/search/lexical") { searchParams(query, filters, limit) } }.bodyOrThrow()

    /** Meaning-based tail (Stage 5): documents already on screen are excluded server-side. */
    suspend fun searchSemantic(query: String, filters: SearchFilters, exclude: Collection<String>, limit: Int = 10): SemanticResponseDto =
        apiCall {
            client.get("v1/search/semantic") {
                searchParams(query, filters, limit)
                // The server caps exclude at 200; beyond that the merge drops repeats client-side anyway.
                if (exclude.isNotEmpty()) parameter("exclude", exclude.take(200).joinToString(","))
            }
        }.bodyOrThrow()

    private fun HttpRequestBuilder.searchParams(query: String, filters: SearchFilters, limit: Int) {
        parameter("q", query)
        parameter("limit", limit)
        if (filters.categoryIds.isNotEmpty()) parameter("categoryIds", filters.categoryIds.joinToString(","))
        if (filters.tagIds.isNotEmpty()) parameter("tagIds", filters.tagIds.joinToString(","))
        if (filters.types.isNotEmpty()) parameter("types", filters.types.joinToString(",") { it.key })
        filters.addedFrom?.let { parameter("addedFrom", it) }
        filters.addedTo?.let { parameter("addedTo", it) }
    }

    suspend fun file(id: String): DocumentFileDto = apiCall { client.get("v1/documents/$id/file") }.bodyOrThrow()

    suspend fun opened(id: String) {
        apiCall { client.post("v1/documents/$id/opened") }
    }

    // --- Stage 4: card edits, tags, suggestions, categories ---------------------------------------

    suspend fun update(id: String, request: UpdateDocumentRequest): DocumentDto =
        apiCall { client.patch("v1/documents/$id") { jsonBody(request) } }.bodyOrThrow()

    suspend fun addTag(id: String, name: String): DocumentDto =
        apiCall { client.post("v1/documents/$id/tags") { jsonBody(AddTagRequest(name)) } }.bodyOrThrow()

    suspend fun removeTag(id: String, tagId: String): DocumentDto =
        apiCall { client.delete("v1/documents/$id/tags/$tagId") }.bodyOrThrow()

    suspend fun suggestion(id: String, request: SuggestionRequest): DocumentDto =
        apiCall { client.post("v1/documents/$id/suggestion") { jsonBody(request) } }.bodyOrThrow()

    suspend fun setCategories(id: String, categoryIds: List<String>): DocumentDto =
        apiCall { client.put("v1/documents/$id/categories") { jsonBody(SetCategoriesRequest(categoryIds)) } }.bodyOrThrow()

    suspend fun bulk(request: BulkRequest): List<BulkResultDto> =
        apiCall { client.post("v1/documents/bulk") { jsonBody(request) } }.bodyOrThrow<BulkResponseDto>().results

    suspend fun createCategory(request: CreateCategoryRequest): CategoryDto =
        apiCall { client.post("v1/categories") { jsonBody(request) } }.bodyOrThrow()

    suspend fun renameCategory(id: String, name: String): CategoryDto =
        apiCall { client.patch("v1/categories/$id") { jsonBody(RenameCategoryRequest(name)) } }.bodyOrThrow()

    suspend fun moveCategory(id: String, parentId: String?): CategoryDto =
        // Explicit null = top level (the shared Json omits nulls, which would mean "no change").
        apiCall { client.patch("v1/categories/$id") { jsonBody(buildJsonObject { put("parentId", parentId) }) } }.bodyOrThrow()

    suspend fun deleteCategory(id: String) {
        apiCall { client.delete("v1/categories/$id") }
    }

    suspend fun mergeCategory(id: String, intoCategoryId: String): CategoryDto =
        apiCall { client.post("v1/categories/$id/merge") { jsonBody(MergeCategoryRequest(intoCategoryId)) } }.bodyOrThrow()

    suspend fun orderCategories(ids: List<String>) {
        apiCall { client.put("v1/categories/order") { jsonBody(CategoryOrderRequest(ids)) } }
    }

    suspend fun tags(query: String): List<TagDto> =
        apiCall { client.get("v1/tags") { parameter("query", query) } }.bodyOrThrow<TagListDto>().items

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
