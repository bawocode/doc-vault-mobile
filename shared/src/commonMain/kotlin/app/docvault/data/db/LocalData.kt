package app.docvault.data.db

import app.docvault.data.auth.MeDto
import app.docvault.db.DocVaultDatabase
import kotlin.time.Clock

/** Everything stored locally about the signed-in user. Sign-out wipes it all (OFF-8). */
interface LocalData {
    suspend fun saveAccount(me: MeDto)
    suspend fun wipe()
}

/** [library] clears the document mirror, staged uploads and caches (LibraryController.wipe). */
class SqlLocalData(private val db: DocVaultDatabase, private val library: suspend () -> Unit = {}) : LocalData {
    override suspend fun saveAccount(me: MeDto) {
        db.accountQueries.upsert(me.id, me.email, me.displayName, me.plan, me.storageUsedBytes, Clock.System.now().toEpochMilliseconds())
    }

    override suspend fun wipe() {
        // Grows with every stage that adds local tables (cards, FTS, outbox, cached files).
        db.accountQueries.clear()
        library()
    }
}
