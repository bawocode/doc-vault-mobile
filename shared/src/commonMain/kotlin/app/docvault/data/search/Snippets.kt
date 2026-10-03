package app.docvault.data.search

/** Snippet text with `[start, end)` highlight offsets (same shape as the server's `SearchMatch`). */
data class Snippet(val text: String, val highlights: List<IntRange>)

/**
 * Snippet helpers shared by local (FTS5 `snippet()`) and server (`ts_headline`) results; both mark
 * matches with U+0002 … U+0003. Mirrors doc-vault-backend apps/api/src/search/snippet.ts.
 */
object Snippets {
    const val START = '\u0002'
    const val STOP = '\u0003'

    fun parse(marked: String): Snippet {
        val text = StringBuilder()
        val spans = mutableListOf<IntRange>()
        var open = -1
        var lastWasSpace = true
        for (ch in marked.trim()) {
            when {
                ch == START -> open = text.length
                ch == STOP -> {
                    if (open in 0 until text.length) spans += open until text.length
                    open = -1
                }
                ch.isWhitespace() -> if (!lastWasSpace) { text.append(' '); lastWasSpace = true }
                else -> { text.append(ch); lastWasSpace = false }
            }
        }
        return Snippet(text.toString().trimEnd(), mergeAdjacent(spans, text))
    }

    private fun mergeAdjacent(spans: List<IntRange>, text: CharSequence): List<IntRange> {
        val out = mutableListOf<IntRange>()
        for (s in spans) {
            val prev = out.lastOrNull()
            if (prev != null && text.substring(prev.last + 1, s.first).isBlank()) out[out.size - 1] = prev.first..s.last
            else out += s
        }
        return out
    }

    fun words(s: Snippet): List<String> =
        s.highlights.flatMap { r -> s.text.substring(r).split(' ') }.filter { it.isNotBlank() }

    /**
     * Page-text range of the matched words: the first one found, extended over matches that follow
     * within [window] chars. Falls back to the start of the page when none is found (prefix match).
     */
    fun locate(pageText: String, words: List<String>, window: Int = 240): IntRange? {
        val lower = pageText.lowercase()
        val terms = words.map { it.lowercase() }.distinct().filter { it.isNotEmpty() }
        var first = -1
        var firstLen = 0
        for (t in terms) {
            val i = lower.indexOf(t)
            if (i >= 0 && (first < 0 || i < first)) { first = i; firstLen = t.length }
        }
        if (first < 0) return null
        var end = first + firstLen
        for (t in terms) {
            var i = lower.indexOf(t, first)
            while (i in 0 until first + window) {
                end = maxOf(end, i + t.length)
                i = lower.indexOf(t, i + 1)
            }
        }
        return first until end
    }
}
