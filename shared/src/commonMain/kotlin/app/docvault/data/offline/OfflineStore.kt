package app.docvault.data.offline

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.docvault.db.DocVaultDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A field edited offline, waiting to be sent (OFF-7). */
data class OutboxEntry(val documentId: String, val field: String, val value: String, val updatedAt: Long)

/** A conversation as last seen online, kept for reading offline. */
data class SavedAnswer(val conversationId: String, val json: String, val updatedAt: String)

/** Settings, outbox and saved answers (Stage 7). An interface so engines are testable without SQLite. */
interface OfflineStore {
    suspend fun setting(key: String): String?
    suspend fun putSetting(key: String, value: String)
    fun settingFlow(key: String): Flow<String?>

    /** Records an edit; a newer edit of the same field replaces the older one. */
    suspend fun putOutbox(entry: OutboxEntry)
    suspend fun outbox(): List<OutboxEntry>
    suspend fun outboxFor(documentId: String): List<OutboxEntry>
    /** Removes an entry only if it is unchanged since it was read (a newer edit stays queued). */
    suspend fun deleteOutbox(entry: OutboxEntry)
    suspend fun deleteOutboxFor(documentId: String)
    fun outboxCount(): Flow<Long>

    suspend fun putSavedAnswer(answer: SavedAnswer, keep: Int)
    suspend fun savedAnswers(): List<SavedAnswer>
    suspend fun savedAnswer(conversationId: String): String?
    suspend fun deleteSavedAnswer(conversationId: String)

    suspend fun clear()
}

class SqlOfflineStore(private val db: DocVaultDatabase) : OfflineStore {
    private val q get() = db.offlineQueries

    override suspend fun setting(key: String) = q.setting(key).executeAsOneOrNull()
    override suspend fun putSetting(key: String, value: String) {
        q.putSetting(key, value)
    }
    override fun settingFlow(key: String): Flow<String?> = q.setting(key).asFlow().map { it.executeAsOneOrNull() }

    override suspend fun putOutbox(entry: OutboxEntry) {
        q.putOutbox(entry.documentId, entry.field, entry.value, entry.updatedAt)
    }
    override suspend fun outbox() = q.outbox().executeAsList().map { OutboxEntry(it.document_id, it.field_, it.value_, it.updated_at) }
    override suspend fun outboxFor(documentId: String) =
        q.outboxFor(documentId).executeAsList().map { OutboxEntry(it.document_id, it.field_, it.value_, it.updated_at) }
    override suspend fun deleteOutbox(entry: OutboxEntry) {
        q.deleteOutbox(entry.documentId, entry.field, entry.updatedAt)
    }
    override suspend fun deleteOutboxFor(documentId: String) {
        q.deleteOutboxFor(documentId)
    }
    override fun outboxCount(): Flow<Long> = q.outboxCount().asFlow().mapToOne(Dispatchers.IO)

    override suspend fun putSavedAnswer(answer: SavedAnswer, keep: Int) {
        db.transaction {
            q.putSavedAnswer(answer.conversationId, answer.json, answer.updatedAt)
            q.trimSavedAnswers(keep.toLong())
        }
    }
    override suspend fun savedAnswers() = q.savedAnswers().executeAsList().map { SavedAnswer(it.conversation_id, it.json, it.updated_at) }
    override suspend fun savedAnswer(conversationId: String) = q.savedAnswer(conversationId).executeAsOneOrNull()
    override suspend fun deleteSavedAnswer(conversationId: String) {
        q.deleteSavedAnswer(conversationId)
    }

    override suspend fun clear() {
        db.transaction {
            q.clearSettings()
            q.clearOutbox()
            q.clearSavedAnswers()
        }
    }
}
