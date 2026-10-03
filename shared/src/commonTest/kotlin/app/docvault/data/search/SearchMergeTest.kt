package app.docvault.data.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchMergeTest {
    private fun passage(text: String) = Passage(1, emptyList(), Snippet(text, emptyList()), null)
    private fun local(id: String, p: Passage? = null) = SearchRow(id, HitSource.Local, p)
    private fun server(id: String, p: Passage? = passage("server $id")) = SearchRow(id, HitSource.Server, p)
    private fun related(id: String) = SearchRow(id, HitSource.Related, passage("related $id"), relatedLabel = "salary review")

    @Test fun serverResultsAppendWithoutMovingVisibleRows() {
        val shown = SearchList(keyword = listOf(local("a"), local("b")))
        val merged = SearchMerge.mergeServerKeyword(shown, listOf(server("c"), server("b"), server("a")))
        assertEquals(listOf("a", "b", "c"), merged.keyword.map { it.documentId })
    }

    @Test fun serverPassageFillsOnlyRowsThatHadNone() {
        val mine = passage("local snippet")
        val shown = SearchList(keyword = listOf(local("a", mine), local("b")))
        val merged = SearchMerge.mergeServerKeyword(shown, listOf(server("a"), server("b")))
        assertEquals(mine, merged.keyword[0].passage)
        assertEquals("server b", merged.keyword[1].passage!!.snippet.text)
        assertEquals(HitSource.Local, merged.keyword[1].source)
    }

    @Test fun relatedRowsAppendBelowTheDividerAndNeverDuplicate() {
        val shown = SearchList(keyword = listOf(local("a"), server("b")))
        val merged = SearchMerge.mergeRelated(shown, listOf(related("b"), related("c"), related("c"), related("d")))
        assertEquals(listOf("a", "b"), merged.keyword.map { it.documentId })
        assertEquals(listOf("c", "d"), merged.related.map { it.documentId })
    }

    @Test fun aKeywordHitForADocumentAlreadyRelatedKeepsItsPlace() {
        val shown = SearchList(keyword = listOf(local("a")), related = listOf(related("x")))
        val merged = SearchMerge.mergeServerKeyword(shown, listOf(server("x"), server("y")))
        assertEquals(listOf("a", "y"), merged.keyword.map { it.documentId })
        assertEquals(listOf("x"), merged.related.map { it.documentId })
    }

    @Test fun mergingIsStableWhenRepeated() {
        val once = SearchMerge.mergeServerKeyword(SearchList(listOf(local("a"))), listOf(server("b")))
        assertEquals(once, SearchMerge.mergeServerKeyword(once, listOf(server("b"))))
    }
}
