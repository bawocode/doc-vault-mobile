package app.docvault.data.viewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FindInDocumentTest {
    private fun layout(vararg texts: String) = Layout(1, texts.mapIndexed { i, t -> LayoutPage(i + 1, 595.0, 842.0, text = t) })

    @Test fun findsCaseAndDiacriticInsensitivelyAndMapsToOriginalOffsets() {
        val page = "Le Café de la Gare\r\nCAFE noir"
        val matches = FindInDocument.find(layout(page), "cafe")
        assertEquals(listOf("Café", "CAFE"), matches.map { page.substring(it.start, it.end) })
    }

    @Test fun joinsWordsHyphenatedAcrossALineBreak() {
        val page = "Either party may seek termi-\r\nnation of this lease."
        val m = FindInDocument.find(layout(page), "termination").single()
        assertEquals("termi-\r\nnation", page.substring(m.start, m.end))
    }

    @Test fun treatsAnyWhitespaceRunAsOneSpace() {
        val page = "the notice\r\n   period applies"
        val m = FindInDocument.find(layout(page), "notice  period").single()
        assertEquals("notice\r\n   period", page.substring(m.start, m.end))
    }

    @Test fun ordersMatchesByPageThenPosition() {
        val matches = FindInDocument.find(layout("excess here, excess there", "no match", "the Excess"), "excess")
        assertEquals(listOf(1 to 0, 1 to 13, 3 to 4), matches.map { it.page to it.start })
    }

    @Test fun blankQueryFindsNothing() {
        assertTrue(FindInDocument.find(layout("anything"), "   ").isEmpty())
    }

    @Test fun normalisationExpandsLigatureLetters() {
        val n = FindInDocument.normalise("Straße")
        assertEquals("strasse", n.text)
        assertEquals(4, n.origin[5]) // second "s" of "ss" still points at "ß"
    }
}
