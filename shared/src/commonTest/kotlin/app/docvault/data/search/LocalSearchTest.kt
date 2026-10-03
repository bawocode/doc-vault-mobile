package app.docvault.data.search

import app.docvault.data.documents.DocType
import app.docvault.data.documents.DocumentTagDto
import app.docvault.data.documents.SearchFilters
import app.docvault.testing.doc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalSearchTest {
    @Test fun everyWordMustMatchAndTheLastIsAPrefix() {
        assertEquals("\"notice\" \"per\"*", LocalSearch.ftsQuery("notice per"))
        assertEquals("\"café\"*", LocalSearch.ftsQuery("  café!! "))
    }

    @Test fun ftsSyntaxInInputIsTreatedAsText() {
        assertEquals("\"OR\" \"NEAR\" \"x\"*", LocalSearch.ftsQuery("OR NEAR(x"))
        assertEquals("\"a\" \"b\"*", LocalSearch.ftsQuery("a\"b"))
        assertNull(LocalSearch.ftsQuery("  ** \" ()"))
    }

    @Test fun snippetsParseLikeTheServer() {
        val s = Snippets.parse("…the \u0002notice\u0003  \u0002period\u0003 begins…")
        assertEquals("…the notice period begins…", s.text)
        assertEquals(listOf(5 until 18), s.highlights)
        assertEquals(listOf("notice", "period"), Snippets.words(s))
    }

    @Test fun locateFindsMatchedWordsInPageText() {
        val page = "Termination\r\nThe notice period is 30 days. Notice must be written."
        val r = Snippets.locate(page, listOf("notice", "period"))!!
        assertEquals("notice period is 30 days. Notice", page.substring(r))
        assertNull(Snippets.locate(page, listOf("absent")))
    }

    @Test fun filtersMatchTheServerRules() {
        val d = doc("a", ocr = true, createdAt = "2026-09-01T10:00:00.000Z").copy(
            categoryIds = listOf("c1"),
            tags = listOf(DocumentTagDto("t1", "lease", "user", true)),
        )
        assertTrue(SearchFilters().accepts(d))
        assertTrue(SearchFilters(categoryIds = setOf("c1", "c2")).accepts(d))
        assertFalse(SearchFilters(categoryIds = setOf("c2")).accepts(d))
        assertTrue(SearchFilters(tagIds = setOf("t1")).accepts(d))
        assertTrue(SearchFilters(types = setOf(DocType.Scanned)).accepts(d))
        assertTrue(SearchFilters(types = setOf(DocType.Pdf)).accepts(d))
        assertFalse(SearchFilters(types = setOf(DocType.Docx)).accepts(d))
        assertTrue(SearchFilters(addedFrom = "2026-08-01T00:00:00.000Z").accepts(d))
        assertFalse(SearchFilters(addedTo = "2026-09-01T00:00:00.000Z").accepts(d))
        assertEquals(3, SearchFilters(categoryIds = setOf("c1"), types = setOf(DocType.Pdf), addedFrom = "x").count)
    }
}
