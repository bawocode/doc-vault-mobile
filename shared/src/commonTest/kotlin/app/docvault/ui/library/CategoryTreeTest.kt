package app.docvault.ui.library

import app.docvault.data.documents.CategoryDto
import app.docvault.testing.doc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CategoryTreeTest {
    private fun cat(id: String, order: Int, parent: String? = null) = CategoryDto(id, id.uppercase(), "work", "folder", parent, order, 0)

    @Test fun parentsInOrderEachFollowedByItsChildren() {
        val tree = orderedTree(listOf(cat("finance", 1), cat("atlas", 0, "work"), cat("work", 0), cat("tax", 1, "finance"), cat("bank", 0, "finance")))
        assertEquals(listOf("work" to 0, "atlas" to 1, "finance" to 0, "bank" to 1, "tax" to 1), tree.map { it.first.id to it.second })
    }

    @Test fun anOrphanedChildIsShownAtTheTop() {
        assertEquals(listOf("lost" to 0), orderedTree(listOf(cat("lost", 0, "gone"))).map { it.first.id to it.second })
    }

    @Test fun readyCardsCarryKeyPointsTagsAndTheReviewPrompt() {
        val d = doc("r").copy(
            summary = "Twelve-month tenancy.",
            keyPoints = listOf(app.docvault.data.documents.KeyPointDto("Rent on the 1st", 2), app.docvault.data.documents.KeyPointDto("Deposit protected", 3),
                app.docvault.data.documents.KeyPointDto("Two months' notice", 5), app.docvault.data.documents.KeyPointDto("Fourth point", 6)),
            tags = listOf(app.docvault.data.documents.DocumentTagDto("t1", "lease", "ai", false)),
            suggestion = app.docvault.data.documents.SuggestionDto("pending", "c2", "Finance"),
        )
        val card = buildCards(listOf(d), emptyList(), emptyMap(), emptyMap(), emptyList()).single() as CardModel.Ready
        assertEquals(3, card.keyPoints.size)
        assertEquals(listOf("lease"), card.tags)
        assertTrue(card.reviewPending)
        assertEquals("Finance", card.suggestedCategory)
        assertTrue(card.spokenSummary().contains("Summary: Twelve-month tenancy."))
        // The card is one TalkBack stop, so its sentence carries everything drawn on it (Stage 11 audit).
        assertTrue(card.spokenSummary().contains("Tags: lease"), card.spokenSummary())
        assertTrue(card.spokenSummary().endsWith("Suggested category: Finance."), card.spokenSummary())
    }

    @Test fun keyPointsThatRepeatTheSummaryAreHidden() {
        val d = doc("s").copy(summary = "Total paid 4200.", keyPoints = listOf(app.docvault.data.documents.KeyPointDto("Total paid 4200.")))
        val card = buildCards(listOf(d), emptyList(), emptyMap(), emptyMap(), emptyList()).single() as CardModel.Ready
        assertTrue(card.keyPoints.isEmpty())
    }
}
