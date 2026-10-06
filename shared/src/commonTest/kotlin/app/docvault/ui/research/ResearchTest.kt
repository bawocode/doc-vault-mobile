package app.docvault.ui.research

import app.docvault.data.ask.AnswerPart
import app.docvault.data.ask.AnswerStatus
import app.docvault.data.ask.CitationDto
import app.docvault.data.ask.ScopeDto
import app.docvault.data.ask.SegmentDto
import app.docvault.data.research.ResearchApi
import app.docvault.data.research.ResearchDto
import app.docvault.data.research.ResearchPartDto
import app.docvault.data.research.toAnswer
import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResearchTest {
    private fun run(status: String, sections: Int = 0, subs: Int = 3, eta: Int? = null) =
        ResearchDto("r1", "Q", ScopeDto.All, status, "write", List(subs) { "S$it" }, sections, 4, emptyList(), eta, createdAt = "2026-10-06T10:00:00Z")

    @Test fun progressCopyNamesTheStepInPlainLanguage() {
        assertEquals("Writing section 2 of 3", ResearchCopy.step(run("writing", sections = 1)))
        assertEquals("Finding passages in your documents", ResearchCopy.step(run("retrieving")))
        val steps = ResearchCopy.steps(run("writing", sections = 1))
        assertEquals(listOf(ResearchCopy.DONE, ResearchCopy.DONE, ResearchCopy.RUNNING, ResearchCopy.WAITING), steps.map { it.second })
        assertEquals("Write 3 sections", steps[2].first)
        assertEquals("about 2 min left", ResearchCopy.eta(95))
        assertEquals("less than a minute left", ResearchCopy.eta(40))
        assertEquals(null, ResearchCopy.eta(0))
        assertEquals("Retry writing", ResearchCopy.retryLabel("write"))
    }

    @Test fun aReportPartRendersWithTheAnswerViews() {
        val part = ResearchPartDto(
            "How much is the rent?", "complete",
            listOf(SegmentDto("text", "Rent is £1,250."), SegmentDto("cite", index = 3), SegmentDto("gap", "NOT_FOUND: the due date")),
            listOf(CitationDto(3, "c", "d", "Lease", 2, "The rent is…", charRange = listOf(10, 40))),
        )
        val a = part.toAnswer()
        assertEquals(AnswerStatus.Complete, a.status)
        assertEquals(listOf(AnswerPart.Text("Rent is £1,250."), AnswerPart.Chip(3), AnswerPart.Gap("the due date")), a.parts)
        assertEquals(10 until 40, a.citations[3]!!.range)
        assertEquals(AnswerStatus.NotFound, ResearchPartDto("h", "not_found").toAnswer().status)
    }

    @Test fun goDeeperOpensTheReportAlreadyRunning() = runTest {
        val h = AuthHarness()
        h.api.routes["POST /v1/research"] = {
            respond(FakeApi.error("RESEARCH_IN_PROGRESS", ""","details":{"researchId":"r-running"}"""), HttpStatusCode.Conflict, FakeApi.JSON)
        }
        val r = StartResearch(ResearchApi(h.client)).goDeeper("m1")
        assertEquals("r-running", r.getOrThrow())
        assertTrue(h.api.bodyOf(h.api.requests.last()).contains("\"messageId\":\"m1\""))
    }
}
