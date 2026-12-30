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

class SessionStore(private val store: SecureStore) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): StoredSession? = store.get(KEY)?.let { runCatching { json.decodeFromString<StoredSession>(it) }.getOrNull() }

    fun save(session: StoredSession) = store.put(KEY, json.encodeToString(session))

    fun clear() = store.put(KEY, null)

    private companion object { const val KEY = "session" }
}
