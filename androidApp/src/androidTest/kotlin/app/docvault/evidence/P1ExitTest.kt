package app.docvault.evidence

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.docvault.data.db.createDatabase
import app.docvault.data.documents.DocumentsApi
import app.docvault.data.documents.SearchFilters
import app.docvault.data.documents.SqlLibraryStore
import app.docvault.data.documents.SyncEngine
import app.docvault.data.remote.SessionHooks
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.data.search.HitSource
import app.docvault.data.search.LocalSearch
import app.docvault.data.search.SearchList
import app.docvault.data.search.SearchMerge
import app.docvault.data.search.SearchRow
import app.docvault.data.search.SqlSearchStore
import io.ktor.client.plugins.auth.providers.BearerTokens
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertTrue

/**
 * G-1 / P1 exit criterion: with 100 uploaded fixture documents, a distinctive phrase from any one of
 * them returns that document in the top 3 within 2 s, end to end on the device. Runs the app's real
 * Search Mode A path — local FTS5 search, the server keyword search over the network, and the merge —
 * against a real local backend (everything the Search screen does except drawing).
 *
 * Needs `androidTest/assets/p1exit-manifest.json` from scripts/evidence/p1_exit_prepare.py; skipped
 * without it.
 */
@RunWith(AndroidJUnit4::class)
class P1ExitTest {
    private val testCtx = InstrumentationRegistry.getInstrumentation().context
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun everyDocumentIsFoundInTheTop3Within2Seconds() = runBlocking {
        val raw = runCatching { testCtx.assets.open("p1exit-manifest.json").bufferedReader().readText() }.getOrNull()
        assumeTrue("no P1 manifest (run scripts/evidence/p1_exit_prepare.py)", raw != null)
        val m = JSONObject(raw!!)
        var tokens = BearerTokens(m.getString("accessToken"), m.getString("refreshToken"))
        val client = createHttpClient(
            m.getString("apiBaseUrl"),
            session = object : SessionHooks {
                override fun currentTokens() = tokens
                override fun tokensRefreshed(access: String, refresh: String) { tokens = BearerTokens(access, refresh) }
                override suspend fun sessionEnded() = error("session ended")
            },
        )
        val api = DocumentsApi(client, createTransferClient())
        ctx.getDatabasePath("p1exit.db").delete()
        val db = createDatabase { ctx.getDatabasePath("p1exit.db").absolutePath }
        val library = SqlLibraryStore(db)
        val local = LocalSearch(SqlSearchStore(db), library)
        SyncEngine(api, library).syncNow()

        val docs = m.getJSONArray("documents")
        val rows = mutableListOf<String>()
        val summaries = mutableListOf<String>()
        var totalMisses = 0
        // Pass 1: the full distinctive phrase. Pass 2 (harder): only its two words, each shared by
        // about ten other documents, so ranking alone must put the right one in the top 3.
        for (pass in listOf("phrase", "two-words")) {
        val times = mutableListOf<Long>()
        var misses = 0
        for (i in 0 until docs.length()) {
            val d = docs.getJSONObject(i)
            val full = d.getString("phrase")
            val phrase = if (pass == "phrase") full else full.split(' ').take(2).joinToString(" ")
            val expected = d.getString("documentId")
            val t0 = System.nanoTime()
            val localRows = local.search(phrase, SearchFilters()).map { it.row }
            val server = api.searchLexical(phrase, SearchFilters()).items
                .filter { library.document(it.documentId) != null }
                .map { SearchRow(it.documentId, HitSource.Server, null) }
            val merged = SearchMerge.mergeServerKeyword(SearchList(keyword = localRows), server)
            val ms = (System.nanoTime() - t0) / 1_000_000
            val rank = merged.keyword.indexOfFirst { it.documentId == expected }
            times += ms
            if (rank !in 0..2 || ms >= 2_000) misses++
            rows += "%-9s %3d  rank=%-2s  %5d ms  %s".format(pass, i, if (rank < 0) "-" else (rank + 1).toString(), ms, phrase)
        }
        val sorted = times.sorted()
        summaries += "P1 exit [$pass]: ${docs.length()} queries, misses=$misses, p50=${sorted[sorted.size / 2]} ms, " +
            "p95=${sorted[(sorted.size * 95) / 100]} ms, max=${sorted.last()} ms"
        totalMisses += misses
        }
        File(ctx.filesDir, "p1exit-report.txt").writeText((rows + summaries).joinToString("\n"))
        rows.forEach { Log.i("P1Exit", it) }
        summaries.forEach { Log.i("P1Exit", it) }
        assertTrue(totalMisses == 0, summaries.joinToString("; "))
    }
}
