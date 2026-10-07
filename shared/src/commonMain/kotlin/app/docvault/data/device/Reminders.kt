package app.docvault.data.device

import app.docvault.platform.Ymd
import app.docvault.platform.formatYmd
import app.docvault.platform.localDateTimeMillis
import kotlinx.coroutines.flow.Flow

/**
 * Due-date reminders (2026-10-07): a notification at 9:00 some days before a date in a document
 * ("Gas Bill Payment · due 2 Nov 2026"). Kept on this phone; scheduled with the platform.
 */
class Reminders(
    private val store: DeviceStore,
    private val scheduler: DeviceScheduler,
    private val now: () -> Long,
    private val newId: () -> String,
) {
    fun all(): Flow<List<Reminder>> = store.reminders()
    fun forDocument(id: String): Flow<List<Reminder>> = store.remindersFor(id)

    /** [daysBefore] days ahead of [date] at 9:00, or today at 9:00 if that has passed (never in the past). */
    suspend fun add(documentId: String, documentTitle: String, label: String, date: Ymd, daysBefore: Int): Reminder {
        val due = localDateTimeMillis(date, 9)
        val wanted = due - daysBefore * DAY
        val notifyAt = maxOf(wanted, now() + MINUTE)
        val r = Reminder(newId(), documentId, "$documentTitle · ${label.ifBlank { "due" }} ${formatYmd(date)}", due, notifyAt)
        store.putReminder(r, now())
        scheduler.scheduleReminder(r, body(daysBefore, date))
        return r
    }

    suspend fun delete(r: Reminder) {
        scheduler.cancelReminder(r.id)
        store.deleteReminder(r.id)
    }

    private fun body(daysBefore: Int, date: Ymd) = when (daysBefore) {
        0 -> "Due today"
        1 -> "Due tomorrow, ${formatYmd(date)}"
        else -> "Due in $daysBefore days, ${formatYmd(date)}"
    }

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
    }
}
