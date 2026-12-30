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
    data class File(val name: String) : MessageBody
    data class Voice(val seconds: Int?) : MessageBody
    /** An encrypted message whose key hasn't arrived yet. */
    data object Waiting : MessageBody
    data object Deleted : MessageBody
    data object Unsupported : MessageBody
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
    MessageBody.Deleted -> "Message deleted"
    MessageBody.Unsupported -> "Message"
}
