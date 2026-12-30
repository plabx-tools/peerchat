package social.peerthings.chat.core.matrix

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/** Signing up with an invite, signing in with the safety card, and reopening the account when the app starts. */
class AccountService(private val context: Context, private val store: SessionStore) {

    private val _session = MutableStateFlow<MatrixSession?>(null)
    val session: StateFlow<MatrixSession?> = _session

    init {
        initOnce()
    }

    /** Reopens the stored account, if there is one. Works offline: the SDK keeps everything in its local database. */
    suspend fun restore(): MatrixSession? {
        _session.value?.let { return it }
        val stored = store.load() ?: return null
        return runCatching {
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
            open(client, stored)
        }.getOrNull()
    }

    fun serverFor(invite: PeerChatLink.Join): String =
        invite.server ?: BuildConfig.DEFAULT_SERVER.ifBlank { error("This invite doesn't say which server to join.") }

    /** Checks the invite before asking for a name, so an expired invite is caught straight away. */
    suspend fun checkInvite(invite: PeerChatLink.Join): Boolean {
        val client = ClientBuilder().inMemoryStore().serverNameOrHomeserverUrl(serverFor(invite)).build()
        return client.use { Registration(it.homeserver()).inviteIsValid(invite.code) }
    }

    suspend fun signUp(invite: PeerChatLink.Join, displayName: String, avatarJpeg: ByteArray?): MatrixSession {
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
        store.save(stored)
        val session = open(client, stored)
        // Create this account's signing keys now, so its first phone is signed from the start.
        runCatching { session.ensureIdentity() }
        runCatching { session.setDisplayName(displayName) }
        avatarJpeg?.let { runCatching { session.setAvatar(it) } }
        return session
    }

    /** A new phone without the old one: the safety card says who you are, the safety phrase proves it. */
    suspend fun signInWithCard(card: PeerChatLink.Card, phrase: String): MatrixSession {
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
        store.save(stored)
        return open(client, stored)
    }

    private fun open(client: Client, stored: StoredSession): MatrixSession {
        var current = stored
        val session = RustMatrixSession(client, object : RustMatrixSession.Callbacks {
            override fun passwordChanged(newPassword: String) {
                current = current.copy(password = newPassword)
                store.save(current)
            }
            override fun currentPassword(): String = current.password
            override fun ended() {
                store.clear()
                File(context.filesDir, "accounts/${current.folder}").deleteRecursively()
                File(context.cacheDir, "accounts/${current.folder}").deleteRecursively()
                _session.value = null
            }
        })
        _session.value = session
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
            else -> SlidingSyncVersionBuilder.DISCOVER_STABLE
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

    private companion object {
        @Volatile var initialised = false

        fun initOnce() {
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
