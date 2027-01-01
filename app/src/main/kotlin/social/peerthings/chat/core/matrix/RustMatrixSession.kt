package social.peerthings.chat.core.matrix

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.AuthData
import org.matrix.rustcomponents.sdk.AuthDataPasswordDetails
import org.matrix.rustcomponents.sdk.ClientProperties
import org.matrix.rustcomponents.sdk.CrossSigningResetAuthType
import org.matrix.rustcomponents.sdk.SessionVerificationController
import org.matrix.rustcomponents.sdk.SessionVerificationControllerDelegate
import org.matrix.rustcomponents.sdk.SessionVerificationData
import org.matrix.rustcomponents.sdk.SessionVerificationRequestDetails
import social.peerthings.chat.core.model.VerifyStep
import org.matrix.rustcomponents.sdk.WidgetCapabilities
import org.matrix.rustcomponents.sdk.WidgetCapabilitiesProvider
import org.matrix.rustcomponents.sdk.generateWebviewUrl
import org.matrix.rustcomponents.sdk.getElementCallRequiredPermissions
import org.matrix.rustcomponents.sdk.makeWidgetDriver
import org.matrix.rustcomponents.sdk.newVirtualElementCallWidget
import uniffi.matrix_sdk.EncryptionSystem
import uniffi.matrix_sdk.HeaderStyle
import uniffi.matrix_sdk.Intent
import uniffi.matrix_sdk.NotificationType
import uniffi.matrix_sdk.VirtualElementCallWidgetConfig
import uniffi.matrix_sdk.VirtualElementCallWidgetProperties
import social.peerthings.chat.core.call.Calls
import org.matrix.rustcomponents.sdk.CreateRoomParameters
import org.matrix.rustcomponents.sdk.EnableRecoveryProgress
import org.matrix.rustcomponents.sdk.EnableRecoveryProgressListener
import org.matrix.rustcomponents.sdk.LatestEventValue
import org.matrix.rustcomponents.sdk.MediaSource
import org.matrix.rustcomponents.sdk.Membership
import org.matrix.rustcomponents.sdk.MembershipState
import org.matrix.rustcomponents.sdk.RecoveryState
import kotlinx.serialization.json.JsonObject
import social.peerthings.chat.core.model.Invite
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomInfo
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind
import org.matrix.rustcomponents.sdk.RoomListEntriesListener
import org.matrix.rustcomponents.sdk.RoomListEntriesUpdate
import org.matrix.rustcomponents.sdk.RoomListEntriesWithDynamicAdaptersResult
import org.matrix.rustcomponents.sdk.RoomPreset
import org.matrix.rustcomponents.sdk.RoomVisibility
import org.matrix.rustcomponents.sdk.SecretStorageKey
import org.matrix.rustcomponents.sdk.SyncService
import org.matrix.rustcomponents.sdk.TaskHandle
import social.peerthings.chat.core.auth.InteractiveAuth
import social.peerthings.chat.core.auth.SafetyPhrase
import social.peerthings.chat.core.links.PeerChatLink
import social.peerthings.chat.core.model.ChatSummary
import social.peerthings.chat.core.model.Device
import social.peerthings.chat.core.model.MyProfile
import social.peerthings.chat.core.model.Person
import social.peerthings.chat.core.net.MatrixHttp
import social.peerthings.chat.core.net.str
import java.net.URLEncoder

/**
 * A signed-in account on matrix-rust-sdk. Sync, rooms, encryption and key backup come from the SDK; a few things it
 * doesn't cover (the Synapse admin API, devices, password change) go through [MatrixHttp].
 */
