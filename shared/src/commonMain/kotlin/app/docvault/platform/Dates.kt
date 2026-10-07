package app.docvault.platform

/** "Today" or a short local date ("28 Sep 2026") for an ISO-8601 instant; the input when unparsable. */
expect fun formatShortDate(isoInstant: String): String

/** A calendar date without a time zone (reminders, dates found in documents). */
data class Ymd(val year: Int, val month: Int, val day: Int) : Comparable<Ymd> {
    override fun compareTo(other: Ymd) = compareValuesBy(this, other, { it.year }, { it.month }, { it.day })
}

/** Epoch millis of [date] at [hour]:00 on this device's local time. */
expect fun localDateTimeMillis(date: Ymd, hour: Int): Long

/** Today on this device. */
expect fun todayLocal(): Ymd

/** "2 Nov 2026" for a calendar date, in the device's locale. */
expect fun formatYmd(date: Ymd): String
