package app.docvault.ui.search

import app.docvault.data.documents.DocumentsApi
import app.docvault.data.intelligence.IntelligenceApi
import app.docvault.data.remote.createHttpClient
import app.docvault.data.remote.createTransferClient
import app.docvault.data.search.CardHit
import app.docvault.data.search.HitSource
import app.docvault.data.search.LocalSearch
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeLibraryStore
import app.docvault.testing.FakeSearchStore
import app.docvault.testing.doc
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Search Mode A's "Related by meaning" tail (ADR-0002, Stage 5). */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val api = FakeApi()
    private val library = FakeLibraryStore()
    private val store = FakeSearchStore()
    private val vm by lazy {
        SearchViewModel(
            LocalSearch(store, library),
            DocumentsApi(createHttpClient("http://api.test/", api.engine), createTransferClient(api.engine)),
            library,
            store,
            IntelligenceApi(createHttpClient("http://api.test/", api.engine)),
        )
    }

    private fun factsReply(intent: String, confident: Boolean, vararg docs: String, source: String = "rules") =
        """{"plan":{"intent":"$intent","confident":$confident,"understood":["Insurance","Expiry dates"],"source":"$source"},"items":[${docs.joinToString(",") { d ->
            """{"documentId":"$d","documentTitle":"Policy $d","docType":"insurance_policy","fact":{"id":"f-$d","kind":"date_event","type":"expiry","label":"Expires","valueText":"18 March 2027","valueDate":"2027-03-18","quote":"expires on 18 March 2027","page":2,"charStart":10,"charEnd":35,"confidence":0.9,"needsReview":false,"status":"suggested","leadDays":[30,7]}}"""
        }}],"documentCount":${docs.size}}"""

    private fun factsCalls() = api.requests.filter { it.url.encodedPath == "/v1/search/facts" }

    private fun hit(id: String, label: String? = null) =
        """{"kind":"document","documentId":"$id","score":0.5,"match":{"page":2,"headingPath":[],"snippet":"text of $id","highlights":[],"chunkId":"c-$id","charRange":[0,10]}${label?.let { ""","relatedLabel":"$it"""" } ?: ""}}"""

    private suspend fun given(local: List<String>, server: List<String>, related: List<String>, degraded: Boolean = false) {
        if ("GET /v1/search/facts" !in api.routes) {
            api.routes["GET /v1/search/facts"] = { respond(factsReply("find", false), HttpStatusCode.OK, FakeApi.JSON) }
        }
        (local + server + related).distinct().forEach { library.upsert(doc(it)) }
        store.cardHits = local.mapIndexed { i, id -> CardHit(id, i.toDouble()) }
        api.routes["GET /v1/search/lexical"] = {
            respond("""{"items":[${server.joinToString(",") { hit(it) }}],"total":${server.size}}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        api.routes["GET /v1/search/semantic"] = {
            respond("""{"items":[${related.joinToString(",") { hit(it, "cancellation") }}],"degraded":$degraded}""", HttpStatusCode.OK, FakeApi.JSON)
        }
    }

    /**
     * MockEngine answers on its own dispatcher, so virtual time alone can't settle a request: run the
     * scheduler, yield a little real time for responses, repeat until the condition holds.
     */
    private suspend fun TestScope.settle(done: (SearchState) -> Boolean) {
        repeat(300) {
            advanceUntilIdle()
            if (done(vm.state.value)) return
            withContext(Dispatchers.Default) { delay(10) }
        }
        error("search never settled: ${vm.state.value}")
    }

    private fun semanticCalls() = api.requests.filter { it.url.encodedPath == "/v1/search/semantic" }

    @Test fun relatedRowsAppendBelowKeywordRowsExcludingWhatIsShown() = test {
        given(local = listOf("a"), server = listOf("a", "b"), related = listOf("c", "d"))
        vm.onQuery("cancel policy")
        settle { it.settled }

        val s = vm.state.value
        assertEquals(listOf("a", "b"), s.list.keyword.map { it.documentId }, "keyword rows stay in place")
        assertEquals(listOf("c", "d"), s.list.related.map { it.documentId })
        assertTrue(s.list.related.all { it.source == HitSource.Related && it.relatedLabel == "cancellation" })
        assertFalse(s.relatedPending)
        assertTrue(s.settled)
        val call = semanticCalls().single()
        assertEquals("cancel policy", call.url.parameters["q"])
        assertEquals(setOf("a", "b"), call.url.parameters["exclude"]!!.split(",").toSet(), "documents on screen are excluded")
    }

    @Test fun onlyTheQueryTheUserPausedOnAsksForRelatedResults() = test {
        given(local = listOf("a"), server = emptyList(), related = listOf("c"))
        vm.onQuery("can")
        dispatcher.scheduler.advanceTimeBy(100)
        vm.onQuery("cance")
        dispatcher.scheduler.advanceTimeBy(100)
        vm.onQuery("cancel")
        settle { it.settled }
        assertEquals(listOf("cancel"), semanticCalls().map { it.url.parameters["q"] })
    }

    @Test fun relatedResultsAloneAreShownInsteadOfNoResults() = test {
        given(local = emptyList(), server = emptyList(), related = listOf("c"))
        vm.onQuery("ending my lease early")
        dispatcher.scheduler.advanceTimeBy(50)
        assertFalse(vm.state.value.settled, "no 'No results' flash while the related tail is pending")
        settle { it.settled }
        assertEquals(emptyList(), vm.state.value.list.keyword)
        assertEquals(listOf("c"), vm.state.value.list.related.map { it.documentId })
    }

    @Test fun embeddingServiceDownKeepsKeywordResultsAndSaysSo() = test {
        given(local = listOf("a"), server = emptyList(), related = emptyList(), degraded = true)
        vm.onQuery("lease")
        settle { it.settled }
        assertEquals(listOf("a"), vm.state.value.list.keyword.map { it.documentId })
        assertTrue(vm.state.value.relatedUnavailable)
    }

    @Test fun aRelatedCallThatTimesOutIsNotReportedAsOffline() = test {
        given(local = listOf("a"), server = listOf("a"), related = listOf("c"))
        api.routes["GET /v1/search/semantic"] = { throw kotlinx.io.IOException("timeout") }
        vm.onQuery("penalty for overdue bills")
        settle { it.settled }
        assertFalse(vm.state.value.offline, "keyword search reached the server, so the app is online")
        assertTrue(vm.state.value.relatedUnavailable)
        assertEquals(listOf("a"), vm.state.value.list.keyword.map { it.documentId })
    }

    @Test fun offlineSkipsTheRelatedTail() = test {
        given(local = listOf("a"), server = emptyList(), related = listOf("c"))
        api.routes["GET /v1/search/lexical"] = { throw kotlinx.io.IOException("offline") }
        vm.onQuery("lease")
        settle { it.settled }
        assertTrue(vm.state.value.offline)
        assertFalse(vm.state.value.relatedPending)
        assertTrue(semanticCalls().isEmpty())
        assertEquals(listOf("a"), vm.state.value.list.keyword.map { it.documentId })
    }

    @Test fun aQuestionIsAnsweredFromTheDocumentsDetails() = test {
        api.routes["GET /v1/search/facts"] = { respond(factsReply("answer", true, "p1"), HttpStatusCode.OK, FakeApi.JSON) }
        given(local = emptyList(), server = emptyList(), related = emptyList())
        vm.onQuery("when does my insurance expire?")
        settle { it.settled && it.facts != null }
        val f = vm.state.value.facts!!
        assertEquals("p1", f.items.single().documentId)
        assertEquals(listOf("Insurance", "Expiry dates"), f.plan.understood)
        val target = f.items.single().target()
        assertEquals(2, target.page)
        assertEquals(10 until 35, target.range, "Go to passage highlights the quote")
        assertEquals(1, factsCalls().size)
        assertEquals(null, factsCalls().single().url.parameters["deep"], "typing never asks the model")
    }

    @Test fun searchOnTheKeyboardAsksTheModelOnlyWhenTheRulesWerentSure() = test {
        api.routes["GET /v1/search/facts"] = { req ->
            if (req.url.parameters["deep"] == "true") respond(factsReply("answer", true, "m1", source = "model"), HttpStatusCode.OK, FakeApi.JSON)
            else respond(factsReply("answer", false), HttpStatusCode.OK, FakeApi.JSON)
        }
        given(local = emptyList(), server = emptyList(), related = emptyList())
        vm.onQuery("my cover for the motor")
        settle { it.settled && it.facts != null }
        assertTrue(vm.state.value.facts!!.items.isEmpty())
        vm.submit()
        settle { !it.readingQuestion && it.facts?.plan?.source == "model" }
        assertEquals("m1", vm.state.value.facts!!.items.single().documentId)
        assertEquals(listOf(null, "true"), factsCalls().map { it.url.parameters["deep"] })

        // Confident rules: Search doesn't call the model.
        api.routes["GET /v1/search/facts"] = { respond(factsReply("answer", true, "p1"), HttpStatusCode.OK, FakeApi.JSON) }
        vm.onQuery("when does my insurance expire")
        settle { it.settled && it.facts?.items?.firstOrNull()?.documentId == "p1" }
        vm.submit()
        settle { !it.readingQuestion }
        assertEquals(1, factsCalls().count { it.url.parameters["deep"] == "true" })
    }

    @Test fun severalMatchingDocumentsAreAllListed() {
        val hits = listOf("a", "a", "b").mapIndexed { i, d ->
            app.docvault.data.intelligence.FactHitDto(d, "Doc $d", null, app.docvault.data.intelligence.FactDto("f$i", "date_event", "expiry", "Expires", "x", quote = "q", page = 1, charStart = 0, charEnd = 1, confidence = 0.9, needsReview = false, status = "suggested"))
        }
        assertEquals(listOf("a", "b"), bestPerDocument(hits).map { it.documentId })
    }
}
