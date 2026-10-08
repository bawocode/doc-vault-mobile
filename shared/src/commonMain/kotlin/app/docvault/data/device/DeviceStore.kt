package app.docvault.data.device

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.docvault.db.DocVaultDatabase
import app.docvault.platform.WatchedFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Reminder(
    val id: String,
    val documentId: String,
    val title: String,
    val dueAt: Long,
    val notifyAt: Long,
    val leadDays: Int = 0,
    val factId: String? = null,
)

/** A stored reminder and its sync state: [dirty] = not uploaded yet; [deleted] = delete not sent yet. */
data class ReminderRow(val reminder: Reminder, val dirty: Boolean, val deleted: Boolean)

/** This phone's folders, offered files, reading positions (never sent to the server) and reminders (synced). */
interface DeviceStore {
    fun folders(): Flow<List<WatchedFolder>>
    suspend fun folderList(): List<WatchedFolder>
    suspend fun putFolder(folder: WatchedFolder, at: Long)
    suspend fun deleteFolder(uri: String)
    suspend fun seenUris(): Set<String>
    suspend fun markSeen(uris: Collection<String>, state: String, at: Long)
    fun reminders(): Flow<List<Reminder>>
    fun remindersFor(documentId: String): Flow<List<Reminder>>
    suspend fun reminderList(): List<Reminder>
    suspend fun reminderRows(): List<ReminderRow>
    suspend fun putReminder(r: Reminder, at: Long, dirty: Boolean)
    suspend fun markReminderDeleted(id: String)
    suspend fun markReminderClean(id: String)
    suspend fun deleteReminder(id: String)
    suspend fun readingPosition(documentId: String): Int?
    suspend fun putReadingPosition(documentId: String, page: Int, at: Long)
    suspend fun clear()
}

class SqlDeviceStore(private val db: DocVaultDatabase) : DeviceStore {
    private val q get() = db.deviceQueries

    override fun folders() = q.watchedFolders().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map { WatchedFolder(it.uri, it.name) } }
    override suspend fun folderList() = q.watchedFolders().awaitAsList().map { WatchedFolder(it.uri, it.name) }
    override suspend fun putFolder(folder: WatchedFolder, at: Long) { q.putWatchedFolder(folder.uri, folder.name, at) }
    override suspend fun deleteFolder(uri: String) { q.deleteWatchedFolder(uri) }
    override suspend fun seenUris() = q.deviceFileStates().awaitAsList().toSet()
    override suspend fun markSeen(uris: Collection<String>, state: String, at: Long) {
        db.transaction { uris.forEach { q.putDeviceFile(it, state, at) } }
    }

    private fun map(r: app.docvault.db.Reminder) = Reminder(r.id, r.document_id, r.title, r.due_at, r.notify_at, r.lead_days.toInt(), r.fact_id)
    override fun reminders() = q.reminders().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map(::map) }
    override fun remindersFor(documentId: String) = q.remindersFor(documentId).asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map(::map) }
    override suspend fun reminderList() = q.reminders().awaitAsList().map(::map)
    override suspend fun reminderRows() = q.allReminderRows().awaitAsList().map { ReminderRow(map(it), it.dirty != 0L, it.deleted != 0L) }
    override suspend fun putReminder(r: Reminder, at: Long, dirty: Boolean) {
        q.putReminder(r.id, r.documentId, r.title, r.dueAt, r.notifyAt, at, r.leadDays.toLong(), r.factId, if (dirty) 1L else 0L)
    }
    override suspend fun markReminderDeleted(id: String) { q.markReminderDeleted(id) }
    override suspend fun markReminderClean(id: String) { q.markReminderClean(id) }
    override suspend fun deleteReminder(id: String) { q.deleteReminder(id) }
    override suspend fun readingPosition(documentId: String) = q.readingPosition(documentId).awaitAsOneOrNull()?.toInt()
    override suspend fun putReadingPosition(documentId: String, page: Int, at: Long) { q.putReadingPosition(documentId, page.toLong(), at) }
    override suspend fun clear() { q.clearDevice() }
}
