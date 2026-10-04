package app.docvault.data.documents

import app.docvault.data.remote.ApiJson
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeLibraryStore
import app.docvault.testing.FakeLocalFiles
import app.docvault.testing.doc
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UploadQueueTest {
    private val api = FakeApi()
    private val s3Requests = mutableListOf<HttpRequestData>()
    private var s3Handler: (HttpRequestData) -> HttpStatusCode = { HttpStatusCode.OK }
    private val s3 = MockEngine { req ->
        s3Requests += req
        respond("", s3Handler(req))
    }
    private val store = FakeLibraryStore()
    private val files = FakeLocalFiles()
    private val queue = UploadQueue(
        DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(s3)),
        store,
        files,
        retryDelayMs = { 0L },
    )

    // 12 bytes in 5-byte parts → parts of 5, 5, 2 bytes.
    private val bytes = ByteArray(12) { it.toByte() }
    private val upload = PendingUpload(
        documentId = "d1", stagedPath = "/staged/d1", thumbPath = null, filename = "lease.pdf", title = "lease",
        mimeType = "application/pdf", fileType = "pdf", sizeBytes = 12, sha256 = "ab".repeat(32), pageCount = 1,
        categoryIds = listOf("c1"), createdAt = 1,
    )

    init {
        files.contents["/staged/d1"] = bytes
    }

    private fun parts(vararg n: Int) = n.joinToString(",", "[", "]") { """{"partNumber":$it,"url":"https://s3.test/p$it?sig=1","expiresAt":"2026-10-03T10:00:00.000Z"}""" }
    private fun completed() = """{"document":${ApiJson.encodeToString(DocumentDto.serializer(), doc("d1", status = "processing", stage = "read"))}}"""

    private suspend fun <T> Flow<T>.await(predicate: (T) -> Boolean): T =
        withContext(Dispatchers.Default) { withTimeout(5_000) { first(predicate) } }

    private fun putBodies() = s3Requests.filter { it.method == HttpMethod.Put }.associate {
        it.url.encodedPath to (it.body as OutgoingContent.ByteArrayContent).bytes()
    }

    @Test fun uploadsEveryPartThenCompletesAndCleansUp() = runTest {
        api.routes["POST /v1/uploads"] = { req ->
            val body = api.bodyOf(req)
            assertTrue(""""categoryIds":["c1"]""" in body && """"documentId":"d1"""" in body, body)
            assertTrue(""""title"""" !in body, "a filename-derived title is not sent as a user title: $body")
            respond("""{"status":"upload","documentId":"d1","uploadId":"u1","partSize":5,"partCount":3,"parts":${parts(1, 2, 3)}}""", HttpStatusCode.Created, FakeApi.JSON)
        }
        api.routes["POST /v1/uploads/u1/complete"] = { respond(completed(), HttpStatusCode.OK, FakeApi.JSON) }
        val runner = launch(Dispatchers.Default) { queue.run() }
        queue.enqueue(upload)
        store.ups.await { it.isEmpty() }
        runner.cancel()

        val bodies = putBodies()
        assertContentEquals(bytes.copyOfRange(0, 5), bodies.getValue("/p1"))
        assertContentEquals(bytes.copyOfRange(5, 10), bodies.getValue("/p2"))
        assertContentEquals(bytes.copyOfRange(10, 12), bodies.getValue("/p3"))
        assertTrue(s3Requests.none { it.headers["Authorization"] != null }, "presigned PUTs must not carry a bearer token")
        assertEquals("processing", store.docs.value.getValue("d1").status)
        assertEquals(listOf("/staged/d1"), files.deleted)
    }

    @Test fun duplicateBytesAreLinkedWithoutUploading() = runTest {
        api.routes["POST /v1/uploads"] = {
            respond("""{"status":"duplicate","documentId":"existing","linkedCategoryIds":["c1"]}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        val runner = launch(Dispatchers.Default) { queue.run() }
        val outcome = launch(Dispatchers.Default) { assertEquals(UploadOutcome.Duplicate("lease"), queue.outcomes.first()) }
        queue.enqueue(upload)
        store.ups.await { it.isEmpty() }
        outcome.join()
        runner.cancel()
        assertTrue(s3Requests.isEmpty())
    }

    @Test fun resumesFromTheServersListOfCompletedParts() = runTest {
        store.addUpload(upload.copy(uploadId = "u1", partSize = 5, partCount = 3, partsDone = setOf(1), state = UploadState.Uploading))
        api.routes["GET /v1/uploads/u1"] = {
            respond("""{"status":"active","documentId":"d1","partSize":5,"partCount":3,"completedParts":[1,2]}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        api.routes["POST /v1/uploads/u1/parts"] = { req ->
            assertEquals("""{"partNumbers":[3]}""", api.bodyOf(req))
            respond("""{"parts":${parts(3)}}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        api.routes["POST /v1/uploads/u1/complete"] = { respond(completed(), HttpStatusCode.OK, FakeApi.JSON) }
        val runner = launch(Dispatchers.Default) { queue.run() }
        store.ups.await { it.isEmpty() }
        runner.cancel()
        assertEquals(setOf("/p3"), putBodies().keys)
    }

    private fun refreshedParts() { // fresh URLs carry sig=2
        api.routes["POST /v1/uploads/u1/parts"] = { req ->
            val wanted = Regex("\\d+").findAll(api.bodyOf(req)).map { it.value.toInt() }.toList()
            respond("""{"parts":[${wanted.joinToString(",") { """{"partNumber":$it,"url":"https://s3.test/p$it?sig=2","expiresAt":"2026-10-03T10:20:00.000Z"}""" }}]}""", HttpStatusCode.OK, FakeApi.JSON)
        }
    }

    private fun startsUpload() {
        api.routes["POST /v1/uploads"] = {
            respond("""{"status":"upload","documentId":"d1","uploadId":"u1","partSize":5,"partCount":3,"parts":${parts(1, 2, 3)}}""", HttpStatusCode.Created, FakeApi.JSON)
        }
        api.routes["POST /v1/uploads/u1/complete"] = { respond(completed(), HttpStatusCode.OK, FakeApi.JSON) }
    }

    @Test fun aDroppedConnectionResumesFromTheServersProgress() = runTest {
        var puts = 0
        s3Handler = { if (++puts == 2) throw kotlinx.io.IOException("connection reset") else HttpStatusCode.OK }
        startsUpload()
        refreshedParts()
        api.routes["GET /v1/uploads/u1"] = {
            respond("""{"status":"active","documentId":"d1","partSize":5,"partCount":3,"completedParts":[1]}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        val runner = launch(Dispatchers.Default) { queue.run() }
        queue.enqueue(upload)
        store.ups.await { it.isEmpty() }
        runner.cancel()
        assertEquals(1, api.count("GET /v1/uploads/u1"), "after the drop, progress is re-read from the server")
        val sent = s3Requests.filter { it.method == HttpMethod.Put }.map { it.url.encodedPath }
        assertEquals(listOf("/p1", "/p2", "/p2", "/p3"), sent, "part 1 is not sent twice")
    }

    @Test fun expiredPresignedUrlsAreRefreshedOnce() = runTest {
        s3Handler = { req -> if (req.url.encodedPath == "/p2" && req.url.parameters["sig"] == "1") HttpStatusCode.Forbidden else HttpStatusCode.OK }
        startsUpload()
        refreshedParts()
        val runner = launch(Dispatchers.Default) { queue.run() }
        queue.enqueue(upload)
        store.ups.await { it.isEmpty() }
        runner.cancel()
        val sent = s3Requests.filter { it.method == HttpMethod.Put }.map { "${it.url.encodedPath}?${it.url.parameters["sig"]}" }
        assertEquals(listOf("/p1?1", "/p2?1", "/p2?2", "/p3?2"), sent)
    }

    @Test fun serverRefusalFailsTheUploadWithItsCode() = runTest {
        api.routes["POST /v1/uploads"] = { respond(FakeApi.error("QUOTA_EXCEEDED_STORAGE"), HttpStatusCode.Forbidden, FakeApi.JSON) }
        val runner = launch(Dispatchers.Default) { queue.run() }
        queue.enqueue(upload)
        val failed = store.ups.await { it["d1"]?.state == UploadState.Failed }
        runner.cancel()
        assertEquals("QUOTA_EXCEEDED_STORAGE", failed.getValue("d1").errorCode)
    }

    @Test fun pausedUploadsWaitUntilResumed() = runTest {
        store.addUpload(upload.copy(state = UploadState.Paused))
        api.routes["POST /v1/uploads"] = {
            respond("""{"status":"upload","documentId":"d1","uploadId":"u1","partSize":5,"partCount":3,"parts":${parts(1, 2, 3)}}""", HttpStatusCode.Created, FakeApi.JSON)
        }
        api.routes["POST /v1/uploads/u1/complete"] = { respond(completed(), HttpStatusCode.OK, FakeApi.JSON) }
        val runner = launch(Dispatchers.Default) { queue.run() }
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(200) }
        assertEquals(0, api.count("POST /v1/uploads"))
        queue.resume("d1")
        store.ups.await { it.isEmpty() }
        runner.cancel()
        assertEquals(3, putBodies().size)
    }
}
