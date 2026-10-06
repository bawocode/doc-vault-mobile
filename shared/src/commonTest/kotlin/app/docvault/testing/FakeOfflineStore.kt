package app.docvault.testing

import app.docvault.data.offline.OfflineStore
import app.docvault.data.offline.OutboxEntry
import app.docvault.data.offline.SavedAnswer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory OfflineStore with the same semantics as SqlOfflineStore. */
class FakeOfflineStore : OfflineStore {
    val settings = MutableStateFlow<Map<String, String>>(emptyMap())
    val entries = MutableStateFlow<Map<Pair<String, String>, OutboxEntry>>(emptyMap())
    val saved = linkedMapOf<String, SavedAnswer>()

    override suspend fun setting(key: String) = settings.value[key]
    override suspend fun putSetting(key: String, value: String) { settings.value = settings.value + (key to value) }
    override fun settingFlow(key: String): Flow<String?> = settings.map { it[key] }

    override suspend fun putOutbox(entry: OutboxEntry) { entries.value = entries.value + ((entry.documentId to entry.field) to entry) }
    override suspend fun outbox() = entries.value.values.sortedWith(compareBy({ it.updatedAt }, { it.documentId }, { it.field }))
    override suspend fun outboxFor(documentId: String) = outbox().filter { it.documentId == documentId }
    override suspend fun deleteOutbox(entry: OutboxEntry) {
        val key = entry.documentId to entry.field
        if (entries.value[key]?.updatedAt == entry.updatedAt) entries.value = entries.value - key
    }
    override suspend fun deleteOutboxFor(documentId: String) { entries.value = entries.value.filterKeys { it.first != documentId } }
    override fun outboxCount(): Flow<Long> = entries.map { it.size.toLong() }

    override suspend fun putSavedAnswer(answer: SavedAnswer, keep: Int) {
        saved[answer.conversationId] = answer
        val keepIds = saved.values.sortedByDescending { it.updatedAt }.take(keep).map { it.conversationId }.toSet()
        saved.keys.retainAll(keepIds)
    }
    override suspend fun savedAnswers() = saved.values.sortedByDescending { it.updatedAt }
    override suspend fun savedAnswer(conversationId: String) = saved[conversationId]?.json
    override suspend fun deleteSavedAnswer(conversationId: String) { saved.remove(conversationId) }

    override suspend fun clear() { settings.value = emptyMap(); entries.value = emptyMap(); saved.clear() }
}
