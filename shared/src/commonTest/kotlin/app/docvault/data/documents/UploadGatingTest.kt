package app.docvault.data.documents

import app.docvault.data.remote.ApiJson
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.platform.NetworkStatus
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeLibraryStore
import app.docvault.testing.FakeLocalFiles
import app.docvault.testing.doc
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Stage 7: uploads wait while offline, and on mobile data when the user chose Wi-Fi only. */
class UploadGatingTest {
    private val api = FakeApi()
    private val s3 = MockEngine { respond("", HttpStatusCode.OK) }
    private val store = FakeLibraryStore()
    private val files = FakeLocalFiles().apply { contents["/staged/d1"] = ByteArray(4) }
    private val network = MutableStateFlow(NetworkStatus.Offline)
    private val wifiOnly = MutableStateFlow(false)
    private val queue = UploadQueue(
        DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(s3)),
        store, files, retryDelayMs = { 0L }, network = network, wifiOnly = wifiOnly,
    )
    private val upload = PendingUpload(
        documentId = "d1", stagedPath = "/staged/d1", thumbPath = null, filename = "a.pdf", title = "a",
        mimeType = "application/pdf", fileType = "pdf", sizeBytes = 4, sha256 = "ab".repeat(32), pageCount = 1,
        categoryIds = emptyList(), createdAt = 1,
    )

    private fun serverAccepts() {
        api.routes["POST /v1/uploads"] = {
            respond("""{"status":"upload","documentId":"d1","uploadId":"u1","partSize":5,"partCount":1,"parts":[{"partNumber":1,"url":"https://s3.test/p1","expiresAt":"2026-10-03T10:00:00.000Z"}]}""", HttpStatusCode.Created, FakeApi.JSON)
        }
        api.routes["POST /v1/uploads/u1/complete"] = {
            respond("""{"document":${ApiJson.encodeToString(DocumentDto.serializer(), doc("d1", status = "processing", stage = "read"))}}""", HttpStatusCode.OK, FakeApi.JSON)
        }
    }

    @Test fun offlineNothingIsSentAndTheCardSaysWaiting() = runTest {
        store.addUpload(upload)
        assertFalse(queue.drain(), "held back")
        assertEquals(0, api.requests.size)
        assertTrue(queue.progress.value.getValue("d1").waitingForNetwork)
        assertEquals(UploadWait.Network, queue.blockedBy())
    }

    @Test fun wifiOnlyOnMobileDataWaitsForWifi_thenUploadsOnWifi() = runTest {
        serverAccepts()
        store.addUpload(upload)
        wifiOnly.value = true
        network.value = NetworkStatus(online = true, unmetered = false)
        assertFalse(queue.drain())
        assertTrue(queue.progress.value.getValue("d1").waitingForWifi)
        assertEquals(0, api.requests.size)

        network.value = NetworkStatus(online = true, unmetered = true)
        assertTrue(queue.drain(), "nothing left")
        assertTrue(store.ups.value.isEmpty())
        assertEquals("processing", store.docs.value.getValue("d1").status)
    }

    @Test fun mobileDataAllowedUploadsOnMetered() = runTest {
        serverAccepts()
        store.addUpload(upload)
        network.value = NetworkStatus(online = true, unmetered = false)
        assertTrue(queue.drain())
        assertTrue(store.ups.value.isEmpty())
    }

    @Test fun pausedAndFailedItemsDontKeepTheWorkerAlive() = runTest {
        store.addUpload(upload.copy(state = UploadState.Paused))
        network.value = NetworkStatus.Unknown
        assertTrue(queue.drain())
        assertFalse(queue.hasWork())
    }
}
