package app.docvault.data.viewer

/**
 * Char range in the page text → highlight rects (ADR-0003). Takes the words that overlap the range and
 * merges them into one rect per text line; a line break in the text between two words starts a new
 * rect. Working from the text (not from box positions) keeps it correct on rotated pages, where a
 * "line" runs vertically, and in multi-column layouts. Shared by citations, search hits and find.
 */
object HighlightResolver {
    fun resolve(page: LayoutPage, start: Int, end: Int): List<NormRect> {
        if (end <= start) return emptyList()
        val rects = mutableListOf<NormRect>()
        var current: NormRect? = null
        var prevEnd = -1
        for (w in page.words) {
            val ws = w[0].toInt()
            val we = w[1].toInt()
            if (we <= start || ws >= end) continue
            val box = NormRect(w[2].toFloat(), w[3].toFloat(), w[4].toFloat(), w[5].toFloat())
            val c = current
            current = if (c != null && prevEnd >= 0 && breaksLine(page.text, prevEnd, ws)) {
                rects += c
                box
            } else {
                c?.union(box) ?: box
            }
            prevEnd = we
        }
        current?.let { rects += it }
        return rects
    }

    private fun breaksLine(text: String, from: Int, to: Int): Boolean {
        val a = from.coerceIn(0, text.length)
        val b = to.coerceIn(a, text.length)
        for (i in a until b) if (text[i] == '\n' || text[i] == '\r') return true
        return false
    }
}
