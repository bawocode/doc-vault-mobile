package app.docvault.data.viewer

import app.docvault.data.documents.DocumentsApi
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.data.search.CachedFile
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeLocalFiles
import app.docvault.testing.FakeSearchStore
import app.docvault.testing.doc
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class DocumentCacheTest {
    private val api = FakeApi()
    private var s3Down = false
    private val s3Hits = mutableListOf<String>()
    private val s3 = MockEngine { req ->
        if (s3Down) throw kotlinx.io.IOException("offline")
        s3Hits += req.url.encodedPath
        when (req.url.encodedPath) {
            "/view.pdf" -> respond(ByteArray(3000) { 7 }, HttpStatusCode.OK)
            "/layout.json" -> respond(LAYOUT, HttpStatusCode.OK)
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
    private val store = FakeSearchStore()
    private val files = FakeLocalFiles()
    private var now = Instant.parse("2026-10-03T12:00:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val cache = DocumentCache(
        DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(s3)), store, files, clock,
    )
    private val d = doc("d1").copy(readyAt = "2026-10-01T00:00:00.000Z")

    init {
        api.routes["GET /v1/documents/d1/file"] = {
            respond("""{"viewUrl":"https://s3.test/view.pdf","originalUrl":"https://s3.test/original","layoutUrl":"https://s3.test/layout.json","expiresAt":"2026-10-03T12:05:00.000Z","viewSizeBytes":3000,"layoutVersion":1}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        api.routes["POST /v1/documents/d1/opened"] = { respond("", HttpStatusCode.NoContent) }
    }

    @Test fun firstOpenDownloadsFileAndLayoutAndIndexesPageText() = runTest {
        var progress = 0L
        val r = assertIs<OpenResult.Ready>(cache.open(d) { done, _ -> progress = done })
        assertEquals(3000, files.contents.getValue(r.viewPath).size)
        assertEquals(3000, progress)
        assertEquals("The notice period", r.layout!!.page(1)!!.text)
        assertEquals(listOf(1), store.pages.getValue("d1").map { it.n })
        assertEquals(1, api.count("POST /v1/documents/d1/opened"))
    }

    @Test fun cachedFilesOpenOfflineAndAreNotDownloadedTwice() = runTest {
        cache.open(d)
        s3Down = true
        api.routes["GET /v1/documents/d1/file"] = { throw kotlinx.io.IOException("offline") }
        val r = assertIs<OpenResult.Ready>(cache.open(d))
        assertEquals("The notice period", r.layout!!.page(1)!!.text)
        assertEquals(listOf("/view.pdf", "/layout.json"), s3Hits)
    }

    @Test fun offlineAndNeverOpenedIsNotOnPhone() = runTest {
        api.routes["GET /v1/documents/d1/file"] = { throw kotlinx.io.IOException("offline") }
        assertEquals(OpenResult.NotOnPhone, cache.open(d))
    }

    @Test fun aReReadDocumentIsFetchedAgain() = runTest {
        cache.open(d)
        cache.open(d.copy(readyAt = "2026-10-03T00:00:00.000Z"))
        assertEquals(2, s3Hits.count { it == "/view.pdf" })
    }

    @Test fun unsupportedTypesOfferTheOriginalOnly() = runTest {
        api.routes["GET /v1/documents/d1/file"] = {
            respond("""{"viewUrl":null,"originalUrl":"https://s3.test/original","layoutUrl":null,"expiresAt":"x","viewSizeBytes":null,"layoutVersion":null}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        assertEquals(OpenResult.Unsupported("https://s3.test/original"), cache.open(d))
    }

    @Test fun sweepRemovesFilesUnopenedFor30DaysAndDeletedDocuments() = runTest {
        cache.open(d)
        store.files["gone"] = CachedFile("gone", "/viewer/gone/view.pdf", null, 1, "v", now.toEpochMilliseconds())
        cache.sweep { it == "d1" }
        assertEquals(setOf("d1"), store.files.keys)
        now += 31.days
        cache.sweep { true }
        assertEquals(emptySet(), store.files.keys)
        assertEquals(emptySet(), files.contents.keys.filter { it.startsWith("/viewer/d1/") }.toSet())
    }

    private companion object {
        const val LAYOUT = """{"v":1,"pages":[{"n":1,"w":595,"h":842,"rot":0,"ocr":false,"text":"The notice period","words":[[0,3,0.1,0.1,0.15,0.12]]}]}"""
    }
}
