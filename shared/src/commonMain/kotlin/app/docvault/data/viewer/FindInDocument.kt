package app.docvault.data.viewer

/** One find-in-document match: a page and a char range in that page's text. */
data class FindMatch(val page: Int, val start: Int, val end: Int)

/**
 * Find in document (ADR-0003, Viewer-Search SCR-p24). Matching ignores case and diacritics, treats any
 * run of whitespace as one space, and joins words hyphenated across a line break ("termi-\nnation"
 * matches "termination"). Matches map back to exact offsets in the original page text so the
 * highlight resolver can draw them.
 */
object FindInDocument {
    fun find(layout: Layout, query: String, limit: Int = 500): List<FindMatch> {
        val needle = normalise(query).text.trim()
        if (needle.isEmpty()) return emptyList()
        val out = mutableListOf<FindMatch>()
        for (page in layout.pages) {
            val hay = normalise(page.text)
            var from = 0
            while (out.size < limit) {
                val i = hay.text.indexOf(needle, from)
                if (i < 0) break
                out += FindMatch(page.n, hay.origin[i], hay.origin[i + needle.length - 1] + 1)
                from = i + needle.length
            }
        }
        return out
    }

    /** Normalised text plus, for each normalised char, the index of the original char it came from. */
    class Normalised(val text: String, val origin: IntArray)

    fun normalise(s: String): Normalised {
        val out = StringBuilder(s.length)
        val origin = IntArray(s.length + 1)
        var n = 0
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            // Hyphen at a line break joins the word: skip "-" and the following line break/space run.
            if ((ch == '-' || ch == '­') && i + 1 < s.length && (s[i + 1] == '\r' || s[i + 1] == '\n')) {
                i++
                while (i < s.length && s[i].isWhitespace()) i++
                continue
            }
            if (ch.isWhitespace()) {
                if (n > 0 && out[n - 1] != ' ') {
                    out.append(' ')
                    origin[n++] = i
                }
                i++
                continue
            }
            for (c in fold(ch)) {
                out.append(c)
                origin[n++] = i
            }
            i++
        }
        return Normalised(out.toString(), origin.copyOf(n))
    }

    /** Lower-case without diacritics; covers Latin-1 and Latin Extended-A, the scripts we stem for. */
    private fun fold(c: Char): String {
        val lower = c.lowercaseChar()
        return FOLD[lower] ?: lower.toString()
    }

    private val FOLD: Map<Char, String> = buildMap {
        fun map(chars: String, to: String) = chars.forEach { put(it, to) }
        map("àáâãäåāăą", "a"); map("çćĉċč", "c"); map("ďđ", "d"); map("èéêëēĕėęě", "e")
        map("ĝğġģ", "g"); map("ĥħ", "h"); map("ìíîïĩīĭįı", "i"); map("ĵ", "j"); map("ķ", "k")
        map("ĺļľŀł", "l"); map("ñńņňŉ", "n"); map("òóôõöøōŏő", "o"); map("ŕŗř", "r")
        map("śŝşšș", "s"); map("ţťŧț", "t"); map("ùúûüũūŭůűų", "u"); map("ŵ", "w"); map("ýÿŷ", "y")
        map("źżž", "z"); put('ß', "ss"); put('æ', "ae"); put('œ', "oe")
        put('’', "'"); put('‘', "'"); put('“', "\""); put('”', "\"")
    }
}
