package app.docvault.ui.library

import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentProgress
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.UploadProgress
import app.docvault.data.documents.UploadState
import app.docvault.testing.doc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LibraryCardsTest {
    private val pending = PendingUpload(
        documentId = "u1", stagedPath = "/s", thumbPath = "local-u1.png", filename = "Lease.pdf", title = "Lease",
        mimeType = "application/pdf", fileType = "pdf", sizeBytes = 1_800_000, sha256 = "a".repeat(64), pageCount = 9,
        categoryIds = emptyList(), uploadId = "x", partSize = 5_242_880, partCount = 1, createdAt = 5,
    )

    @Test fun statusDrivesTheVariant() {
        val cards = buildCards(
            docs = listOf(
                doc("r", ocr = true).copy(categoryIds = listOf("c1", "c2")),
                doc("p", status = "processing", stage = "read"),
                doc("s", status = "processing", stage = "summarise"),
                doc("f", status = "failed", stage = "read", failureCode = "PDF_ENCRYPTED"),
            ),
            uploads = listOf(pending),
            uploadProgress = mapOf("u1" to UploadProgress(828_000)),
            live = mapOf("p" to DocumentProgress("p", "read", detail = "ocr")),
            categories = listOf(CategoryDto("c1", "Work", "work", "briefcase", null, 0, 1), CategoryDto("c2", "Finance", "finance", "wallet", null, 1, 1)),
        )
        val up = assertIs<CardModel.Uploading>(cards[0])
        assertEquals("PDF · 1.8 MB · Uploading 46 %", up.meta)
        assertTrue(up.hasLocalThumb)
        val ready = assertIs<CardModel.Ready>(cards[1])
        assertEquals("Work +1", ready.category)
        assertTrue(ready.scanned)
        val reading = assertIs<CardModel.Processing>(cards[2])
        assertEquals(Step.Read, reading.step)
        assertTrue(reading.meta.endsWith("Reading a scanned page"), reading.meta)
        assertEquals(Step.Summarise, assertIs<CardModel.Processing>(cards[3]).step)
        val failed = assertIs<CardModel.Failed>(cards[4])
        assertTrue(failed.failure.canRetry && failed.failure.canKeepFile)
        assertTrue("password" in failed.failure.body)
    }

    @Test fun anUploadThatReachedTheServerShowsOnceAsTheServerCard() {
        val cards = buildCards(listOf(doc("u1", status = "processing", stage = "read")), listOf(pending), emptyMap(), emptyMap(), emptyList())
        assertEquals(1, cards.size)
        assertIs<CardModel.Processing>(cards.single())
    }

    @Test fun failedAndPausedUploads() {
        val paused = buildCards(emptyList(), listOf(pending.copy(state = UploadState.Paused, partsDone = emptySet())), emptyMap(), emptyMap(), emptyList())
        val p = assertIs<CardModel.Uploading>(paused.single())
        assertTrue(p.paused && p.meta.endsWith("Paused at 0 %"))
        val failed = buildCards(emptyList(), listOf(pending.copy(state = UploadState.Failed, errorCode = "QUOTA_EXCEEDED_STORAGE")), emptyMap(), emptyMap(), emptyList())
        val f = assertIs<CardModel.Uploading>(failed.single())
        assertEquals("You're out of storage space", f.failure?.headline)
        assertFalse(f.failure!!.canRetry)
    }

    @Test fun screenReadersHearOneSentence() {
        val card = buildCards(listOf(doc("r")), emptyList(), emptyMap(), emptyMap(), emptyList()).single()
        assertEquals("Doc r, PDF, 9 pages, ${card.let { (it as CardModel.Ready).meta.substringAfterLast(" · ") }}, ready.", card.spokenSummary())
    }

    @Test fun permanentFailuresThatRetryingCannotFixOfferNoRetry() {
        for (code in listOf("UNSUPPORTED_TYPE", "TOO_LARGE", "HASH_MISMATCH", "UPLOAD_EXPIRED")) {
            assertFalse(LibraryCopy.failure("read", code).canRetry, code)
        }
        assertTrue(LibraryCopy.failure("read", "READ_FAILED").canRetry)
    }

    @Test fun confirmLabelCountsUploadsAndLinks() {
        assertEquals("Upload 2 and link 1", confirmLabel(stateWith(uploads = 2, links = 1)))
        assertEquals("Link 1", confirmLabel(stateWith(uploads = 0, links = 1)))
        assertEquals("Upload 3", confirmLabel(stateWith(uploads = 3, links = 0)))
    }

    @Test fun sizes() {
        assertEquals("212 KB", LibraryCopy.size(212_000))
        assertEquals("1.8 MB", LibraryCopy.size(1_843_200))
        assertEquals("3.1 MB", LibraryCopy.size(3_100_000))
    }

    private fun stateWith(uploads: Int, links: Int): AddPickerState {
        val staged = app.docvault.data.documents.StagedFile("/p", 100, "0".repeat(64), 1, null)
        val file = app.docvault.data.documents.PickedFile("u", "a.pdf", 100, "application/pdf")
        val items = List(uploads) { PickItem("n$it", file, "pdf", staged) } +
            List(links) { PickItem("l$it", file, "pdf", staged, duplicateOf = doc("x$it")) }
        return AddPickerState(items)
    }
}
