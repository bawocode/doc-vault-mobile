package app.docvault.data.offline

import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentsApi
import app.docvault.data.documents.PendingUpload
import app.docvault.data.remote.ApiJson
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeLibraryStore
import app.docvault.testing.FakeOfflineStore
import app.docvault.testing.doc
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** OFF-7: edits made offline are kept, shown at once, and sent once the server can take them. */
class OutboxTest {
    private val api = FakeApi()
    private val library = FakeLibraryStore()
    private val store = FakeOfflineStore()
    private var clock = 1_000L
    private val outbox = Outbox(store, library, DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(api.engine)), now = { clock++ })
    private var online = false
    private var server = doc("d1") // the fake server keeps state, like the real one

    private fun json(d: DocumentDto) = ApiJson.encodeToString(DocumentDto.serializer(), d)

    init {
        api.routes["PATCH /v1/documents/d1"] = { req ->
            if (!online) throw kotlinx.io.IOException("offline")
            val title = Regex("\"title\":\"([^\"]*)\"").find(api.bodyOf(req))?.groupValues?.get(1)
            val fav = Regex("\"favourite\":(true|false)").find(api.bodyOf(req))?.groupValues?.get(1)
            server = server.copy(
                title = title ?: server.title,
                favouritedAt = when (fav) { "true" -> server.favouritedAt ?: "2026-10-07T10:00:00Z"; "false" -> null; else -> server.favouritedAt },
            )
            respond(json(server), HttpStatusCode.OK, FakeApi.JSON)
        }
        api.routes["PUT /v1/documents/d1/categories"] = { req ->
            if (!online) throw kotlinx.io.IOException("offline")
            val ids = Regex("\"(c\\d)\"").findAll(api.bodyOf(req)).map { it.groupValues[1] }.toList()
            server = server.copy(categoryIds = ids)
            respond(json(server), HttpStatusCode.OK, FakeApi.JSON)
        }
    }

    /** Requests the fake server answered (offline attempts throw before a response). */
    private fun answered(path: String) = api.requests.filter { it.url.encodedPath == path }

    @Test fun anOfflineRenameShowsAtOnceAndIsSentOnReconnect() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", title = "Lease — Flat 4B")
        assertEquals("Lease — Flat 4B", library.document("d1")!!.title, "shown on this phone at once")
        assertEquals(1, store.outbox().size, "kept while offline")

        online = true
        assertTrue(outbox.flush())
        assertTrue(store.outbox().isEmpty())
        assertTrue(api.bodyOf(answered("/v1/documents/d1").last()).contains("Lease — Flat 4B"))
        assertEquals("Lease — Flat 4B", library.document("d1")!!.title)
    }

    @Test fun anOfflineFavouriteShowsAtOnceAndIsSentOnReconnect() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", favourite = true)
        assertTrue(library.document("d1")!!.favouritedAt != null, "in Favourites at once, offline")
        outbox.edit("d1", favourite = false)
        outbox.edit("d1", favourite = true)
        assertEquals(1, store.outbox().size, "only the final choice is kept")
        online = true
        assertTrue(outbox.flush())
        assertTrue(api.bodyOf(answered("/v1/documents/d1").last()).contains("\"favourite\":true"))
        assertEquals("2026-10-07T10:00:00Z", library.document("d1")!!.favouritedAt, "the server's time replaces the local one")
    }

    @Test fun lastWriterWinsPerField_onlyTheFinalValuesAreSent() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", title = "First")
        outbox.edit("d1", categoryIds = listOf("c1"))
        outbox.edit("d1", title = "Second")
        outbox.edit("d1", categoryIds = listOf("c2", "c3"))
        assertEquals(2, store.outbox().size, "one entry per field")
        val before = api.requests.size
        online = true
        outbox.flush()
        val after = api.requests.drop(before)
        assertEquals(listOf("/v1/documents/d1", "/v1/documents/d1/categories"), after.map { it.url.encodedPath })
        assertTrue(api.bodyOf(after[0]).contains("Second") && !api.bodyOf(after[0]).contains("First"))
        assertEquals(listOf("c2", "c3"), library.document("d1")!!.categoryIds)
    }

    @Test fun aQueuedUploadThatHasntStartedTakesTheEditWithIt() = runTest {
        library.addUpload(pending(uploadId = null))
        outbox.edit("d1", title = "Payslip — September", categoryIds = listOf("c1"))
        assertEquals("Payslip — September", library.upload("d1")!!.title)
        assertEquals(listOf("c1"), library.upload("d1")!!.categoryIds)
        assertTrue(store.outbox().isEmpty(), "travels with initiate, no outbox needed")
        assertTrue(api.requests.isEmpty())
    }

    @Test fun anUploadInProgressGetsItsEditAfterCompleting_noDuplicateDocument() = runTest {
        library.addUpload(pending(uploadId = "u1"))
        outbox.edit("d1", title = "Renamed while uploading", categoryIds = listOf("c1"))
        assertEquals("Renamed while uploading", library.upload("d1")!!.title, "the card shows it")
        online = true
        outbox.flush()
        assertEquals(0, api.requests.size, "waits for the upload")
        // The upload completes: the server document exists and the local upload row is gone.
        library.removeUpload("d1")
        library.upsert(doc("d1"))
        outbox.flush()
        assertEquals("Renamed while uploading", library.document("d1")!!.title)
        assertEquals(listOf("c1"), library.document("d1")!!.categoryIds)
        assertTrue(store.outbox().isEmpty())
        assertEquals(1, library.docs.value.size, "one document, no duplicate")
    }

    @Test fun aNewerEditMadeWhileSendingStaysQueued() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", title = "A")
        val old = store.outbox().single()
        store.putOutbox(old.copy(value = "B", updatedAt = old.updatedAt + 10)) // edited again meanwhile
        store.deleteOutbox(old) // the send of "A" finishing
        assertEquals("B", store.outbox().single().value)
    }

    @Test fun aSyncDoesNotUndoAPendingEditOnScreen() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", title = "Mine")
        library.upsert(doc("d1")) // a sync page writes the server's version
        outbox.reapply(listOf(doc("d1")))
        assertEquals("Mine", library.document("d1")!!.title)
    }

    @Test fun aDeletedDocumentDropsItsEdits() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", title = "X")
        api.routes["PATCH /v1/documents/d1"] = { respond("""{"error":{"code":"DOCUMENT_NOT_FOUND","message":"gone"}}""", HttpStatusCode.NotFound, FakeApi.JSON) }
        online = true
        assertTrue(outbox.flush())
        assertTrue(store.outbox().isEmpty())
    }

    @Test fun aNetworkFailureKeepsEverything() = runTest {
        library.upsert(doc("d1"))
        outbox.edit("d1", title = "X")
        assertFalse(outbox.flush())
        assertEquals(1, store.outbox().size)
    }

    private fun pending(uploadId: String?) = PendingUpload(
        documentId = "d1", stagedPath = "/s", thumbPath = null, filename = "payslip.pdf", title = "payslip",
        mimeType = "application/pdf", fileType = "pdf", sizeBytes = 10, sha256 = "ab".repeat(32), pageCount = 1,
        categoryIds = emptyList(), uploadId = uploadId, createdAt = 1,
    )
}
