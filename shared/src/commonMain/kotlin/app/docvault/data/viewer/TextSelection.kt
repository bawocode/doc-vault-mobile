package app.docvault.data.viewer

import kotlin.math.hypot

/** A user's text selection on one page: `[start, end)` into the page text, whole words. */
data class PageSelection(val page: Int, val start: Int, val end: Int)

/**
 * Selecting text on a page image for highlights (2026-10-07). Works on the layout's words, so a
 * selection is always whole words and its offsets match the ones search and citations use.
 */
object TextSelection {
    /** Index into `page.words` of the word at (x, y) (normalised), or the nearest within [slop]. */
    fun wordAt(page: LayoutPage, x: Float, y: Float, slop: Float = 0.03f): Int? {
        var best: Int? = null
        var bestD = Float.MAX_VALUE
        page.words.forEachIndexed { i, w ->
            if (w.size < 6) return@forEachIndexed
            val l = w[2].toFloat(); val t = w[3].toFloat(); val r = w[4].toFloat(); val b = w[5].toFloat()
            val dx = if (x < l) l - x else if (x > r) x - r else 0f
            val dy = if (y < t) t - y else if (y > b) y - b else 0f
            if (dx == 0f && dy == 0f) return i
            val d = hypot(dx, dy)
            if (d < bestD) { bestD = d; best = i }
        }
        return best?.takeIf { bestD <= slop }
    }

    /** The selection spanning two words (in either order). */
    fun between(page: LayoutPage, anchor: Int, focus: Int): PageSelection {
        val a = page.words[minOf(anchor, focus)]
        val b = page.words[maxOf(anchor, focus)]
        return PageSelection(page.n, a[0].toInt(), b[1].toInt())
    }

    /** The selected text, whitespace collapsed (a highlight's text and a note's title). */
    fun text(page: LayoutPage, sel: PageSelection): String {
        val s = sel.start.coerceIn(0, page.text.length)
        val e = sel.end.coerceIn(s, page.text.length)
        return page.text.substring(s, e).replace(Regex("\\s+"), " ").trim()
    }

    /**
     * The first of [ranges] (page, start, end) whose drawn rects, grown by [slop] for a fingertip
     * (text is only a few pixels tall at 100 %), contain (x, y), as its index.
     */
    fun hit(page: LayoutPage, ranges: List<Triple<Int, Int, Int>>, x: Float, y: Float, slop: Float = 0.012f): Int? =
        ranges.indexOfFirst { (p, s, e) ->
            p == page.n && HighlightResolver.resolve(page, s, e).any { r ->
                x in (r.left - slop)..(r.right + slop) && y in (r.top - slop)..(r.bottom + slop)
            }
        }.takeIf { it >= 0 }
}
