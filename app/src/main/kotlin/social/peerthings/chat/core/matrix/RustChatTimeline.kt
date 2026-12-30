package social.peerthings.chat.core.matrix

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.matrix.rustcomponents.sdk.EmbeddedEventDetails
import org.matrix.rustcomponents.sdk.EventOrTransactionId
import org.matrix.rustcomponents.sdk.EventSendState
import org.matrix.rustcomponents.sdk.EventTimelineItem
import org.matrix.rustcomponents.sdk.ImageInfo
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.MsgLikeContent
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.ProfileDetails
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.TaskHandle
import org.matrix.rustcomponents.sdk.Timeline
import org.matrix.rustcomponents.sdk.TimelineDiff
import org.matrix.rustcomponents.sdk.TimelineItem
import org.matrix.rustcomponents.sdk.TimelineItemContent
import org.matrix.rustcomponents.sdk.TimelineListener
import org.matrix.rustcomponents.sdk.UploadParameters
import org.matrix.rustcomponents.sdk.UploadSource
import org.matrix.rustcomponents.sdk.VirtualTimelineItem
import org.matrix.rustcomponents.sdk.messageEventContentFromMarkdown
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.core.model.MessageBody
import social.peerthings.chat.core.model.Reaction
import social.peerthings.chat.core.model.ReplyPreview
import social.peerthings.chat.core.model.SendStatus
import social.peerthings.chat.core.model.preview

/** One chat's messages. The SDK sends changes as a list of diffs; we mirror them in [items]. */
class RustChatTimeline(private val room: Room, private val myUserId: String) : ChatTimeline {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mapped = mutableListOf<ChatItem?>()
    private val _items = MutableStateFlow<List<ChatItem>>(emptyList())
    override val items: StateFlow<List<ChatItem>> = _items
    private val _name = MutableStateFlow(room.displayName() ?: "Chat")
    override val name: StateFlow<String> = _name

    private var timeline: Timeline? = null
    private var handle: TaskHandle? = null

    init {
        scope.launch {
            val t = room.timeline()
            timeline = t
            handle = t.addListener(object : TimelineListener {
                override fun onUpdate(diff: List<TimelineDiff>) {
                    synchronized(mapped) { diff.forEach { apply(it) } }
                    _items.value = synchronized(mapped) { mapped.filterNotNull() }
                }
            })
            runCatching { t.paginateBackwards(40u) }
        }
    }

    private fun apply(d: TimelineDiff) {
        when (d) {
            is TimelineDiff.Append -> mapped.addAll(d.values.map(::map))
            is TimelineDiff.Clear -> mapped.clear()
            is TimelineDiff.PushFront -> mapped.add(0, map(d.value))
            is TimelineDiff.PushBack -> mapped.add(map(d.value))
            is TimelineDiff.PopFront -> if (mapped.isNotEmpty()) mapped.removeAt(0)
            is TimelineDiff.PopBack -> if (mapped.isNotEmpty()) mapped.removeAt(mapped.lastIndex)
            is TimelineDiff.Insert -> mapped.add(d.index.toInt().coerceAtMost(mapped.size), map(d.value))
            is TimelineDiff.Set -> if (d.index.toInt() in mapped.indices) mapped[d.index.toInt()] = map(d.value)
            is TimelineDiff.Remove -> if (d.index.toInt() in mapped.indices) mapped.removeAt(d.index.toInt())
            is TimelineDiff.Truncate -> while (mapped.size > d.length.toInt()) mapped.removeAt(mapped.lastIndex)
            is TimelineDiff.Reset -> { mapped.clear(); mapped.addAll(d.values.map(::map)) }
        }
    }

    private fun map(item: TimelineItem): ChatItem? = runCatching {
        val key = item.uniqueId().id
        item.asVirtual()?.let { v ->
            return@runCatching when (v) {
                is VirtualTimelineItem.DateDivider -> ChatItem.Day(key, v.ts.toLong())
                else -> null
            }
        }
        val e = item.asEvent() ?: return@runCatching null
        when (val c = e.content) {
            is TimelineItemContent.MsgLike -> Mapping.message(key, e, c.content, myUserId)
            is TimelineItemContent.RoomMembership -> Mapping.membership(c)?.let { ChatItem.System(key, it) }
            else -> null
        }
    }.getOrNull()

    override suspend fun loadOlder() {
        runCatching { timeline?.paginateBackwards(40u) }
    }

    override suspend fun sendText(text: String, replyToEventId: String?) {
        val t = timeline ?: return
        val content = messageEventContentFromMarkdown(text.trim())
        if (replyToEventId != null) t.sendReply(content, replyToEventId) else t.send(content)
    }

