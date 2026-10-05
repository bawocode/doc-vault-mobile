package app.docvault.ui.ask

import app.docvault.data.ask.AnswerPart
import app.docvault.data.ask.AnswerStatus
import app.docvault.data.ask.AskApi
import app.docvault.data.remote.createHttpClient
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writer
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val api = FakeApi()
    private val askApi = AskApi(createHttpClient("http://api.test/", api.engine))
    private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")
    private val asked = mutableListOf<Pair<String, String>>() // question, clientMessageId

    private fun event(json: String) = "event: x\ndata: $json\n\n"
    private val start = event("""{"type":"message.start","messageId":"0192a3b4-0000-7000-8000-0000000000e2","passageCount":3,"documentCount":1}""")
    private val text = event("""{"type":"text","delta":"The rent is £1,250 per month."}""")
    private val cite = event("""{"type":"cite","index":1,"chunkId":"c1","documentId":"d1","documentTitle":"Lease","page":2,"quote":"Rent …","headingPath":["Rent"],"charRange":[0,40]}""")
    private val end = event("""{"type":"message.end","status":"complete","basedOn":{"passages":3,"documents":1}}""")

    private fun emptyConversation() {
        api.routes["GET /v1/conversations/conv1"] = {
            respond(
                """{"id":"conv1","scope":{"type":"all","ids":[]},"title":null,"createdAt":"2026-10-06T09:00:00.000Z","updatedAt":"2026-10-06T09:00:00.000Z","messages":[]}""",
                HttpStatusCode.OK, FakeApi.JSON,
            )
        }
    }

    /** Each POST answers with the next script; `null` in a script = the connection drops there. */
    private fun answers(vararg scripts: List<String?>) {
        var n = 0
        api.routes["POST /v1/conversations/conv1/messages"] = { req ->
            val body = Json.parseToJsonElement(api.bodyOf(req)).jsonObject
            asked += body["question"]!!.jsonPrimitive.content to body["clientMessageId"]!!.jsonPrimitive.content
            val script = scripts[n++.coerceAtMost(scripts.size - 1)]
            @Suppress("OPT_IN_USAGE")
            val channel: ByteReadChannel = GlobalScope.writer {
                for (chunk in script) {
                    if (chunk == null) {
                        delay(100) // a real socket delivers what arrived before the reset
                        throw kotlinx.io.IOException("connection reset")
                    }
                    channel.writeFully(chunk.encodeToByteArray())
                    channel.flush()
                }
            }.channel
            respond(channel, HttpStatusCode.OK, sse)
        }
    }

    private suspend fun TestScope.settle(done: (ConversationState) -> Boolean, vm: ConversationViewModel) {
        repeat(300) {
            advanceUntilIdle()
            if (done(vm.state.value)) return
            withContext(Dispatchers.Default) { delay(10) }
        }
        error("never settled: ${vm.state.value}")
    }

    @Test fun asksTheFirstQuestionAndStreamsTheAnswerWithChips() = test {
        emptyConversation()
        answers(listOf(start, text, cite, end))
        val vm = ConversationViewModel("conv1", "How much is the rent?", askApi)
        settle({ it.turns.singleOrNull()?.answer?.status == AnswerStatus.Complete }, vm)
        val answer = vm.state.value.turns.single().answer
        assertEquals(listOf(AnswerPart.Text("The rent is £1,250 per month."), AnswerPart.Chip(1)), answer.parts)
        assertEquals("Lease", answer.citations[1]!!.documentTitle)
        assertEquals(listOf("How much is the rent?"), asked.map { it.first })
    }

    @Test fun aDroppedConnectionKeepsThePartialAnswer_andTryAgainAsksAfreshWithANewId() = test {
        emptyConversation()
        answers(listOf(start, text, null), listOf(start, text, cite, end))
        val vm = ConversationViewModel("conv1", "How much is the rent?", askApi)
        settle({ it.connectionLost }, vm)
        assertEquals(AnswerStatus.Partial, vm.state.value.turns.single().answer.status)
        assertTrue(vm.state.value.turns.single().answer.hasText)
        assertFalse(vm.state.value.offline, "the connection dropped mid-answer: not reported as offline")
        vm.retry()
        settle({ it.turns.singleOrNull()?.answer?.status == AnswerStatus.Complete }, vm)
        assertEquals(2, asked.size)
        assertEquals(asked[0].first, asked[1].first, "same question")
        assertNotEquals(asked[0].second, asked[1].second, "new clientMessageId: the partial answer stays saved")
        assertFalse(vm.state.value.connectionLost)
    }

    @Test fun aProviderErrorRetriesWithTheSameIdSoTheServerRunsItAgain() = test {
        emptyConversation()
        val error = event("""{"type":"error","code":"AI_PROVIDER_UNAVAILABLE","message":"Answers aren't available right now.","retryable":true}""")
        answers(listOf(start, error), listOf(start, text, cite, end))
        val vm = ConversationViewModel("conv1", "How much is the rent?", askApi)
        settle({ it.turns.singleOrNull()?.answer?.status == AnswerStatus.Error }, vm)
        vm.retry()
        settle({ it.turns.singleOrNull()?.answer?.status == AnswerStatus.Complete }, vm)
        assertEquals(asked[0].second, asked[1].second)
    }

    @Test fun savedTurnsLoadInOrder_andNoQuestionIsAskedForAnExistingConversation() = test {
        api.routes["GET /v1/conversations/conv1"] = {
            respond(
                """{"id":"conv1","scope":{"type":"document","ids":["d1"]},"title":"Rent","createdAt":"2026-10-06T09:00:00.000Z","updatedAt":"2026-10-06T09:01:00.000Z","messages":[
                  {"id":"u1","role":"user","status":"complete","content":"How much is the rent?","segments":[],"citations":[],"retrieved":[],"basedOn":null,"checkedDocuments":[],"clientMessageId":"k1","createdAt":"2026-10-06T09:00:00.000Z"},
                  {"id":"a1","role":"assistant","status":"complete","content":"£1,250.","segments":[{"type":"text","text":"£1,250."},{"type":"cite","index":1}],"citations":[{"index":1,"chunkId":"c1","documentId":"d1","documentTitle":"Lease","page":2,"quote":"q","headingPath":[],"charRange":[0,4],"deleted":false}],"retrieved":[{"n":1,"chunkId":"c1","documentId":"d1","cited":true}],"basedOn":{"passages":1,"documents":1},"checkedDocuments":[],"clientMessageId":null,"createdAt":"2026-10-06T09:00:05.000Z"}
                ]}""",
                HttpStatusCode.OK, FakeApi.JSON,
            )
        }
        val vm = ConversationViewModel("conv1", "How much is the rent?", askApi)
        settle({ !it.loading }, vm)
        assertEquals(listOf("How much is the rent?"), vm.state.value.turns.map { it.question })
        assertEquals(AnswerStatus.Complete, vm.state.value.turns.single().answer.status)
        assertEquals(0, api.count("POST /v1/conversations/conv1/messages"))
    }
}
