package app.docvault.evidence

import app.docvault.data.db.DatabasePath
import app.docvault.data.db.createDatabase
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.SqlLibraryStore
import app.docvault.data.offline.OutboxEntry
import app.docvault.data.offline.SavedAnswer
import app.docvault.data.offline.SqlOfflineStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The SQLite stores against a real database file, on a device (the bundled SQLite has no host-JVM build). The fakes can't catch driver rules (this project's
 * driver is asynchronous: synchronous `executeAs…` calls crash at runtime), so the queries run here.
 */
@RunWith(AndroidJUnit4::class)
class SqlStoresTest {
    private val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("dv-db-${System.nanoTime()}").apply { mkdirs() }
    private val db = createDatabase(DatabasePath { name -> dir.resolve(name).absolutePath })
    private val offline = SqlOfflineStore(db)
    private val library = SqlLibraryStore(db)

    @Test fun settings() = runBlocking {
        assertNull(offline.setting("upload_on_mobile_data"))
        assertNull(offline.settingFlow("upload_on_mobile_data").first())
        offline.putSetting("upload_on_mobile_data", "false")
        assertEquals("false", offline.settingFlow("upload_on_mobile_data").first())
    }

    @Test fun outboxKeepsOneEntryPerFieldAndDeletesOnlyWhatWasSent() = runBlocking {
        offline.putOutbox(OutboxEntry("d1", "title", "A", 1))
        offline.putOutbox(OutboxEntry("d1", "title", "B", 2))
        offline.putOutbox(OutboxEntry("d1", "categoryIds", "[\"c1\"]", 3))
        assertEquals(listOf("B", "[\"c1\"]"), offline.outbox().map { it.value })
        assertEquals(2L, offline.outboxCount().first())
        offline.deleteOutbox(OutboxEntry("d1", "title", "A", 1)) // stale: B replaced it
        assertEquals(2, offline.outboxFor("d1").size)
        offline.deleteOutbox(OutboxEntry("d1", "title", "B", 2))
        assertEquals(listOf("categoryIds"), offline.outboxFor("d1").map { it.field })
    }

    @Test fun savedAnswersKeepTheMostRecent() = runBlocking {
        for (i in 1..25) offline.putSavedAnswer(SavedAnswer("k$i", "{}", "2026-10-06T00:00:%02d.000Z".format(i)), keep = 20)
        val all = offline.savedAnswers()
        assertEquals(20, all.size)
        assertEquals("k25", all.first().conversationId)
        assertNull(offline.savedAnswer("k1"))
    }

    @Test fun editingAPendingUpload() = runBlocking {
        val u = PendingUpload(
            documentId = "d1", stagedPath = "/s", thumbPath = null, filename = "a.pdf", title = "a", mimeType = "application/pdf",
            fileType = "pdf", sizeBytes = 10, sha256 = "ab".repeat(32), pageCount = 1, categoryIds = emptyList(), createdAt = 1,
        )
        library.addUpload(u)
        assertTrue(library.editPendingUpload("d1", "Renamed", listOf("c1")), "not started: travels with initiate")
        assertEquals("Renamed", library.upload("d1")!!.title)
        library.setUploadSession("d1", "u1", 5, 2)
        assertFalse(library.editPendingUpload("d1", "Again", listOf("c2")), "started: needs the outbox")
        assertEquals("Again", library.upload("d1")!!.title, "the card still shows it")
        assertFalse(library.editPendingUpload("missing", "x", emptyList()))
    }

    @Test fun signOutClearsEverything() = runBlocking {
        offline.putSetting("k", "v")
        offline.putOutbox(OutboxEntry("d1", "title", "A", 1))
        offline.putSavedAnswer(SavedAnswer("k1", "{}", "2026"), keep = 20)
        offline.clear()
        assertNull(offline.setting("k"))
        assertTrue(offline.outbox().isEmpty())
        assertTrue(offline.savedAnswers().isEmpty())
    }
}
