package social.peerthings.chat.core.model

/** One row in the chat list. */
data class ChatSummary(
    val roomId: String,
    val name: String,
    val avatarUrl: String?,
    val lastMessage: String?,
    val timestamp: Long?,
    val unread: Int,
    val isDirect: Boolean,
    val isInvite: Boolean,
    val inviterName: String? = null,
    val memberCount: Int = 0,
    /** Someone is in a call in this chat right now. */
    val callActive: Boolean = false,
    /** This phone's account is one of the people in that call. */
    val inCall: Boolean = false,
)

/** A person on the server. The Matrix ID is kept for the app's use and never shown. */
data class Person(
    val userId: String,
    val name: String,
    val avatarUrl: String?,
)

data class MyProfile(
    val userId: String,
    val name: String,
    val avatarUrl: String?,
)

/** An invite (a Synapse registration token) that one new person can use to join. */
data class Invite(
    val code: String,
    val link: String,
    val expiresAt: Long?,
    val usesAllowed: Int?,
    val used: Int,
) {
    /** Still usable: not used up and not expired. */
    fun isOpen(now: Long = System.currentTimeMillis()) =
        (usesAllowed == null || used < usesAllowed) && (expiresAt == null || expiresAt > now)
}

data class Device(
    val id: String,
    val name: String,
    val lastSeen: Long?,
    val isThisDevice: Boolean,
)

/** Something shown in a chat: a message, a day divider, or a short system line ("Mary joined"). */
sealed interface ChatItem {
    val key: String

    data class Day(override val key: String, val timestamp: Long) : ChatItem

    data class System(override val key: String, val text: String) : ChatItem

    data class Message(
        override val key: String,
        val eventId: String?,
        val senderId: String,
        val senderName: String,
        val senderAvatarUrl: String?,
        val isMine: Boolean,
        val timestamp: Long,
        val body: MessageBody,
        val reactions: List<Reaction> = emptyList(),
        val replyTo: ReplyPreview? = null,
        val status: SendStatus = SendStatus.Sent,
        val canReply: Boolean = true,
        val isEdited: Boolean = false,
        /** The SDK's handle for this message, used to react, delete or retry. */
        val handle: Any? = null,
    ) : ChatItem
}

sealed interface MessageBody {
    data class Text(val text: String) : MessageBody
    data class Image(val caption: String?, val mediaJson: String?, val width: Int?, val height: Int?) : MessageBody
    /** A document or other file. [mediaJson] is the SDK's media source (encrypted in encrypted chats). */
    data class File(val name: String, val mediaJson: String? = null, val mimetype: String? = null, val size: Long? = null) : MessageBody
    data class Voice(val seconds: Int?) : MessageBody
    /** An encrypted message whose key hasn't arrived yet. */
    data object Waiting : MessageBody
    /** Sent from a device its owner hasn't signed, so it isn't shown. */
    data object Untrusted : MessageBody
    data object Deleted : MessageBody
    data object Unsupported : MessageBody
}

/** Whether a chat is end-to-end encrypted. Unknown until the app has checked the room's state. */
enum class Encryption { On, Off, Unknown }

/** Someone in a chat whose security key changed since this phone first saw it. */
data class IdentityWarning(val userId: String, val name: String, val wasVerified: Boolean)

/** Where an emoji verification is up to. */
sealed interface VerifyStep {
    data object Idle : VerifyStep
    /** Someone asked to verify with you. */
    data class Incoming(val userId: String, val name: String) : VerifyStep
    data class Waiting(val name: String) : VerifyStep
    data class Emojis(val name: String, val emojis: List<Pair<String, String>>) : VerifyStep
    data class Confirmed(val name: String) : VerifyStep
    data class Done(val name: String) : VerifyStep
    data class Stopped(val message: String) : VerifyStep
}

data class Reaction(val key: String, val count: Int, val mine: Boolean)

data class ReplyPreview(val senderName: String, val text: String)

enum class SendStatus { Sent, Sending, Failed }

/** A short preview line for a message, used in the chat list and in replies. */
fun MessageBody.preview(): String = when (this) {
    is MessageBody.Text -> text
    is MessageBody.Image -> caption?.takeIf { it.isNotBlank() } ?: "Photo"
    is MessageBody.File -> "File: $name"
    is MessageBody.Voice -> "Voice message"
    MessageBody.Waiting -> "Waiting for this message"
    MessageBody.Untrusted -> "Hidden: sent from an unconfirmed device"
    MessageBody.Deleted -> "Message deleted"
    MessageBody.Unsupported -> "Message"
}
