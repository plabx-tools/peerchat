package social.peerthings.chat.core.matrix

import android.content.Context
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.ClientBuilder
import uniffi.matrix_sdk_crypto.CollectStrategy
import uniffi.matrix_sdk_crypto.DecryptionSettings
import uniffi.matrix_sdk_crypto.TrustRequirement
import org.matrix.rustcomponents.sdk.LogLevel
import org.matrix.rustcomponents.sdk.Session
import org.matrix.rustcomponents.sdk.SlidingSyncVersion
import org.matrix.rustcomponents.sdk.SlidingSyncVersionBuilder
import org.matrix.rustcomponents.sdk.SqliteStoreBuilder
import org.matrix.rustcomponents.sdk.TracingConfiguration
import org.matrix.rustcomponents.sdk.initPlatform
import social.peerthings.chat.BuildConfig
import social.peerthings.chat.core.auth.Registration
import social.peerthings.chat.core.auth.SafetyPhrase
import social.peerthings.chat.core.auth.SessionStore
import social.peerthings.chat.core.auth.StoredSession
import social.peerthings.chat.core.auth.Usernames
import social.peerthings.chat.core.links.PeerChatLink
import java.io.File
import java.util.UUID

/** One signed-in account. [key] is its data folder, which never changes. */
class Account(val key: String, val session: MatrixSession) {
    val server: String get() = session.serverName
}

/**
 * The accounts on this phone, one for each Matrix server. All of them stay signed in and keep syncing, so messages
 * and calls come in from every server; the screens show the open one, [session].
 * Signing up with an invite or signing in with a safety card adds an account and opens it.
 */
class AccountService(private val context: Context, private val store: SessionStore) {

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts

    private val _session = MutableStateFlow<MatrixSession?>(null)
    /** The open account, or null when there are none. */
    val session: StateFlow<MatrixSession?> = _session

    /** Called when the open account ended (signed out or deleted) and another one was opened in its place. */
    var onSwitched: () -> Unit = {}

    init {
        initOnce()
    }

    /** Chats with something new (unread or an invite), for each account key. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val unread: Flow<Map<String, Int>> = accounts.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyMap())
        else combine(list.map { a -> a.session.chats.map { chats -> a.key to chats.count { it.unread > 0 || it.isInvite } } }) { it.toMap() }
    }

    /** Opens another account. The caller resets the screens. */
    fun switchTo(key: String) {
        val a = _accounts.value.firstOrNull { it.key == key } ?: return
        store.current = a.key
        _session.value = a.session
    }

    fun keyOf(session: MatrixSession): String? = _accounts.value.firstOrNull { it.session === session }?.key

    /** The account that has this chat (notifications only carry the room). */
    fun accountFor(roomId: String): Account? =
        _accounts.value.firstOrNull { a -> a.session.chats.value.any { it.roomId == roomId } }

    /** Reopens the stored accounts. Works offline: the SDK keeps everything in its local database. */
    suspend fun restore(): MatrixSession? {
        _session.value?.let { return it }
        if (_accounts.value.isEmpty()) {
            for (stored in store.loadAll()) reopen(stored)?.let { add(it) }
        }
        val list = _accounts.value
        val open = list.firstOrNull { it.key == store.current } ?: list.firstOrNull() ?: return null
        switchTo(open.key)
        return open.session
    }

    private suspend fun reopen(stored: StoredSession): Account? =
        runCatching {
            val client = buildClient(stored.homeserverUrl, stored.folder, stored.databaseKey, isUrl = true, sliding = stored.slidingSync)
            client.restoreSession(
                Session(
                    accessToken = stored.accessToken,
                    refreshToken = stored.refreshToken,
                    userId = stored.userId,
                    deviceId = stored.deviceId,
                    homeserverUrl = stored.homeserverUrl,
                    oauthData = null,
                    slidingSyncVersion = SlidingSyncVersion.valueOf(stored.slidingSync),
                )
            )
            Account(stored.folder, open(client, stored))
        }.onFailure { android.util.Log.w("PeerChat", "Couldn't reopen an account", it) }.getOrNull()

