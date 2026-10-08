package app.docvault.platform

import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSISO8601DateFormatWithFractionalSeconds
import platform.Foundation.NSISO8601DateFormatWithInternetDateTime
import platform.Foundation.NSISO8601DateFormatter
import platform.Foundation.timeIntervalSince1970

private val iso = NSISO8601DateFormatter().apply {
    formatOptions = NSISO8601DateFormatWithInternetDateTime or NSISO8601DateFormatWithFractionalSeconds
}
private val shortDate = NSDateFormatter().apply { setLocalizedDateFormatFromTemplate("d MMM yyyy") }

actual fun formatShortDate(isoInstant: String): String {
    val date = iso.dateFromString(isoInstant) ?: return isoInstant
    return if (NSCalendar.currentCalendar.isDateInToday(date)) "Today" else shortDate.stringFromDate(date)
}

@Suppress("unused") private fun now() = NSDate()

private fun nsDate(date: Ymd, hour: Int): NSDate? {
    val parts = platform.Foundation.NSDateComponents().apply {
        year = date.year.toLong(); month = date.month.toLong(); day = date.day.toLong(); this.hour = hour.toLong()
    }
    return NSCalendar.currentCalendar.dateFromComponents(parts)
}

actual fun localDateTimeMillis(date: Ymd, hour: Int): Long =
    ((nsDate(date, hour)?.timeIntervalSince1970 ?: 0.0) * 1000).toLong()

actual fun todayLocal(): Ymd = ymdOf(NSDate())

actual fun localDateOf(epochMillis: Long): Ymd =
    ymdOf(NSDate(timeIntervalSinceReferenceDate = epochMillis / 1000.0 - 978_307_200.0))

private fun ymdOf(now: NSDate): Ymd {
    val cal = NSCalendar.currentCalendar
    val units = platform.Foundation.NSCalendarUnitYear or platform.Foundation.NSCalendarUnitMonth or platform.Foundation.NSCalendarUnitDay
    val c = cal.components(units, now)
    return Ymd(c.year.toInt(), c.month.toInt(), c.day.toInt())
}

actual fun formatYmd(date: Ymd): String = nsDate(date, 12)?.let { shortDate.stringFromDate(it) } ?: "${date.day}/${date.month}/${date.year}"
