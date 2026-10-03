package app.docvault.platform

/**
 * Small secret store: session tokens and the install id (ADR-0006). Android: AES-GCM with a
 * Keystore key; iOS: Keychain, accessible after first unlock on this device only (so background
 * uploads can refresh tokens), never synced or backed up.
 */
interface SecureStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
    /** Removes everything this app stored (sign-out / account deletion, OFF-8). */
    fun clear()
}

/** In-memory implementation for tests. */
class InMemorySecureStore : SecureStore {
    private val values = mutableMapOf<String, String>()
    override fun get(key: String) = values[key]
    override fun put(key: String, value: String) { values[key] = value }
    override fun remove(key: String) { values.remove(key) }
    override fun clear() = values.clear()
}
