package social.peerthings.chat.core.matrix

import kotlinx.coroutines.flow.StateFlow
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.core.model.ChatSummary
import social.peerthings.chat.core.model.Device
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

    // Admin
    suspend fun isAdmin(): Boolean
    /** Creates a single-use invite valid for [days] days and returns the peerchat://join link. */
    suspend fun createInvite(days: Int = 7): String

    // Privacy & security
    suspend fun devices(): List<Device>
    suspend fun removeDevice(deviceId: String)
    suspend fun safetyPhraseIsSet(): Boolean
    suspend fun setSafetyPhrase(phrase: String)
    fun safetyCardLink(): String
    suspend fun signOut()
    suspend fun deleteAccount()
}

/** The messages of one chat, kept up to date by the SDK. */
interface ChatTimeline {
    val items: StateFlow<List<ChatItem>>
    val name: StateFlow<String>
    suspend fun loadOlder()
    suspend fun sendText(text: String, replyToEventId: String?)
    suspend fun sendImage(bytes: ByteArray, width: Int, height: Int, replyToEventId: String?)
    suspend fun react(message: ChatItem.Message, key: String)
    suspend fun delete(message: ChatItem.Message)
    suspend fun markRead()
    fun close()
}