    private fun add(a: Account) { _accounts.value = _accounts.value.filter { it.key != a.key } + a }

    /** Adds a new account and opens it. */
    private fun added(client: Client, stored: StoredSession): MatrixSession {
        store.save(stored)
        val session = open(client, stored)
        add(Account(stored.folder, session))
        switchTo(stored.folder)
        return session
    }

    /** Refuses a second account on a server this phone already has one on. */
    private fun checkNew(server: String) {
        _accounts.value.firstOrNull { sameServer(it.server, server) }?.let {
            error("You're already on ${it.server}. Switch to it from the server menu at the top of PeerChat.")
        }
    }

    fun serverFor(invite: PeerChatLink.Join): String =
        invite.server ?: BuildConfig.DEFAULT_SERVER.ifBlank { error("This invite doesn't say which server to join.") }

    /** Checks the invite before asking for a name, so an expired invite is caught straight away. */
    suspend fun checkInvite(invite: PeerChatLink.Join): Boolean {
        checkNew(serverFor(invite))
        val client = ClientBuilder().inMemoryStore().serverNameOrHomeserverUrl(serverFor(invite)).build()
        return client.use { Registration(it.homeserver()).inviteIsValid(invite.code) }
    }

    suspend fun signUp(invite: PeerChatLink.Join, displayName: String, avatarJpeg: ByteArray?): MatrixSession {
        checkNew(serverFor(invite))
        val folder = UUID.randomUUID().toString()
        val dbKey = Usernames.randomPassword()
        val password = Usernames.randomPassword()
        val client = buildClient(serverFor(invite), folder, dbKey, isUrl = false)
        val homeserver = client.homeserver()
        val sliding = slidingSyncOf(client)
        val account = Registration(homeserver).register(displayName.trim(), invite.code, password)
        client.restoreSession(
            Session(
                accessToken = account.accessToken,
                refreshToken = account.refreshToken,
                userId = account.userId,
                deviceId = account.deviceId,
                homeserverUrl = homeserver,
                oauthData = null,
                slidingSyncVersion = sliding,
            )
        )
        val stored = StoredSession(
            userId = account.userId, deviceId = account.deviceId, accessToken = account.accessToken,
            refreshToken = account.refreshToken, homeserverUrl = homeserver, slidingSync = sliding.name,
            password = password, databaseKey = dbKey, folder = folder,
        )
        val session = added(client, stored)
        // Create this account's signing keys now, so its first phone is signed from the start.
        runCatching { session.ensureIdentity() }
        runCatching { session.setDisplayName(displayName) }
        avatarJpeg?.let { runCatching { session.setAvatar(it) } }
        return session
    }

    /** A new phone without the old one: the safety card says who you are, the safety phrase proves it. */
    suspend fun signInWithCard(card: PeerChatLink.Card, phrase: String): MatrixSession {
        checkNew(card.userId.substringAfter(':'))
        val folder = UUID.randomUUID().toString()
        val dbKey = Usernames.randomPassword()
        val password = SafetyPhrase.loginPassword(phrase, card.userId)
        val client = buildClient(card.server, folder, dbKey, isUrl = false)
        client.login(card.userId, password, "PeerChat", null)
        // Unlock old encrypted messages and verify this device with the same phrase.
        runCatching { client.encryption().recover(SafetyPhrase.normalize(phrase)) }
        val s = client.session()
        val stored = StoredSession(
            userId = s.userId, deviceId = s.deviceId, accessToken = s.accessToken, refreshToken = s.refreshToken,
            homeserverUrl = s.homeserverUrl, slidingSync = s.slidingSyncVersion.name,
            password = password, databaseKey = dbKey, folder = folder,
        )
        return added(client, stored)
    }

