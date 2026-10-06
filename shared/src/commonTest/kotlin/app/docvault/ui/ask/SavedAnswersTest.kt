package app.docvault.ui.ask

import app.docvault.data.ask.ConversationDetailDto
import app.docvault.data.ask.MessageDto
import app.docvault.data.ask.ScopeDto
import app.docvault.testing.FakeOfflineStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SavedAnswersTest {
    private val store = FakeOfflineStore()
    private val saved = SavedAnswers(store)

    private fun conv(i: Int, answered: Boolean = true) = ConversationDetailDto(
        id = "k$i", scope = ScopeDto.All, title = "Q$i", createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-${(i % 28 + 1).toString().padStart(2, '0')}T00:00:${(i / 28).toString().padStart(2, '0')}.000Z",
        messages = listOfNotNull(
            MessageDto("u$i", "user", "complete", "Q$i", createdAt = "2026-10-01T00:00:00.000Z"),
            if (answered) MessageDto("a$i", "assistant", "complete", "A$i", createdAt = "2026-10-01T00:00:01.000Z") else null,
        ),
    )

    @Test fun keepsTheTwentyMostRecent_newestFirst() = runTest {
        for (i in 1..25) saved.save(conv(i))
        val list = saved.list()
        assertEquals(20, list.size)
        assertEquals("k25", list.first().conversation.id)
        assertNull(saved.get("k1"), "oldest trimmed")
        assertEquals("Q25", saved.get("k25")!!.title)
    }

    @Test fun aConversationWithoutAnswersIsNotSaved() = runTest {
        saved.save(conv(1, answered = false))
        assertEquals(0, saved.list().size)
    }
}
