package social.peerthings.chat.core.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Everything needed to open the account again after the app restarts. Stored only in [SecureStore]. */
@Serializable
data class StoredSession(
    val userId: String,
    val deviceId: String,
    val accessToken: String,
    val refreshToken: String? = null,
    val homeserverUrl: String,
    val slidingSync: String,
    /** The account password: random at sign-up, derived from the safety phrase once that's set. */
    val password: String,
    /** Key for the encrypted local database. */
    val databaseKey: String,
    /** Folder name for this account's local data. */
    val folder: String,
)

/**
 * The accounts on this phone, one for each server, and which one is open. Stored only in [SecureStore].
 * Version 1.0.6 and older kept a single account under "session"; it's moved into the list the first time.
 */
class SessionStore(private val store: SecureStore) {
    private val json = Json { ignoreUnknownKeys = true }

    fun loadAll(): List<StoredSession> {
        store.get(LIST)?.let { text -> return runCatching { json.decodeFromString<List<StoredSession>>(text) }.getOrDefault(emptyList()) }
        val old = store.get(OLD)?.let { runCatching { json.decodeFromString<StoredSession>(it) }.getOrNull() } ?: return emptyList()
        write(listOf(old))
        current = old.folder
        store.put(OLD, null)
        return listOf(old)
    }

    /** Adds the account, or updates it if it's already here (same [StoredSession.folder]). */
    fun save(session: StoredSession) = write(loadAll().filter { it.folder != session.folder } + session)

    fun remove(folder: String) {
        write(loadAll().filter { it.folder != folder })
        if (current == folder) current = null
    }

    /** The folder of the account that's open. */
    var current: String?
        get() = store.get(CURRENT)
        set(v) = store.put(CURRENT, v)

    private fun write(list: List<StoredSession>) = store.put(LIST, json.encodeToString(list))

    private companion object {
        const val LIST = "sessions"
        const val CURRENT = "current"
        const val OLD = "session"
    }
}
