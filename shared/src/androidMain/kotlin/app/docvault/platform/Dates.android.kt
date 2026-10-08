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

actual fun localDateTimeMillis(date: Ymd, hour: Int): Long =
    LocalDate.of(date.year, date.month, date.day).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

actual fun todayLocal(): Ymd = LocalDate.now().let { Ymd(it.year, it.monthValue, it.dayOfMonth) }

actual fun formatYmd(date: Ymd): String = LocalDate.of(date.year, date.month, date.day).format(shortDate)

actual fun localDateOf(epochMillis: Long): Ymd =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().let { Ymd(it.year, it.monthValue, it.dayOfMonth) }
