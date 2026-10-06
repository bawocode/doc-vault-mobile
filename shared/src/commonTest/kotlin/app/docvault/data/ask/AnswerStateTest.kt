package app.docvault.data.ask

import app.docvault.ui.ask.chipLabels
import app.docvault.ui.ask.viewerTarget
import app.docvault.ui.viewer.ViewerTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AnswerStateTest {
    private fun cite(i: Int, doc: String, title: String, page: Int) =
        AskEvent.Cite(i, "c$i", doc, title, page, "quote $i", listOf("Heading $i"), listOf(10, 20))

    @Test fun theAllDocumentsScopeIsSentWithAnEmptyIdList() {
        // The server rejects a scope without `ids` (400): found on the emulator, every new "All documents" conversation failed.
        val body = app.docvault.data.remote.ApiJson.encodeToString(CreateConversationRequest.serializer(), CreateConversationRequest(ScopeDto.All))
        assertEquals("""{"scope":{"type":"all","ids":[]}}""", body)
    }

    @Test fun reducesTheStreamInOrder() {
        val events = listOf(
            AskEvent.Start("m1", passageCount = 4, documentCount = 2),
            AskEvent.Text("Your excess is "),
            AskEvent.Text("£250."),
            cite(1, "d1", "Home Insurance Policy", 3),
            AskEvent.Text(" It renews in September."),
            cite(2, "d1", "Home Insurance Policy", 7),
            AskEvent.Gap("The documents don't say whether it renews automatically."),
            AskEvent.End("complete", BasedOnDto(4, 2)),
        )
        val s = events.fold(AnswerState()) { acc, e -> acc.reduce(e) }
        assertEquals(AnswerStatus.Complete, s.status)
        assertEquals(
            listOf(
                AnswerPart.Text("Your excess is £250."), AnswerPart.Chip(1),
                AnswerPart.Text(" It renews in September."), AnswerPart.Chip(2),
                AnswerPart.Gap("The documents don't say whether it renews automatically."),
            ),
            s.parts,
        )
        assertEquals(10 until 20, s.citations[1]!!.range)
        assertEquals(mapOf(1 to "1 · Home Insurance Policy · p.3", 2 to "2 · p.7"), chipLabels(s.parts, s.citations))
        assertEquals(ViewerTarget("d1", 3, 10 until 20, ViewerTarget.Origin.Ask, "Heading 1"), s.citations[1]!!.viewerTarget())
    }

    @Test fun notFoundClearsTextAndKeepsCheckedDocuments() {
        val s = listOf(
            AskEvent.Start("m1", 2, 1),
            AskEvent.End("not_found", BasedOnDto(2, 1), listOf(CheckedDocumentDto("d1", "Lease"))),
        ).fold(AnswerState()) { acc, e -> acc.reduce(e) }
        assertEquals(AnswerStatus.NotFound, s.status)
        assertEquals(listOf("Lease"), s.checked.map { it.title })
    }

    @Test fun anErrorEventKeepsWhatArrived() {
        val s = listOf(AskEvent.Start("m1", 2, 1), AskEvent.Text("Rent is"), AskEvent.Error("AI_PROVIDER_UNAVAILABLE", "x", retryable = true))
            .fold(AnswerState()) { acc, e -> acc.reduce(e) }
        assertEquals(AnswerStatus.Error, s.status)
        assertEquals("Rent is", s.plainText)
    }

    @Test fun savedMessagesRenderLikeStreamedOnes_andDeletedSourcesAreDisabledChips() {
        val m = MessageDto(
            id = "m1", role = "assistant", status = "complete", content = "x",
            segments = listOf(SegmentDto("text", text = "Gym costs £35."), SegmentDto("cite", index = 1)),
            citations = listOf(CitationDto(1, "c1", "d9", deleted = true)),
            retrieved = listOf(RetrievedDto(1, "c1", "d9", cited = true)),
            basedOn = BasedOnDto(1, 1), createdAt = "2026-10-06T09:00:00.000Z",
        )
        val s = AnswerState.from(m)
        assertEquals(listOf(AnswerPart.Text("Gym costs £35."), AnswerPart.Chip(1)), s.parts)
        assertEquals(mapOf(1 to "1 · source deleted"), chipLabels(s.parts, s.citations))
        assertNull(s.citations[1]!!.viewerTarget())
    }
}
