package app.docvault.data.device

import app.docvault.platform.Ymd

/** A date mentioned in a document, with a few words around it for the reminder's title. */
data class DateMention(val date: Ymd, val context: String)

/**
 * Finds dates in a document's title, summary and key points ("due by 2 November 2026", "expires
 * 03/2028" is ignored, "2026-11-02"), on the device, with no AI. Numeric dates are read day-first
 * (UK style, matching the app's £ examples). Returns each date once, in order of appearance.
 */
object DateFinder {
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val dayMonthYear = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?$MONTH\.?,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val monthDayYear = Regex("""\b$MONTH\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val iso = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
    private val numeric = Regex("""\b(\d{1,2})[/.](\d{1,2})[/.](\d{4})\b""")

    fun find(vararg texts: String?): List<DateMention> {
        val found = mutableListOf<Pair<Int, DateMention>>()
        var offset = 0
        for (text in texts.filterNotNull()) {
            fun add(at: Int, end: Int, y: Int, m: Int, d: Int) {
                if (m !in 1..12 || d !in 1..daysIn(y, m) || y !in 1990..2100) return
                found += (offset + at) to DateMention(Ymd(y, m, d), context(text, at, end))
            }
            dayMonthYear.findAll(text).forEach { add(it.range.first, it.range.last + 1, it.groupValues[3].toInt(), monthOf(it.groupValues[2]), it.groupValues[1].toInt()) }
            monthDayYear.findAll(text).forEach { add(it.range.first, it.range.last + 1, it.groupValues[3].toInt(), monthOf(it.groupValues[1]), it.groupValues[2].toInt()) }
            iso.findAll(text).forEach { add(it.range.first, it.range.last + 1, it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
            numeric.findAll(text).forEach { add(it.range.first, it.range.last + 1, it.groupValues[3].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt()) }
            offset += text.length + 1
        }
        return found.sortedBy { it.first }.map { it.second }.distinctBy { it.date }
    }

    private fun monthOf(name: String) = months.indexOf(name.take(3).lowercase()) + 1

    private fun daysIn(y: Int, m: Int) = when (m) {
        2 -> if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    /** The clause around the date, trimmed to about eight words ("A £61.10 gas bill is due by"). */
    private fun context(text: String, start: Int, end: Int): String {
        val before = text.substring(0, start).split(Regex("(?<=[.;!?])\\s|\n")).last().trim().split(Regex("\\s+")).takeLast(8).joinToString(" ")
        val date = text.substring(start, end)
        return (if (before.isEmpty()) date else "$before $date").trim()
    }
}
