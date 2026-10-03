package app.docvault.data.documents

import app.docvault.data.remote.ApiException
import app.docvault.data.remote.ApiJson
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeLibraryStore
import app.docvault.testing.doc
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SyncEngineTest {
    private val api = FakeApi()
    private val store = FakeLibraryStore()
    private val engine = SyncEngine(DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(api.engine)), store)

    private fun page(docs: List<DocumentDto>, next: String, more: Boolean, tombstones: List<TombstoneDto> = emptyList()) =
        ApiJson.encodeToString(SyncResponseDto.serializer(), SyncResponseDto(docs, emptyList(), tombstones, next, more))

    @Test fun pagesUntilDoneAndKeepsTheLastCursor() = runTest {
        api.routes["GET /v1/sync"] = { req ->
            when (req.url.parameters["cursor"]) {
                null -> respond(page(listOf(doc("a")), "c1", more = true), HttpStatusCode.OK, FakeApi.JSON)
                "c1" -> respond(page(listOf(doc("b")), "c2", more = false), HttpStatusCode.OK, FakeApi.JSON)
                else -> respondError(HttpStatusCode.BadRequest)
            }
        }
        engine.syncNow()
        assertEquals(setOf("a", "b"), store.docs.value.keys)
        assertEquals("c2", store.savedCursor)
        assertEquals(SyncEngine.Status.Idle, engine.status.value)
    }

    @Test fun incrementalSyncSendsTheCursorAndAppliesTombstones() = runTest {
        store.savedCursor = "c2"
        store.upsert(doc("a"))
        store.upsert(doc("b"))
        api.routes["GET /v1/sync"] = { req ->
            assertEquals("c2", req.url.parameters["cursor"])
            respond(page(listOf(doc("b", status = "processing")), "c3", more = false, listOf(TombstoneDto("document", "a"))), HttpStatusCode.OK, FakeApi.JSON)
        }
        engine.syncNow()
        assertNull(store.docs.value["a"])
        assertEquals("processing", store.docs.value.getValue("b").status)
        assertEquals("c3", store.savedCursor)
    }

    @Test fun expiredCursorTriggersAFullSyncThatDropsWhatTheServerNoLongerHas() = runTest {
        store.savedCursor = "ancient"
        store.upsert(doc("gone"))
        store.upsert(doc("kept"))
        api.routes["GET /v1/sync"] = { req ->
            if (req.url.parameters["cursor"] == "ancient") {
                respond(FakeApi.error("SYNC_RESET"), HttpStatusCode.Gone, FakeApi.JSON)
            } else {
                respond(page(listOf(doc("kept")), "fresh", more = false), HttpStatusCode.OK, FakeApi.JSON)
            }
        }
        engine.syncNow()
        assertEquals(setOf("kept"), store.docs.value.keys)
        assertEquals("fresh", store.savedCursor)
    }

    @Test fun offlineIsReportedAndLocalDataIsKept() = runTest {
        store.upsert(doc("a"))
        api.routes["GET /v1/sync"] = { throw kotlinx.io.IOException("no route to host") }
        assertFailsWith<ApiException.Network> { engine.syncNow() }
        assertEquals(SyncEngine.Status.Failed(offline = true), engine.status.value)
        assertEquals(setOf("a"), store.docs.value.keys)
    }

    @Test fun thumbnailRedirectIsReadNotFollowed() = runTest {
        val docs = DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(api.engine))
        api.routes["GET /v1/documents/d1/thumbnail"] = {
            respond("", HttpStatusCode.Found, io.ktor.http.headersOf(io.ktor.http.HttpHeaders.Location, "https://s3.test/thumb-m.webp?sig=1"))
        }
        assertEquals("https://s3.test/thumb-m.webp?sig=1", docs.thumbnailUrl("d1", "m"))
        assertNull(docs.thumbnailUrl("missing", "m"))
        assertEquals(0, api.count("GET /thumb-m.webp"))
    }
}
