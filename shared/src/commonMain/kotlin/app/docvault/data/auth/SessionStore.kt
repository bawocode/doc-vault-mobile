package app.docvault.data.auth

import app.docvault.data.remote.ApiJson
import app.docvault.platform.SecureStore
import kotlinx.serialization.Serializable
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Serializable
data class StoredSession(val accessToken: String, val refreshToken: String, val userId: String, val email: String)

/** Session tokens + install id in the platform secure store. Never in SQLite or logs (ADR-0006). */
class SessionStore(private val store: SecureStore) {
    fun load(): StoredSession? =
        store.get(SESSION)?.let { runCatching { ApiJson.decodeFromString<StoredSession>(it) }.getOrNull() }

    fun save(session: StoredSession) = store.put(SESSION, ApiJson.encodeToString(session))

    fun updateTokens(access: String, refresh: String) {
        load()?.let { save(it.copy(accessToken = access, refreshToken = refresh)) }
    }

    /** Stable per-install id sent as `device.id` (unique per user server-side). */
    @OptIn(ExperimentalUuidApi::class)
    fun installId(): String = store.get(INSTALL_ID) ?: Uuid.random().toString().also { store.put(INSTALL_ID, it) }

    /** Sign-out wipes everything, install id included. */
    fun clear() = store.clear()

    private companion object {
        const val SESSION = "session.v1"
        const val INSTALL_ID = "install_id"
    }
}
