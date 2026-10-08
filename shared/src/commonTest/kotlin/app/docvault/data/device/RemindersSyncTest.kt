package app.docvault.data.device

import app.docvault.platform.WatchedFolder
import app.docvault.platform.Ymd
import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reminders sync with the account (Document Intelligence P1): local first, then up and down. */
class RemindersSyncTest {
    private val harness = AuthHarness()
    private val api get() = harness.api
    private val store = MemoryDeviceStore()
    private val scheduler = RecordingScheduler()
    private var ids = 0
    private val reminders = Reminders(store, scheduler, now = { NOW }, newId = { "r${++ids}" }, api = RemindersApi(harness.client))

    private fun dto(id: String, status: String = "active", notifyAt: String = "2030-09-19T08:00:00.000Z") =
        """{"id":"$id","documentId":"d1","factId":null,"title":"Passport · expires 18 Mar 2031","dueDate":"2031-03-18","leadDays":180,"notifyAt":"$notifyAt","status":"$status","snoozedUntil":null,"updatedAt":"2026-10-08T10:00:00.000Z"}"""

    private fun serverList(vararg items: String) {
        api.routes["GET /v1/reminders"] = { respond("""{"items":[${items.joinToString(",")}]}""", HttpStatusCode.OK, FakeApi.JSON) }
    }

    @Test fun madeOfflineThenUploadedOnTheNextSync() = runTest {
        // Offline: the PUT fails, the reminder is kept (dirty) and scheduled on this phone.
        api.routes["PUT /v1/reminders/r1"] = { throw RuntimeException("offline") }
        reminders.add("d1", "Passport", "expires", Ymd(2031, 3, 18), 180)
        assertTrue(store.rows.getValue("r1").dirty)
        assertEquals(listOf("r1"), scheduler.scheduled.keys.toList())

        api.routes["PUT /v1/reminders/r1"] = { respond(dto("r1"), HttpStatusCode.OK, FakeApi.JSON) }
        serverList(dto("r1"))
        reminders.sync()
        assertFalse(store.rows.getValue("r1").dirty)
        val body = api.bodyOf(api.requests.last { it.method.value == "PUT" })
        assertTrue(""""dueDate":"2031-03-18"""" in body && """"leadDays":180""" in body, body)
    }

    @Test fun otherPhonesAddsDoneAndDeletesArrive() = runTest {
        store.putReminder(Reminder("gone", "d1", "Old", NOW + DAY, NOW + DAY / 2), NOW, dirty = false)
        store.putReminder(Reminder("done", "d1", "Paid", NOW + DAY, NOW + DAY / 2), NOW, dirty = false)
        serverList(dto("new"), dto("done", status = "done"))
        reminders.sync()
        assertEquals(setOf("new"), store.rows.keys)
        assertTrue("new" in scheduler.scheduled)
        assertTrue(scheduler.cancelled.containsAll(listOf("gone", "done")))
    }

    @Test fun snoozeOnAnotherPhoneMovesTheNotification() = runTest {
        serverList(dto("s1"))
        reminders.sync()
        val first = store.rows.getValue("s1").reminder.notifyAt
        serverList(dto("s1").replace("\"snoozedUntil\":null", "\"snoozedUntil\":\"2030-09-26T08:00:00.000Z\""))
        reminders.sync()
        assertEquals(first + 7 * DAY, store.rows.getValue("s1").reminder.notifyAt)
    }

    @Test fun deletedOfflineIsDeletedOnTheAccountLater() = runTest {
        store.putReminder(Reminder("x", "d1", "Bill", NOW + DAY, NOW + DAY / 2), NOW, dirty = false)
        api.routes["DELETE /v1/reminders/x"] = { throw RuntimeException("offline") }
        reminders.delete(store.rows.getValue("x").reminder)
        assertTrue(store.rows.getValue("x").deleted, "kept as a tombstone until the server hears")

        api.routes["DELETE /v1/reminders/x"] = { respond("", HttpStatusCode.NotFound, FakeApi.JSON) } // already gone: fine
        serverList()
        reminders.sync()
        assertTrue(store.rows.isEmpty())
    }

    @Test fun aReminderForADeletedDocumentIsDropped() = runTest {
        store.putReminder(Reminder("orphan", "d-deleted", "Bill", NOW + DAY, NOW + DAY / 2), NOW, dirty = true)
        api.routes["PUT /v1/reminders/orphan"] = { respond(FakeApi.error("DOCUMENT_NOT_FOUND"), HttpStatusCode.NotFound, FakeApi.JSON) }
        serverList()
        reminders.sync()
        assertTrue(store.rows.isEmpty())
        assertTrue("orphan" in scheduler.cancelled)
    }

    private companion object {
        const val DAY = 86_400_000L
        const val NOW = 1_791_000_000_000L // 2026-10
    }
}

class RecordingScheduler : DeviceScheduler {
    val scheduled = linkedMapOf<String, Reminder>()
    val cancelled = mutableListOf<String>()
    override fun scheduleFolderChecks(enabled: Boolean) = Unit
    override fun scheduleReminder(r: Reminder, body: String) { scheduled[r.id] = r }
    override fun cancelReminder(id: String) { cancelled += id; scheduled.remove(id) }
}

class MemoryDeviceStore : DeviceStore {
    val rows = linkedMapOf<String, ReminderRow>()
    private val changes = MutableStateFlow(0)
    private fun live() = rows.values.filter { !it.deleted }.map { it.reminder }.sortedBy { it.dueAt }
    override fun folders(): Flow<List<WatchedFolder>> = MutableStateFlow(emptyList())
    override suspend fun folderList() = emptyList<WatchedFolder>()
    override suspend fun putFolder(folder: WatchedFolder, at: Long) = Unit
    override suspend fun deleteFolder(uri: String) = Unit
    override suspend fun seenUris() = emptySet<String>()
    override suspend fun markSeen(uris: Collection<String>, state: String, at: Long) = Unit
    override fun reminders() = changes.map { live() }
    override fun remindersFor(documentId: String) = changes.map { live().filter { it.documentId == documentId } }
    override suspend fun reminderList() = live()
    override suspend fun reminderRows() = rows.values.toList()
    override suspend fun putReminder(r: Reminder, at: Long, dirty: Boolean) { rows[r.id] = ReminderRow(r, dirty, false); changes.value++ }
    override suspend fun markReminderDeleted(id: String) { rows[id]?.let { rows[id] = it.copy(dirty = true, deleted = true) }; changes.value++ }
    override suspend fun markReminderClean(id: String) { rows[id]?.let { rows[id] = it.copy(dirty = false) } }
    override suspend fun deleteReminder(id: String) { rows.remove(id); changes.value++ }
    override suspend fun readingPosition(documentId: String): Int? = null
    override suspend fun putReadingPosition(documentId: String, page: Int, at: Long) = Unit
    override suspend fun clear() { rows.clear() }
}