    override suspend fun sendImage(bytes: ByteArray, width: Int, height: Int, replyToEventId: String?) {
        val t = timeline ?: return
        val params = UploadParameters(
            source = UploadSource.Data(bytes, "photo.jpg"),
            caption = null,
            formattedCaption = null,
            mentions = null,
            inReplyTo = replyToEventId,
        )
        val info = ImageInfo(
            height = height.toULong(), width = width.toULong(), mimetype = "image/jpeg", size = bytes.size.toULong(),
            thumbnailInfo = null, thumbnailSource = null, blurhash = null, isAnimated = false,
        )
        t.sendImage(params, null, info).join()
    }

    override suspend fun react(message: ChatItem.Message, key: String) {
        val id = message.handle as? EventOrTransactionId ?: return
        timeline?.toggleReaction(id, key)
    }

    override suspend fun delete(message: ChatItem.Message) {
        val id = message.handle as? EventOrTransactionId ?: return
        timeline?.redactEvent(id, null)
    }

    override suspend fun markRead() {
        runCatching { timeline?.markAsRead(ReceiptType.READ) }
    }

    override fun close() {
        handle?.cancel()
        scope.cancel()
    }
}

/** Turns SDK timeline content into PeerChat's plain models. */
internal object Mapping {

    fun name(profile: ProfileDetails, userId: String): String =
        (profile as? ProfileDetails.Ready)?.displayName?.takeIf { it.isNotBlank() } ?: RustMatrixSession.localName(userId)

    fun message(key: String, e: EventTimelineItem, content: MsgLikeContent, me: String): ChatItem.Message {
        val sender = name(e.senderProfile, e.sender)
        val kind = content.kind
        val body = body(kind, sender)
        val reply = content.inReplyTo?.let { r ->
            when (val ev = r.event()) {
                is EmbeddedEventDetails.Ready -> ReplyPreview(name(ev.senderProfile, ev.sender), previewOf(ev.content) ?: "Message")
                else -> ReplyPreview("", "Earlier message")
            }
        }
        return ChatItem.Message(
            key = key,
            eventId = (e.eventOrTransactionId as? EventOrTransactionId.EventId)?.eventId,
            senderId = e.sender,
            senderName = sender,
            senderAvatarUrl = (e.senderProfile as? ProfileDetails.Ready)?.avatarUrl,
            isMine = e.isOwn || e.sender == me,
            timestamp = e.timestamp.toLong(),
            body = body,
            reactions = e.reactions.map { r -> Reaction(r.key, r.senders.size, r.senders.any { it.senderId == me }) },
            replyTo = reply,
            status = when (e.localSendState) {
                null, is EventSendState.Sent -> SendStatus.Sent
                is EventSendState.NotSentYet -> SendStatus.Sending
                is EventSendState.SendingFailed -> SendStatus.Failed
            },
            canReply = e.canBeRepliedTo,
            isEdited = (kind as? MsgLikeKind.Message)?.content?.isEdited == true,
            handle = e.eventOrTransactionId,
        )
    }

    fun body(kind: MsgLikeKind, sender: String): MessageBody = when (kind) {
        is MsgLikeKind.Message -> when (val t = kind.content.msgType) {
            is MessageType.Text -> MessageBody.Text(t.content.body)
            is MessageType.Notice -> MessageBody.Text(t.content.body)
            is MessageType.Emote -> MessageBody.Text("$sender ${t.content.body}")
            is MessageType.Image -> MessageBody.Image(
                caption = t.content.caption,
                mediaJson = runCatching { t.content.source.toJson() }.getOrNull(),
                width = t.content.info?.width?.toInt(),
                height = t.content.info?.height?.toInt(),
            )
            is MessageType.File -> MessageBody.File(t.content.filename)
            is MessageType.Audio ->
                if (t.content.voice != null) MessageBody.Voice(t.content.info?.duration?.seconds?.toInt())
                else MessageBody.File(t.content.filename)
            else -> MessageBody.Text(kind.content.body)
        }
        is MsgLikeKind.UnableToDecrypt -> MessageBody.Waiting
        is MsgLikeKind.Redacted -> MessageBody.Deleted
        is MsgLikeKind.Sticker -> MessageBody.Text("Sticker")
        else -> MessageBody.Unsupported
    }

    /** A one-line preview of any timeline content, or null for things that aren't messages. */
    fun previewOf(content: TimelineItemContent): String? = when (content) {
        is TimelineItemContent.MsgLike -> body(content.content.kind, "").preview()
        else -> null
    }

    fun membership(c: TimelineItemContent.RoomMembership): String? {
        val who = c.userDisplayName?.takeIf { it.isNotBlank() } ?: RustMatrixSession.localName(c.userId)
        return when (c.change?.name) {
            "JOINED", "INVITATION_ACCEPTED" -> "$who joined"
            "LEFT" -> "$who left"
            "INVITED" -> "$who was invited"
            "KICKED", "KICKED_AND_BANNED", "BANNED" -> "$who was removed"
            else -> null
        }
    }
}