class RustMatrixSession(
    private val client: Client,
    private val callbacks: Callbacks,
) : MatrixSession {

    /** How the session tells the account layer about changes it has to store, or that it has ended. */
    interface Callbacks {
        fun passwordChanged(newPassword: String)
        fun currentPassword(): String
        fun ended()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val myUserId: String = client.userId()
    override val serverName: String = client.userIdServerName()

    private val _chats = MutableStateFlow<List<ChatSummary>>(emptyList())
    override val chats: StateFlow<List<ChatSummary>> = _chats

    private val _profile = MutableStateFlow(MyProfile(myUserId, localName(myUserId), null))
    override val profile: StateFlow<MyProfile> = _profile

    private var syncService: SyncService? = null
    private var roomList: RoomListEntriesWithDynamicAdaptersResult? = null
    private var roomListHandle: TaskHandle? = null
    private val rooms = mutableListOf<Room>()
    private val refresh = Channel<Unit>(Channel.CONFLATED)
    private var refreshJob: Job? = null

    private fun http() = MatrixHttp(client.homeserver(), client.session().accessToken)

    // ---- Sync --------------------------------------------------------------------------------------------------

    override suspend fun start() {
        if (syncService != null) return
        scope.launch { loadProfile() }
        // Accounts made before signing keys were created at sign-up get them now (no-op if they exist).
        scope.launch { runCatching { ensureIdentity() } }
        watchVerification()
        refreshJob = scope.launch {
            for (u in refresh) {
                rebuildChats()
                delay(150) // collapse bursts of room updates into one rebuild
            }
        }
        val service = client.syncService().finish()
        syncService = service
        val listener = object : RoomListEntriesListener {
            override fun onUpdate(roomEntriesUpdate: List<RoomListEntriesUpdate>) {
                synchronized(rooms) { roomEntriesUpdate.forEach { apply(it) } }
                refresh.trySend(Unit)
            }
        }
        val result = service.roomListService().allRooms().entriesWithDynamicAdapters(500u, listener)
        roomList = result
        roomListHandle = result.entriesStream()
        result.controller().setFilter(
            RoomListEntriesDynamicFilterKind.All(listOf(RoomListEntriesDynamicFilterKind.NonSpace, RoomListEntriesDynamicFilterKind.NonLeft))
        )
        service.start()
    }

    override suspend fun stop() {
        syncService?.stop()
    }

    private fun apply(u: RoomListEntriesUpdate) {
        when (u) {
            is RoomListEntriesUpdate.Append -> rooms.addAll(u.values)
            is RoomListEntriesUpdate.Clear -> rooms.clear()
            is RoomListEntriesUpdate.PushFront -> rooms.add(0, u.value)
            is RoomListEntriesUpdate.PushBack -> rooms.add(u.value)
            is RoomListEntriesUpdate.PopFront -> if (rooms.isNotEmpty()) rooms.removeAt(0)
            is RoomListEntriesUpdate.PopBack -> if (rooms.isNotEmpty()) rooms.removeAt(rooms.lastIndex)
            is RoomListEntriesUpdate.Insert -> rooms.add(u.index.toInt().coerceAtMost(rooms.size), u.value)
            is RoomListEntriesUpdate.Set -> if (u.index.toInt() in rooms.indices) rooms[u.index.toInt()] = u.value
            is RoomListEntriesUpdate.Remove -> if (u.index.toInt() in rooms.indices) rooms.removeAt(u.index.toInt())
            is RoomListEntriesUpdate.Truncate -> while (rooms.size > u.length.toInt()) rooms.removeAt(rooms.lastIndex)
            is RoomListEntriesUpdate.Reset -> { rooms.clear(); rooms.addAll(u.values) }
        }
    }

    private suspend fun rebuildChats() {
        val snapshot = synchronized(rooms) { rooms.toList() }
        val summaries = snapshot.mapNotNull { room -> runCatching { summary(room) }.getOrNull() }
        // Invites first, then the SDK's own order (most recent activity first).
        _chats.value = summaries.sortedWith(compareByDescending<ChatSummary> { it.isInvite })
    }

    private suspend fun summary(room: Room): ChatSummary {
        val info = room.roomInfo()
        val (preview, ts) = when (val latest = room.latestEvent()) {
            is LatestEventValue.Remote -> {
                val text = Mapping.previewOf(latest.content)
                val who = if (info.isDirect || latest.isOwn) (if (latest.isOwn) "You: " else "") else Mapping.name(latest.profile, latest.sender) + ": "
                (text?.let { who + it }) to latest.timestamp.toLong()
            }
            is LatestEventValue.Local -> Mapping.previewOf(latest.content)?.let { "You: $it" } to latest.timestamp.toLong()
            is LatestEventValue.RemoteInvite -> "Wants to chat with you" to null
            else -> null to null
        }
        val isInvite = info.membership == Membership.INVITED
        val hero = info.heroes.firstOrNull()
        return ChatSummary(
            roomId = info.id,
            name = nameOf(info) ?: room.displayName() ?: "Chat",
            avatarUrl = info.avatarUrl ?: if (info.isDirect) hero?.avatarUrl else null,
            lastMessage = preview,
            timestamp = ts,
            unread = info.notificationCount.toInt(),
            isDirect = info.isDirect,
            isInvite = isInvite,
            inviterName = info.inviter?.let { nameFor(it.displayName, it.userId) },
            memberCount = peopleCount(info),
            callActive = info.hasRoomCall,
            inCall = myUserId in info.activeRoomCallParticipants,
        )
    }

    // ---- Profile -----------------------------------------------------------------------------------------------

    private suspend fun loadProfile() {
        runCatching {
            _profile.value = MyProfile(myUserId, nameFor(client.displayName(), myUserId), client.avatarUrl())
        }
    }

    override suspend fun setDisplayName(name: String) {
        client.setDisplayName(name.trim())
        loadProfile()
    }

    override suspend fun setAvatar(jpeg: ByteArray) {
        client.uploadAvatar("image/jpeg", jpeg)
        loadProfile()
    }

    // ---- People ------------------------------------------------------------------------------------------------

    /** Server accounts that aren't people: the Everyone room's creator and the server-notices sender. */
    private val serverAccounts: Set<String> by lazy { setOf("@system:$serverName", "@notices:$serverName") }

    private fun isPerson(userId: String) = userId != myUserId && userId !in serverAccounts

    override suspend fun everyone(): List<Person> {
        val alias = "#everyone:$serverName"
        val roomId = runCatching { client.resolveRoomAlias(alias)?.roomId }.getOrNull()
        var room = roomId?.let { client.getRoom(it) }
        if (roomId != null && (room == null || room.membership() != Membership.JOINED)) {
            room = runCatching { client.joinRoomByIdOrAlias(alias, emptyList()) }.getOrNull()
        }
        if (room == null) return peopleFromChats()
        val members = room.members()
        val people = mutableListOf<Person>()
        while (true) {
            val chunk = members.nextChunk(500u) ?: break
            chunk.filter { it.membership is MembershipState.Join }
                .filter { isPerson(it.userId) }
                .mapTo(people) { Person(it.userId, nameFor(it.displayName, it.userId), it.avatarUrl) }
        }
        return people.distinctBy { it.userId }.sortedBy { it.name.lowercase() }
    }

    /** Fallback when the server has no Everyone room: the people you already chat with. */
    private suspend fun peopleFromChats(): List<Person> =
        synchronized(rooms) { rooms.toList() }.mapNotNull { room ->
            runCatching {
                val info = room.roomInfo()
                if (!info.isDirect) null else info.heroes.firstOrNull()?.takeIf { isPerson(it.userId) }?.let { Person(it.userId, nameFor(it.displayName, it.userId), it.avatarUrl) }
            }.getOrNull()
        }.distinctBy { it.userId }.sortedBy { it.name.lowercase() }

    override suspend fun searchPeople(term: String): List<Person> {
        if (term.trim().length < 2) return emptyList()
        return client.searchUsers(term.trim(), 30u).results
            .filter { isPerson(it.userId) }
            .map { Person(it.userId, nameFor(it.displayName, it.userId), it.avatarUrl) }
    }

    override suspend fun person(userId: String): Person {
        val p = runCatching { client.getProfile(userId) }.getOrNull()
        return Person(userId, nameFor(p?.displayName, userId), p?.avatarUrl)
    }

    // ---- Chats -------------------------------------------------------------------------------------------------

    override suspend fun openDirectChat(userId: String): String {
        client.getDmRoom(userId)?.let { return it.id() }
        return client.createRoom(
            CreateRoomParameters(
                name = null,
                isEncrypted = true,
                isDirect = true,
                visibility = RoomVisibility.Private,
                preset = RoomPreset.PRIVATE_CHAT,
                invite = listOf(userId),
            )
        )
    }

    override suspend fun createGroup(name: String, members: List<String>): String =
        client.createRoom(
            CreateRoomParameters(
                name = name.trim(),
                isEncrypted = true,
                isDirect = false,
                visibility = RoomVisibility.Private,
                preset = RoomPreset.PRIVATE_CHAT,
                invite = members,
            )
        )

    override suspend fun acceptInvite(roomId: String) {
        client.getRoom(roomId)?.join()
    }

    override suspend fun declineInvite(roomId: String, block: Boolean) {
        val room = client.getRoom(roomId) ?: return
        if (block) runCatching { room.inviter()?.userId }.getOrNull()?.let { client.ignoreUser(it) }
        room.leave()
    }

    override suspend fun leaveChat(roomId: String) {
        client.getRoom(roomId)?.leave()
    }

    override fun openTimeline(roomId: String): ChatTimeline {
        val room = client.getRoom(roomId) ?: error("Chat not found")
        return RustChatTimeline(room, myUserId)
    }

    // ---- Blocking ----------------------------------------------------------------------------------------------

    override suspend fun block(userId: String) = client.ignoreUser(userId)

    override suspend fun unblock(userId: String) = client.unignoreUser(userId)

    override suspend fun blocked(): List<Person> = client.ignoredUsers().map { person(it) }

    // ---- Media -------------------------------------------------------------------------------------------------

    override suspend fun thumbnail(mxcUrl: String, sizePx: Int): ByteArray? = runCatching {
        MediaSource.fromUrl(mxcUrl).use { client.getMediaThumbnail(it, sizePx.toULong(), sizePx.toULong(), false) }
    }.getOrNull()

    override suspend fun mediaThumbnail(mediaJson: String, sizePx: Int): ByteArray? = runCatching {
        MediaSource.fromJson(mediaJson).use { client.getMediaThumbnail(it, sizePx.toULong(), sizePx.toULong(), false) }
    }.getOrNull()

    override suspend fun downloadFile(mediaJson: String, name: String, mimetype: String, into: java.io.File) {
        into.parentFile?.mkdirs()
        MediaSource.fromJson(mediaJson).use { source ->
            client.getMediaFile(source, name, mimetype, false, into.parentFile?.path, null).use { handle ->
                if (!handle.persist(into.path)) java.io.File(handle.path()).copyTo(into, overwrite = true)
            }
        }
    }

    // ---- Trust -------------------------------------------------------------------------------------------------

    override suspend fun ensureIdentity() {
        val encryption = client.encryption()
        if (encryption.userIdentity(myUserId, true) != null) return
        // No signing keys yet (a token sign-up doesn't create them): make them, proving it's us with the password.
        val handle = encryption.resetIdentity() ?: return
        when (val auth = handle.authType()) {
            // The server asks for the password, within the sign-in session it started for this change.
            is CrossSigningResetAuthType.Uiaa -> handle.reset(
                AuthData.Password(AuthDataPasswordDetails(identifier = myUserId, password = callbacks.currentPassword(), session = auth.info.session))
            )
            else -> handle.cancel()
        }
    }

    override suspend fun isVerified(userId: String): Boolean? =
        runCatching { client.encryption().userIdentity(userId, true)?.isVerified() }.getOrNull()

    override suspend fun acceptNewIdentity(userId: String) {
        val identity = client.encryption().userIdentity(userId, true) ?: return
        if (identity.hasVerificationViolation()) identity.withdrawVerification() else identity.pin()
    }

    private val _verification = MutableStateFlow<VerifyStep>(VerifyStep.Idle)
    override val verification: StateFlow<VerifyStep> = _verification
    private var verifyName = ""
    private var verifier: SessionVerificationController? = null

    /** One controller per session; it reports progress through this delegate, for flows we start and ones we receive. */
    private suspend fun controller(): SessionVerificationController = verifier ?: client.getSessionVerificationController().also { c ->
        verifier = c
        c.setDelegate(object : SessionVerificationControllerDelegate {
            override fun didReceiveVerificationRequest(details: SessionVerificationRequestDetails) {
                verifyName = nameFor(details.senderProfile.displayName, details.senderProfile.userId)
                callScope.launch {
                    runCatching { c.acknowledgeVerificationRequest(details.senderProfile.userId, details.flowId) }
                    _verification.value = VerifyStep.Incoming(details.senderProfile.userId, verifyName)
                }
            }
            override fun didAcceptVerificationRequest() {
                // The other person said yes to our request: start comparing emoji.
                callScope.launch { runCatching { c.startSasVerification() }.onFailure { failed() } }
            }
            override fun didStartSasVerification() { _verification.value = VerifyStep.Waiting(verifyName) }
            override fun didReceiveVerificationData(data: SessionVerificationData) {
                _verification.value = when (data) {
                    is SessionVerificationData.Emojis -> VerifyStep.Emojis(verifyName, data.emojis.map { it.symbol() to it.description() })
                    else -> VerifyStep.Stopped("This kind of check isn't supported. Try again from PeerChat on both phones.")
                }
            }
            override fun didFinish() { _verification.value = VerifyStep.Done(verifyName) }
            override fun didCancel() { if (_verification.value !is VerifyStep.Done) _verification.value = VerifyStep.Stopped("The check was stopped. Nothing changed.") }
            override fun didFail() { failed() }
        })
    }

    private fun failed() { _verification.value = VerifyStep.Stopped("The check didn't finish. Nothing changed. You can try again.") }

    /** Listen for verification requests from others as soon as the session starts. */
    private fun watchVerification() { callScope.launch { runCatching { controller() } } }

    override suspend fun startVerification(userId: String, name: String) {
        verifyName = name
        _verification.value = VerifyStep.Waiting(name)
        runCatching { controller().requestUserVerification(userId) }.onFailure { failed() }
    }

    override suspend fun acceptVerification() {
        _verification.value = VerifyStep.Waiting(verifyName)
        runCatching { controller().acceptVerificationRequest() }.onFailure { failed() }
    }

    override suspend fun confirmEmojis(match: Boolean) {
        val c = controller()
        if (match) {
            _verification.value = VerifyStep.Confirmed(verifyName)
            runCatching { c.approveVerification() }.onFailure { failed() }
        } else {
            runCatching { c.declineVerification() }
            _verification.value = VerifyStep.Stopped("The emoji didn't match, so $verifyName was not verified. Don't trust messages that seem odd, and check again in person.")
        }
    }

    override suspend fun cancelVerification() {
        runCatching { controller().cancelVerification() }
        _verification.value = VerifyStep.Idle
    }

    override fun clearVerification() { _verification.value = VerifyStep.Idle }

    // ---- Calls -------------------------------------------------------------------------------------------------

    override suspend fun openCall(roomId: String, video: Boolean, join: Boolean, darkTheme: Boolean): CallWidget {
        val room = client.getRoom(roomId) ?: error("Chat not found")
        val direct = room.roomInfo().isDirect
        val intent = when {
            direct && join -> if (video) Intent.JOIN_EXISTING_DM else Intent.JOIN_EXISTING_DM_VOICE
            direct -> if (video) Intent.START_CALL_DM else Intent.START_CALL_DM_VOICE
            join -> Intent.JOIN_EXISTING
            else -> Intent.START_CALL
        }
        val settings = newVirtualElementCallWidget(
            VirtualElementCallWidgetProperties(
                elementCallUrl = Calls.EMBEDDED_URL,
                widgetId = java.util.UUID.randomUUID().toString(),
                // Each person's media is encrypted with their own key, shared only with the people in the call.
                encryption = EncryptionSystem.PerParticipantKeys,
            ),
            VirtualElementCallWidgetConfig(
                intent = intent,
                skipLobby = direct,
                header = HeaderStyle.NONE,
                hideHeader = true,
                preload = false,
                appPrompt = false,
                confineToRoom = true,
                hideScreensharing = true,
                controlledAudioDevices = false,
                // Ring the other phone in a private chat; just let a group know a call has started.
                sendNotificationType = if (join) null else if (direct) NotificationType.RING else NotificationType.NOTIFICATION,
            ),
        )
        val url = generateWebviewUrl(
            settings, room,
            ClientProperties(clientId = "social.peerthings.chat", languageTag = java.util.Locale.getDefault().toLanguageTag(), theme = if (darkTheme) "dark" else "light"),
        )
        val pair = makeWidgetDriver(settings)
        val deviceId = client.deviceId()
        val job = callScope.launch {
            runCatching {
                pair.driver.run(room, object : WidgetCapabilitiesProvider {
                    override suspend fun acquireCapabilities(capabilities: WidgetCapabilities): WidgetCapabilities =
                        getElementCallRequiredPermissions(myUserId, deviceId)
                })
            }
        }
        return object : CallWidget {
            override val url = url
            override fun send(message: String) = pair.handle.send(message)
            override suspend fun receive(): String? = pair.handle.recv()
            override fun close() { job.cancel() }
        }
    }

    private val callScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    // ---- Admin -------------------------------------------------------------------------------------------------
    // Only the invite part of Synapse's admin API is reachable from phones (see the Caddyfile that matrix-node's server/mx.py writes), and
    // Synapse itself refuses it to anyone who isn't a server admin.

    override suspend fun isAdmin(): Boolean = runCatching { http().get("$TOKENS?valid=true"); true }.getOrDefault(false)

    override suspend fun invites(): List<Invite> =
        invitesFrom(http().get(TOKENS), serverName).sortedBy { it.expiresAt ?: Long.MAX_VALUE }

    override suspend fun createInvite(days: Int): Invite {
        val reply = http().post("$TOKENS/new", buildJsonObject {
            put("uses_allowed", 1)
            put("expiry_time", System.currentTimeMillis() + days * 24L * 3600 * 1000)
        })
        return inviteFrom(reply, serverName) ?: error("The server didn't return an invite code")
    }

    override suspend fun cancelInvite(code: String) {
        http().delete("$TOKENS/${enc(code)}")
    }

    // ---- Privacy & security ------------------------------------------------------------------------------------

    override suspend fun devices(): List<Device> {
        val thisDevice = client.deviceId()
        val list = http().get("/_matrix/client/v3/devices")["devices"] as? JsonArray ?: return emptyList()
        return list.map { it.jsonObject }.map {
            val id = it["device_id"].str().orEmpty()
            Device(
                id = id,
                name = it["display_name"].str()?.takeIf { n -> n.isNotBlank() } ?: "Unnamed device",
                lastSeen = it["last_seen_ts"]?.jsonPrimitive?.longOrNull,
                isThisDevice = id == thisDevice,
            )
        }.sortedByDescending { it.isThisDevice }
    }

    override suspend fun removeDevice(deviceId: String) {
        InteractiveAuth(http(), userId = myUserId, password = callbacks.currentPassword())
            .post("/_matrix/client/v3/delete_devices", buildJsonObject { put("devices", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(deviceId)) }) })
    }

    override suspend fun safetyPhraseIsSet(): Boolean = client.encryption().recoveryState() == RecoveryState.ENABLED

    override suspend fun setSafetyPhrase(phrase: String) {
        val normalized = SafetyPhrase.normalize(phrase)
        val encryption = client.encryption()
        // A new phrase replaces the old one: this phone has the keys, so they're uploaded again under the new phrase.
        if (encryption.recoveryState() == RecoveryState.ENABLED) encryption.disableRecovery()
        // 1. Protect the encrypted-message keys with the phrase (Matrix secret storage + key backup).
        SecretStorageKey.newFromPassphrase(normalized).use { key ->
            encryption.enableRecovery(
                waitForBackupsToUpload = false,
                key = key,
                progressListener = object : EnableRecoveryProgressListener {
                    override fun onUpdate(status: EnableRecoveryProgress) = Unit
                },
            )
        }
        // 2. Make the account password the one derived from the phrase, so the phrase + safety card signs in.
        val newPassword = SafetyPhrase.loginPassword(normalized, myUserId)
        InteractiveAuth(http(), userId = myUserId, password = callbacks.currentPassword()).post(
            "/_matrix/client/v3/account/password",
            buildJsonObject { put("new_password", newPassword); put("logout_devices", false) },
        )
        callbacks.passwordChanged(newPassword)
    }

    override fun safetyCardLink(): String = PeerChatLink.card(serverName, myUserId)

    override suspend fun signOut() {
        runCatching { syncService?.stop() }
        runCatching { client.logout() }
        end()
    }

    override suspend fun deleteAccount() {
        runCatching { syncService?.stop() }
        client.deactivateAccount(callbacks.currentPassword(), true)
        end()
    }

    private fun end() {
        roomListHandle?.cancel()
        refreshJob?.cancel()
        scope.cancel()
        callbacks.ended()
    }

    companion object {
        const val EVERYONE_NAME = "Everyone"
        private const val TOKENS = "/_synapse/admin/v1/registration_tokens"

        /** Synapse's registration-token list as invites. */
        fun invitesFrom(reply: JsonObject, server: String): List<Invite> =
            (reply["registration_tokens"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { o -> inviteFrom(o, server) } }

        fun inviteFrom(o: JsonObject, server: String): Invite? {
            val code = o["token"].str() ?: return null
            return Invite(
                code = code,
                link = PeerChatLink.join(server, code),
                expiresAt = o["expiry_time"].str()?.toLongOrNull(),
                usesAllowed = o["uses_allowed"].str()?.toIntOrNull(),
                used = (o["completed"].str()?.toIntOrNull() ?: 0) + (o["pending"].str()?.toIntOrNull() ?: 0),
            )
        }

        /** The server's Everyone room (#everyone:server). It has no name of its own, so the SDK would make one up. */
        fun isEveryoneRoom(info: RoomInfo) = info.canonicalAlias?.substringBefore(':') == "#everyone"

        /** The name to show for a room. */
        fun nameOf(info: RoomInfo): String? {
            if (isEveryoneRoom(info)) return EVERYONE_NAME
            info.rawName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            // No name of its own: name it after the people in it, the way PeerChat shows their names.
            val names = info.heroes.filterNot { it.userId.startsWith("@system:") || it.userId.startsWith("@notices:") }
                .map { nameFor(it.displayName, it.userId) }
            return when (names.size) {
                0 -> info.displayName
                1 -> names[0]
                2 -> "${names[0]} and ${names[1]}"
                else -> names.take(2).joinToString(", ") + " and " + (if (names.size == 3) names[2] else "${names.size - 2} others")
            }
        }

        /**
         * The name to show for a person. A new account's starting name is its hidden username ("mary-smith-k3f9"),
         * which can linger in rooms it joined before choosing a name; show "Mary Smith" instead of that.
         */
        fun nameFor(displayName: String?, userId: String): String {
            val n = displayName?.trim().orEmpty()
            val local = userId.removePrefix("@").substringBefore(':')
            return if (n.isEmpty() || n == local || n == userId) localName(userId) else n
        }

        /** People in a room, not counting the server's own System account that created the Everyone room. */
        fun peopleCount(info: RoomInfo): Int {
            val system = if (isEveryoneRoom(info)) info.creators.orEmpty().count { it.startsWith("@system:") } else 0
            return (info.joinedMembersCount.toInt() - system).coerceAtLeast(0)
        }

        /** "@mary-smith-k3f9:server" -> "Mary Smith", used only when a person has no display name yet. */
        fun localName(userId: String): String =
            userId.removePrefix("@").substringBefore(':').substringBeforeLast('-')
                .split('-', '.', '_').filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                .ifBlank { "Member" }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }
}
