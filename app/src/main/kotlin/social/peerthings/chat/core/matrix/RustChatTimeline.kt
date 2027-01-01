package social.peerthings.chat.core.matrix

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.matrix.rustcomponents.sdk.EmbeddedEventDetails
import org.matrix.rustcomponents.sdk.EncryptedMessage
import org.matrix.rustcomponents.sdk.IdentityStatusChange
import org.matrix.rustcomponents.sdk.IdentityStatusChangeListener
import uniffi.matrix_sdk_crypto.IdentityState
import uniffi.matrix_sdk_crypto.UtdCause
import org.matrix.rustcomponents.sdk.EventOrTransactionId
import org.matrix.rustcomponents.sdk.EventSendState
import org.matrix.rustcomponents.sdk.EventTimelineItem
import org.matrix.rustcomponents.sdk.FileInfo
import org.matrix.rustcomponents.sdk.ImageInfo
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.MsgLikeContent
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.ProfileDetails
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomInfo
import org.matrix.rustcomponents.sdk.RoomInfoListener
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
import uniffi.matrix_sdk_base.EncryptionState
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.core.model.Encryption
import social.peerthings.chat.core.model.IdentityWarning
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
    private val _encryption = MutableStateFlow(encryptionOf(runCatching { room.encryptionState() }.getOrNull()))
    override val encryption: StateFlow<Encryption> = _encryption

    private var timeline: Timeline? = null
    private var handle: TaskHandle? = null
    private var infoHandle: TaskHandle? = null
    private var identityHandle: TaskHandle? = null
    private val _identityWarnings = MutableStateFlow<List<IdentityWarning>>(emptyList())
    override val identityWarnings: StateFlow<List<IdentityWarning>> = _identityWarnings

    init {
        scope.launch {
            // Ask the server for the room's real state, then follow changes (someone turning encryption on).
            runCatching { _encryption.value = encryptionOf(room.latestEncryptionState()) }
            runCatching { room.roomInfo() }.getOrNull()?.let { info -> RustMatrixSession.nameOf(info)?.let { _name.value = it } }
            // Follow changes: someone turning encryption on, or the room's name changing (a person renaming themselves
            // changes the name of a chat that has no name of its own).
            infoHandle = room.subscribeToRoomInfoUpdates(object : RoomInfoListener {
                override fun call(roomInfo: RoomInfo) {
                    _encryption.value = encryptionOf(roomInfo.encryptionState)
                    RustMatrixSession.nameOf(roomInfo)?.let { _name.value = it }
                }
            })
            // People whose security key changed: shown as a warning in the chat until you accept or re-verify.
            identityHandle = runCatching {
                room.subscribeToIdentityStatusChanges(object : IdentityStatusChangeListener {
                    override fun call(identityStatusChange: List<IdentityStatusChange>) { scope.launch { onIdentityChanges(identityStatusChange) } }
                })
            }.getOrNull()
        }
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
            // Load everyone's current name and photo, so messages show the names people use now, not old ones.
            runCatching { t.fetchMembers() }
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

    /** Photos and files only go into encrypted chats, so they're never stored readable on the server. */
    private fun requireEncrypted() {
        if (_encryption.value != Encryption.On) error("This chat isn't encrypted. Turn on encryption to send photos and files.")
    }

    override suspend fun sendImage(bytes: ByteArray, width: Int, height: Int, replyToEventId: String?) {
        requireEncrypted()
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

    override suspend fun sendFile(path: String, mimetype: String, size: Long, replyToEventId: String?) {
        requireEncrypted()
        val t = timeline ?: return
        val params = UploadParameters(
            source = UploadSource.File(path),
            caption = null,
            formattedCaption = null,
            mentions = null,
            inReplyTo = replyToEventId,
        )
        t.sendFile(params, FileInfo(mimetype = mimetype, size = size.toULong(), thumbnailInfo = null, thumbnailSource = null)).join()
    }

    private suspend fun onIdentityChanges(changes: List<IdentityStatusChange>) {
        val byUser = _identityWarnings.value.associateBy { it.userId }.toMutableMap()
        for (c in changes) {
            when (c.changedTo) {
                IdentityState.PIN_VIOLATION, IdentityState.VERIFICATION_VIOLATION ->
                    byUser[c.userId] = IdentityWarning(c.userId, memberName(c.userId), c.changedTo == IdentityState.VERIFICATION_VIOLATION)
                else -> byUser.remove(c.userId)
            }
        }
        _identityWarnings.value = byUser.values.toList()
    }

    private suspend fun memberName(userId: String): String =
        RustMatrixSession.nameFor(runCatching { room.memberDisplayName(userId) }.getOrNull(), userId)

    /** Called after you accept someone's new key, so the warning goes away straight away. */
    override fun dismissIdentityWarning(userId: String) { _identityWarnings.value = _identityWarnings.value.filterNot { it.userId == userId } }

    override suspend fun turnOnEncryption() {
        room.enableEncryption()
        _encryption.value = Encryption.On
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
        infoHandle?.cancel()
        identityHandle?.cancel()
        scope.cancel()
    }
}

private fun encryptionOf(state: EncryptionState?): Encryption = when (state) {
    EncryptionState.ENCRYPTED -> Encryption.On
    EncryptionState.NOT_ENCRYPTED -> Encryption.Off
    else -> Encryption.Unknown
}

/** Turns SDK timeline content into PeerChat's plain models. */
internal object Mapping {

    fun name(profile: ProfileDetails, userId: String): String =
        RustMatrixSession.nameFor((profile as? ProfileDetails.Ready)?.displayName, userId)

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
            is MessageType.File -> MessageBody.File(
                t.content.filename, runCatching { t.content.source.toJson() }.getOrNull(), t.content.info?.mimetype, t.content.info?.size?.toLong(),
            )
            is MessageType.Video -> MessageBody.File(
                t.content.filename, runCatching { t.content.source.toJson() }.getOrNull(), t.content.info?.mimetype, t.content.info?.size?.toLong(),
            )
            is MessageType.Audio ->
                if (t.content.voice != null) MessageBody.Voice(t.content.info?.duration?.seconds?.toInt())
                else MessageBody.File(
                    t.content.filename, runCatching { t.content.source.toJson() }.getOrNull(), t.content.info?.mimetype, t.content.info?.size?.toLong(),
                )
            else -> MessageBody.Text(kind.content.body)
        }
        is MsgLikeKind.UnableToDecrypt -> when ((kind.msg as? EncryptedMessage.MegolmV1AesSha2)?.cause) {
            UtdCause.UNSIGNED_DEVICE, UtdCause.UNKNOWN_DEVICE, UtdCause.VERIFICATION_VIOLATION -> MessageBody.Untrusted
            else -> MessageBody.Waiting
        }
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
        val who = RustMatrixSession.nameFor(c.userDisplayName, c.userId)
        return when (c.change?.name) {
            "JOINED", "INVITATION_ACCEPTED" -> "$who joined"
            "LEFT" -> "$who left"
            "INVITED" -> "$who was invited"
            "KICKED", "KICKED_AND_BANNED", "BANNED" -> "$who was removed"
            else -> null
        }
    }
}
