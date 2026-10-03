package app.docvault.platform

import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSISO8601DateFormatWithFractionalSeconds
import platform.Foundation.NSISO8601DateFormatWithInternetDateTime
import platform.Foundation.NSISO8601DateFormatter

private val iso = NSISO8601DateFormatter().apply {
    formatOptions = NSISO8601DateFormatWithInternetDateTime or NSISO8601DateFormatWithFractionalSeconds
}
private val shortDate = NSDateFormatter().apply { setLocalizedDateFormatFromTemplate("d MMM yyyy") }

actual fun formatShortDate(isoInstant: String): String {
    val date = iso.dateFromString(isoInstant) ?: return isoInstant
    return if (NSCalendar.currentCalendar.isDateInToday(date)) "Today" else shortDate.stringFromDate(date)
}

@Suppress("unused") private fun now() = NSDate()
