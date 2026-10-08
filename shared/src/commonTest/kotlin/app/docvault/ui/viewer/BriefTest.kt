package app.docvault.ui.viewer

import app.docvault.data.intelligence.FactDto
import app.docvault.platform.Ymd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BriefTest {
    private fun fact(id: String, kind: String, date: String? = null, status: String = "suggested") =
        FactDto(id, kind, id, id.replaceFirstChar { it.uppercase() }, "value", date, null, null, null, "quote", 1, 0, 5, 0.9, false, status)

    @Test fun sectionsInReadingOrder_soonestUpcomingDateFirst_dismissedLeftOut() {
        val today = Ymd(2026, 10, 8)
        val g = BriefGroups.of(
            listOf(
                fact("rent", "amount"),
                fact("expiry", "date_event", "2027-03-18"),
                fact("start", "date_event", "2025-01-01"),
                fact("renewal", "date_event", "2026-12-01"),
                fact("autoRenew", "review_item"),
                fact("gone", "date_event", "2026-10-10", status = "dismissed"),
            ),
            today,
        )
        assertEquals(listOf("Important dates", "Money", "Items to review"), g.sections.map { it.first })
        assertEquals(listOf("start", "renewal", "expiry"), g.sections.first().second.map { it.id })
        assertEquals("renewal", g.next?.first?.id)
        assertNull(BriefGroups.of(listOf(fact("start", "date_event", "2025-01-01")), today).next)
    }

    @Test fun moneyReadsLikeMoney() {
        assertEquals("£1,200.00", money(1200.0, "GBP"))
        assertEquals("£950.50", money(950.5, "GBP"))
        assertEquals("₦1,250,000", money(1_250_000.0, "NGN"))
        assertEquals("CAD 12.00", money(12.0, "CAD"))
    }

    @Test fun countdowns() {
        val today = Ymd(2026, 10, 8)
        assertEquals("today", countdown(today, today))
        assertEquals("tomorrow", countdown(today, Ymd(2026, 10, 9)))
        assertEquals("in 23 days", countdown(today, Ymd(2026, 10, 31)))
        assertEquals("in 5 months", countdown(today, Ymd(2027, 3, 18)))
        assertEquals("passed 7 days ago", countdown(today, Ymd(2026, 10, 1)))
    }

    @Test fun leadTimesFollowTheDocumentType() {
        assertEquals(listOf(180, 30, 0), leadTimeOptions(listOf(180, 30)).map { it.first })
        assertEquals("6 months before", leadLabel(180))
        assertEquals("2 weeks before", leadLabel(14))
        assertEquals(listOf(0, 1, 3, 7), leadTimeOptions(null).map { it.first })
    }

    @Test fun apiDates() {
        assertEquals(Ymd(2031, 3, 18), Ymd.parse("2031-03-18"))
        assertNull(Ymd.parse("18/03/2031"))
        assertEquals("2031-03-08", Ymd(2031, 3, 8).iso())
    }

    @Test fun detailsListReviewItemsFirstAndLeaveDismissedOut() {
        val sections = detailSections(
            listOf(
                fact("ref", "identifier"),
                fact("addr", "place"),
                fact("end", "date_event", "2027-03-01"),
                fact("start", "date_event", "2026-03-01"),
                fact("renew", "review_item"),
                fact("must", "obligation"),
                fact("gone", "review_item", status = "dismissed"),
            ),
        )
        assertEquals(listOf("Items to review", "Your obligations", "Events and dates", "Places", "Reference numbers"), sections.map { it.title })
        assertEquals(listOf("renew"), sections.first().facts.map { it.id })
        assertEquals(listOf("start", "end"), sections.first { it.title == "Events and dates" }.facts.map { it.id }, "past dates stay, in order")
    }
}
