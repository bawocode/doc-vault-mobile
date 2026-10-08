package app.docvault.platform

/** "Today" or a short local date ("28 Sep 2026") for an ISO-8601 instant; the input when unparsable. */
expect fun formatShortDate(isoInstant: String): String

/** A calendar date without a time zone (reminders, dates found in documents). */
data class Ymd(val year: Int, val month: Int, val day: Int) : Comparable<Ymd> {
    override fun compareTo(other: Ymd) = compareValuesBy(this, other, { it.year }, { it.month }, { it.day })

    /** "2026-11-02", as the API sends calendar dates. */
    fun iso() = "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        /** "2026-11-02" → Ymd; null when it isn't a calendar date in that form. */
        fun parse(iso: String): Ymd? {
            val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").find(iso) ?: return null
            val (y, mo, d) = m.destructured
            return Ymd(y.toInt(), mo.toInt(), d.toInt()).takeIf { it.month in 1..12 && it.day in 1..31 }
        }
    }
}

/** The local calendar date of an instant. */
expect fun localDateOf(epochMillis: Long): Ymd

/** Epoch millis of [date] at [hour]:00 on this device's local time. */
expect fun localDateTimeMillis(date: Ymd, hour: Int): Long

/** Today on this device. */
expect fun todayLocal(): Ymd

/** "2 Nov 2026" for a calendar date, in the device's locale. */
expect fun formatYmd(date: Ymd): String
