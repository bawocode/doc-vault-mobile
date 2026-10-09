package app.docvault.ui.viewer

import app.docvault.data.intelligence.EntityRefDto
import app.docvault.data.intelligence.FactDto
import app.docvault.platform.Ymd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ActionsTest {
    private val today = Ymd(2026, 10, 9)
    private fun fact(kind: String, type: String, date: String? = null, value: String = "x") =
        FactDto("f-$type", kind, type, type, value, date, null, null, null, "quote; with, commas", 2, 0, 5, 0.9, false, "suggested")

    @Test fun eachItemLeadsToItsActions() {
        val landlord = EntityRefDto("e1", "Brightway Lettings Ltd", "organisation", "landlord")
        assertEquals(
            listOf("Remind me", "Add to calendar", "Draft notice email"),
            actionsFor(fact("date_event", "end", "2027-02-28"), "lease", emptyList(), today).map { it.label },
        )
        assertEquals(
            listOf("Remind me", "Add to calendar", "Draft renewal email"),
            actionsFor(fact("date_event", "expiry", "2027-01-02"), "insurance_policy", emptyList(), today).map { it.label },
        )
        assertEquals(listOf("Add to calendar"), actionsFor(fact("date_event", "end", "2025-02-28"), "lease", emptyList(), today).map { it.label }, "past: no reminder or draft")
        assertEquals(listOf("Remind me", "Add to calendar"), actionsFor(fact("date_event", "payment_due", "2026-11-02"), "bill", emptyList(), today).map { it.label })
        assertEquals(
            listOf("Find contact", "All documents"),
            actionsFor(fact("party", "landlord", value = "brightway lettings ltd"), "lease", listOf(landlord), today).map { it.label },
        )
        assertEquals(emptyList(), actionsFor(fact("amount", "rent"), "lease", emptyList(), today))
    }

    @Test fun calendarFileIsAnAllDayEvent() {
        val ics = icsFor("f1", "Lease: Ends", Ymd(2027, 2, 28), "“quote; with, commas” (page 2)", "20261009T101500Z")
        assertTrue("DTSTART;VALUE=DATE:20270228\r\n" in ics)
        assertTrue("DTEND;VALUE=DATE:20270301\r\n" in ics, "ends the next day (exclusive)")
        assertTrue("DESCRIPTION:“quote\\; with\\, commas” (page 2)\r\n" in ics, "escaped")
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n") && ics.endsWith("END:VCALENDAR\r\n"))
        assertEquals(Ymd(2028, 1, 1), nextDay(Ymd(2027, 12, 31)))
        assertEquals(Ymd(2028, 2, 29), nextDay(Ymd(2028, 2, 28)))
    }

    @Test fun mailtoKeepsSubjectAndBodyIntact() {
        assertEquals(
            "mailto:lettings@brightway.example?subject=Notice%3A%20Flat%204&body=Dear%20X%2C%0A%0A%C2%A31%2C320",
            mailtoUri("lettings@brightway.example", "Notice: Flat 4", "Dear X,\n\n£1,320"),
        )
        assertTrue(mailtoUri(null, "s", "b").startsWith("mailto:?subject="))
    }
}
