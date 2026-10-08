package app.docvault.data.device

import app.docvault.data.remote.ApiException
import app.docvault.platform.Ymd
import app.docvault.platform.formatYmd
import app.docvault.platform.localDateOf
import app.docvault.platform.localDateTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Instant

/**
 * Due-date reminders: a notification at 9:00 some days before a date in a document ("Gas Bill Payment ·
 * due 2 Nov 2026"). Kept on this phone first (works offline, notifications scheduled here) and synced
 * with the account (Document Intelligence P1): changes upload when online, other phones' changes arrive
 * on each library sync. Notifications are always local, so a reminder never notifies twice on one phone.
 */
class Reminders(
    private val store: DeviceStore,
    private val scheduler: DeviceScheduler,
    private val now: () -> Long,
    private val newId: () -> String,
    /** Null in tests / signed out: reminders stay on this phone. */
    private val api: RemindersApi? = null,
) {
    private val syncing = Mutex()

    fun all(): Flow<List<Reminder>> = store.reminders()
    fun forDocument(id: String): Flow<List<Reminder>> = store.remindersFor(id)

    /** [daysBefore] days ahead of [date] at 9:00, or today at 9:00 if that has passed (never in the past). */
    suspend fun add(documentId: String, documentTitle: String, label: String, date: Ymd, daysBefore: Int, factId: String? = null): Reminder {
        val due = localDateTimeMillis(date, 9)
        val notifyAt = notifyFor(due, daysBefore)
        val r = Reminder(newId(), documentId, "$documentTitle · ${label.ifBlank { "due" }} ${formatYmd(date)}", due, notifyAt, daysBefore, factId)
        store.putReminder(r, now(), dirty = true)
        scheduler.scheduleReminder(r, body(daysBefore, date))
        runCatching { upload(r) }
        return r
    }

    suspend fun delete(r: Reminder) {
        scheduler.cancelReminder(r.id)
        store.markReminderDeleted(r.id)
        runCatching { sendDelete(r.id) }
    }

    /** Signed out: stop this phone's notifications; the account keeps the reminders. */
    suspend fun unscheduleAll() {
        store.reminderRows().forEach { scheduler.cancelReminder(it.reminder.id) }
    }

    /** Upload what changed here, then take the account's list (other phones' adds, deletes, done, snooze). */
    suspend fun sync() {
        val api = api ?: return
        syncing.withLock {
            for (row in store.reminderRows().filter { it.dirty }) {
                if (row.deleted) sendDelete(row.reminder.id)
                else try {
                    upload(row.reminder)
                } catch (e: ApiException.Http) {
                    // Its document was deleted (the account drops its reminders too).
                    if (e.status != 404) throw e
                    scheduler.cancelReminder(row.reminder.id)
                    store.deleteReminder(row.reminder.id)
                }
            }
            val server = api.list().associateBy { it.id }
            val local = store.reminderRows().associateBy { it.reminder.id }
            for ((id, dto) in server) {
                val mine = local[id]
                if (mine?.dirty == true) continue
                val incoming = dto.toReminder() ?: continue
                if (dto.status != "active") {
                    if (mine != null) { scheduler.cancelReminder(id); store.deleteReminder(id) }
                    continue
                }
                if (mine == null || mine.reminder != incoming) {
                    store.putReminder(incoming, now(), dirty = false)
                    scheduler.cancelReminder(id)
                    if (incoming.notifyAt > now()) {
                        scheduler.scheduleReminder(incoming, body(incoming.leadDays, localDateOf(incoming.dueAt)))
                    }
                }
            }
            // Uploaded before but gone from the account: removed on another phone.
            for ((id, row) in local) {
                if (!row.dirty && id !in server) { scheduler.cancelReminder(id); store.deleteReminder(id) }
            }
        }
    }

    private suspend fun upload(r: Reminder) {
        val api = api ?: return
        api.save(
            r.id,
            SaveReminderRequest(
                documentId = r.documentId.ifBlank { null },
                factId = r.factId,
                title = r.title.take(200),
                dueDate = localDateOf(r.dueAt).iso(),
                leadDays = r.leadDays.coerceIn(0, 400),
                notifyAt = Instant.fromEpochMilliseconds(r.notifyAt).toString(),
            ),
        )
        store.markReminderClean(r.id)
    }

    private suspend fun sendDelete(id: String) {
        val api = api ?: return
        try {
            api.delete(id)
        } catch (e: ApiException.Http) {
            if (e.status != 404) throw e
        }
        store.deleteReminder(id)
    }

    private fun notifyFor(due: Long, daysBefore: Int) = maxOf(due - daysBefore * DAY, now() + MINUTE)

    private fun ReminderDto.toReminder(): Reminder? {
        val date = Ymd.parse(dueDate) ?: return null
        val at = runCatching { Instant.parse(snoozedUntil ?: notifyAt).toEpochMilliseconds() }.getOrNull() ?: return null
        return Reminder(id, documentId.orEmpty(), title, localDateTimeMillis(date, 9), at, leadDays, factId)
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