    private fun open(client: Client, stored: StoredSession): RustMatrixSession {
        var current = stored
        val session = RustMatrixSession(client, object : RustMatrixSession.Callbacks {
            override fun passwordChanged(newPassword: String) {
                current = current.copy(password = newPassword)
                store.save(current)
            }
            override fun currentPassword(): String = current.password
            override fun ended() {
                store.remove(current.folder)
                File(context.filesDir, "accounts/${current.folder}").deleteRecursively()
                File(context.cacheDir, "accounts/${current.folder}").deleteRecursively()
                val wasOpen = _session.value != null && keyOf(_session.value!!) == current.folder
                _accounts.value = _accounts.value.filter { it.key != current.folder }
                if (wasOpen) {
                    val next = _accounts.value.firstOrNull()
                    if (next == null) _session.value = null else { switchTo(next.key); onSwitched() }
                }
            }
        })
        return session
    }

    private suspend fun slidingSyncOf(client: Client): SlidingSyncVersion {
        val versions = runCatching { client.availableSlidingSyncVersions() }.getOrDefault(emptyList())
        return when {
            SlidingSyncVersion.STABLE in versions -> SlidingSyncVersion.STABLE
            SlidingSyncVersion.UNSTABLE in versions -> SlidingSyncVersion.UNSTABLE
            else -> error("This Matrix server is too old for PeerChat: it needs simplified sliding sync (recent Synapse).")
        }
    }

    private suspend fun buildClient(server: String, folder: String, dbKey: String, isUrl: Boolean, sliding: String? = null): Client {
        val data = File(context.filesDir, "accounts/$folder").apply { mkdirs() }
        val cache = File(context.cacheDir, "accounts/$folder").apply { mkdirs() }
        val syncBuilder = when (sliding) {
            SlidingSyncVersion.STABLE.name -> SlidingSyncVersionBuilder.STABLE
            SlidingSyncVersion.UNSTABLE.name -> SlidingSyncVersionBuilder.UNSTABLE
            // New accounts: accept the server's sliding sync under either name it may advertise
            // (org.matrix.simplified_msc3575 or …simplified_msc3575.stable). DISCOVER_STABLE refused Synapse 1.167,
            // which lists only the first.
            else -> SlidingSyncVersionBuilder.DISCOVER
        }
        var builder = ClientBuilder()
            .sqliteStore(SqliteStoreBuilder(data.absolutePath, cache.absolutePath).passphrase(dbKey))
            .slidingSyncVersionBuilder(syncBuilder)
            .autoEnableCrossSigning(true)
            .autoEnableBackups(true)
            // Message keys only go to devices their owner has signed (cross-signing). A device someone adds to an
            // account on the server, without the owner's keys, gets nothing (MSC4153, "exclude insecure devices").
            .roomKeyRecipientStrategy(CollectStrategy.IDENTITY_BASED_STRATEGY)
            // ...and messages from unsigned devices aren't shown.
            .decryptionSettings(DecryptionSettings(TrustRequirement.CROSS_SIGNED_OR_LEGACY))
        builder = if (isUrl) builder.homeserverUrl(server) else builder.serverNameOrHomeserverUrl(server)
        return builder.build()
    }

    companion object {
        /** "alpha.boxi.io", "https://alpha.boxi.io/" and "ALPHA.boxi.io:443" are the same server. */
        fun sameServer(a: String, b: String): Boolean = hostOf(a) == hostOf(b)

        private fun hostOf(s: String): String =
            s.trim().lowercase().substringAfter("://").substringBefore('/').removeSuffix(":443")

        @Volatile private var initialised = false

        private fun initOnce() {
            if (initialised) return
            synchronized(this) {
                if (initialised) return
                runCatching {
                    initPlatform(
                        TracingConfiguration(
                            logLevel = LogLevel.WARN,
                            traceLogPacks = emptyList(),
                            extraTargets = emptyList(),
                            writeToStdoutOrSystem = true,
                            writeToFiles = null,
                            sentryConfig = null,
                        ),
                        false,
                    )
                }
                initialised = true
            }
        }
    }
}
