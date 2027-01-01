package social.peerthings.chat.core.matrix

import kotlinx.coroutines.flow.StateFlow
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.core.model.ChatSummary
import social.peerthings.chat.core.model.Device
import social.peerthings.chat.core.model.Invite
import social.peerthings.chat.core.model.Encryption
import social.peerthings.chat.core.model.IdentityWarning
import social.peerthings.chat.core.model.VerifyStep
import social.peerthings.chat.core.model.MyProfile
import social.peerthings.chat.core.model.Person

/** A signed-in account. Screens only talk to this, so they can be shown with fake data in previews and tests. */
interface MatrixSession {
    val myUserId: String
    val serverName: String
    val chats: StateFlow<List<ChatSummary>>
    val profile: StateFlow<MyProfile>

    suspend fun start()
    suspend fun stop()

    // Profile
    suspend fun setDisplayName(name: String)
    suspend fun setAvatar(jpeg: ByteArray)

    // People
    /** Everyone on the server: the members of the server's Everyone room. */
    suspend fun everyone(): List<Person>
    suspend fun searchPeople(term: String): List<Person>
    suspend fun person(userId: String): Person

    // Chats
    /** Opens the private chat with this person, creating it (encrypted) if needed. Returns the room ID. */
    suspend fun openDirectChat(userId: String): String
    suspend fun createGroup(name: String, members: List<String>): String
    suspend fun acceptInvite(roomId: String)
    suspend fun declineInvite(roomId: String, block: Boolean)
    suspend fun leaveChat(roomId: String)
    fun openTimeline(roomId: String): ChatTimeline

    // Blocking
    suspend fun block(userId: String)
    suspend fun unblock(userId: String)
    suspend fun blocked(): List<Person>

    // Media
    /** A small version of an image from the server (avatars use mxc:// URLs). */
    suspend fun thumbnail(mxcUrl: String, sizePx: Int): ByteArray?
    suspend fun mediaThumbnail(mediaJson: String, sizePx: Int): ByteArray?
    /** Downloads a file (decrypting it on the phone if the chat is encrypted) and saves it as [into]. */
    suspend fun downloadFile(mediaJson: String, name: String, mimetype: String, into: java.io.File)

    // Calls
    /**
     * Prepares a call in this chat with Element Call, which runs from inside the app. Returns the page to load and the
     * channel between that page and the SDK. [join] joins a call that's already going; otherwise a new one starts.
     */
    suspend fun openCall(roomId: String, video: Boolean, join: Boolean, darkTheme: Boolean): CallWidget

    // Trust
    /** Makes sure this account has signing keys (cross-signing). Called once at sign-up. */
    suspend fun ensureIdentity()
    /** True if you've verified this person with emoji, false if not, null if they have no security key yet. */
    suspend fun isVerified(userId: String): Boolean?
    /** Accepts someone's new security key after it changed (or withdraws an old verification). */
    suspend fun acceptNewIdentity(userId: String)
    /** The current emoji verification, if any, started by you or by someone else. */
    val verification: StateFlow<VerifyStep>
    suspend fun startVerification(userId: String, name: String)
    suspend fun acceptVerification()
    /** [match] is the answer to "do the emoji match?". */
    suspend fun confirmEmojis(match: Boolean)
    suspend fun cancelVerification()
    fun clearVerification()

    // Admin (server admins only; set in matrix-panel's Users page)
    /** True when this account is a server admin and the server lets the app manage invites. */
    suspend fun isAdmin(): Boolean
    /** Every invite on the server, used and expired ones too (filter with [Invite.isOpen]). */
    suspend fun invites(): List<Invite>
    /** Makes a single-use invite that expires after [days] days. */
    suspend fun createInvite(days: Int): Invite
    suspend fun cancelInvite(code: String)

    // Privacy & security
    suspend fun devices(): List<Device>
    suspend fun removeDevice(deviceId: String)
    suspend fun safetyPhraseIsSet(): Boolean
    suspend fun setSafetyPhrase(phrase: String)
    fun safetyCardLink(): String
    suspend fun signOut()
    suspend fun deleteAccount()
}

/** A running call page. Messages are Matrix widget API JSON, passed between the page and the SDK unchanged. */
interface CallWidget {
    val url: String
    /** From the page to the SDK. */
    fun send(message: String): Boolean
    /** The next message from the SDK to the page, or null when the call is over. */
    suspend fun receive(): String?
    fun close()
}

/** The messages of one chat, kept up to date by the SDK. */
interface ChatTimeline {
    val items: StateFlow<List<ChatItem>>
    val name: StateFlow<String>
    val encryption: StateFlow<Encryption>
    /** People in this chat whose security key changed. */
    val identityWarnings: StateFlow<List<IdentityWarning>>
    fun dismissIdentityWarning(userId: String)
    suspend fun loadOlder()
    suspend fun sendText(text: String, replyToEventId: String?)
    suspend fun sendImage(bytes: ByteArray, width: Int, height: Int, replyToEventId: String?)
    /** Sends the file at [path]; its file name is the name people see. The SDK encrypts it before upload. */
    suspend fun sendFile(path: String, mimetype: String, size: Long, replyToEventId: String?)
    /** Turns on end-to-end encryption for this chat. It can never be turned off again. */
    suspend fun turnOnEncryption()
    suspend fun react(message: ChatItem.Message, key: String)
    suspend fun delete(message: ChatItem.Message)
    suspend fun markRead()
    fun close()
}
