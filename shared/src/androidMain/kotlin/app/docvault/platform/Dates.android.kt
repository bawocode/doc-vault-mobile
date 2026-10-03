package app.docvault.platform

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

actual fun formatShortDate(isoInstant: String): String = runCatching {
    val date = Instant.parse(isoInstant).atZone(ZoneId.systemDefault()).toLocalDate()
    if (date == LocalDate.now()) "Today" else date.format(shortDate)
}.getOrDefault(isoInstant)
