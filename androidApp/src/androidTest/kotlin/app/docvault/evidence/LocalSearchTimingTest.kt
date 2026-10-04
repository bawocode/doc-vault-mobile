package app.docvault.evidence

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.docvault.data.db.createDatabase
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.KeyPointDto
import app.docvault.data.documents.SearchFilters
import app.docvault.data.documents.SqlLibraryStore
import app.docvault.data.documents.SyncResponseDto
import app.docvault.data.search.LocalSearch
import app.docvault.data.search.SqlSearchStore
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random
import kotlin.test.assertTrue

/**
 * SRCH-1: local keyword results within 150 ms of a keystroke with 5,000 cached cards. Measures the
 * whole local search call (FTS5 query, ranking, loading the matched cards, filters) for every prefix a
 * user types, after a warm-up. Run on the reference device for the acceptance number; emulator runs are
 * indicative.
 */
@RunWith(AndroidJUnit4::class)
class LocalSearchTimingTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun keystrokeToLocalResultsUnder150msWith5000Cards() = runBlocking {
        ctx.getDatabasePath("srch1.db").delete()
        val db = createDatabase { ctx.getDatabasePath("srch1.db").absolutePath }
        val library = SqlLibraryStore(db)
        val search = LocalSearch(SqlSearchStore(db), library)
        val rng = Random(7)
        val words = WORDS.split(' ')
        fun sentence(n: Int) = List(n) { words[rng.nextInt(words.size)] }.joinToString(" ")
        val cards = List(5_000) { i ->
            DocumentDto(
                id = "doc-%05d".format(i), title = "${sentence(3).replaceFirstChar { it.uppercase() }} $i", titleSource = "ai",
                originalFilename = "file-$i.pdf", fileType = "pdf", mimeType = "application/pdf", sizeBytes = 100_000,
                sha256 = "%064x".format(i), pageCount = 1 + i % 40, status = "ready", stage = "done",
                summary = sentence(24), keyPoints = List(3) { KeyPointDto(sentence(9)) }, summaryStatus = "done",
                indexStatus = "done", createdAt = "2026-09-%02dT10:00:00.000Z".format(1 + i % 28), updatedAt = "2026-09-28T10:00:00.000Z",
            )
        }
        val load0 = System.nanoTime()
        cards.chunked(500).forEach { library.applySyncPage(SyncResponseDto(it, emptyList(), emptyList(), "c", false)) }
        Log.i("SRCH1", "inserted 5000 cards in ${(System.nanoTime() - load0) / 1_000_000} ms")

        val typed = listOf("harbour", "insurance", "notice period", "tenant repair", "quarterly", "boiler")
            .flatMap { q -> (2..q.length).map { q.substring(0, it) } }
        repeat(2) { typed.forEach { search.search(it, SearchFilters()) } } // warm-up
        val times = typed.map { q ->
            val t0 = System.nanoTime()
            search.search(q, SearchFilters())
            (System.nanoTime() - t0) / 1_000_000.0
        }.sorted()
        val p50 = times[times.size / 2]
        val p95 = times[(times.size * 95) / 100]
        val summary = "SRCH-1: ${times.size} keystrokes over 5000 cards: p50=%.1f ms, p95=%.1f ms, max=%.1f ms".format(p50, p95, times.last())
        Log.i("SRCH1", summary)
        assertTrue(p95 < 150.0, summary)
    }

    private companion object {
        const val WORDS = "harbour insurance policy tenant repair notice period payment invoice quarterly report boiler " +
            "warranty receipt contract employment salary review deposit lease claim excess cover renewal schedule " +
            "manual battery update meeting minutes budget forecast travel expenses medical record school letter " +
            "bank statement tax return mortgage pension utility water electricity gas broadband phone vehicle"
    }
}
