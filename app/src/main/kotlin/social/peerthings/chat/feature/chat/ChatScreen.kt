package social.peerthings.chat.feature.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.core.model.Encryption
import social.peerthings.chat.core.model.MessageBody
import social.peerthings.chat.core.model.SendStatus
import social.peerthings.chat.core.model.preview
import social.peerthings.chat.ui.components.Avatar
import social.peerthings.chat.ui.components.LocalImages
import social.peerthings.chat.ui.components.PeerTopBar
import social.peerthings.chat.ui.components.clockTime
import social.peerthings.chat.ui.components.dayLabel

val QuickReactions = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

data class ChatScreenState(
    val name: String,
    val avatarUrl: String?,
    val isGroup: Boolean,
    val items: List<ChatItem>,
    val draft: String = "",
    val replyTo: ChatItem.Message? = null,
    val encryption: Encryption = Encryption.On,
    /** A call is going on in this chat. */
    val callActive: Boolean = false,
    /** ...and this account is already in it (perhaps on another phone). */
    val inCall: Boolean = false,
    /** People in this chat whose security key changed. */
    val identityWarnings: List<social.peerthings.chat.core.model.IdentityWarning> = emptyList(),
)

interface ChatActions {
    fun back()
    fun draft(text: String)
    fun send()
    fun pickPhoto()
    fun pickFile()
    fun openFile(message: ChatItem.Message)
    fun turnOnEncryption()
    fun call(video: Boolean)
    fun joinCall()
    fun acceptIdentity(userId: String)
    fun verifyPerson(userId: String)
    fun reply(message: ChatItem.Message?)
    fun react(message: ChatItem.Message, key: String)
    fun copy(message: ChatItem.Message)
    fun delete(message: ChatItem.Message)
    fun loadOlder()
    fun openInfo()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(state: ChatScreenState, actions: ChatActions, now: Long = System.currentTimeMillis()) {
    var menuFor by remember { mutableStateOf<ChatItem.Message?>(null) }
    var attachOpen by remember { mutableStateOf(false) }
    var askEncrypt by remember { mutableStateOf(false) }
    val encrypted = state.encryption == Encryption.On
    val list = rememberLazyListState()
    // Newest message at the bottom: the list is reversed.
    val reversed = remember(state.items) { state.items.asReversed() }

    LaunchedEffect(list, reversed.size) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (reversed.isNotEmpty() && last >= reversed.size - 3) actions.loadOlder()
        }
    }

    Scaffold(
        topBar = {
            Column {
                PeerTopBar(state.name, onBack = actions::back, actions = {
                    // Calls, like photos and files, only happen in encrypted chats.
                    IconButton({ if (encrypted) actions.call(false) else askEncrypt = true }) { Icon(Icons.Filled.Call, contentDescription = "Voice call", modifier = Modifier.size(26.dp)) }
                    IconButton({ if (encrypted) actions.call(true) else askEncrypt = true }) { Icon(Icons.Filled.Videocam, contentDescription = "Video call", modifier = Modifier.size(28.dp)) }
                    IconButton(actions::openInfo) { Avatar(state.name, state.avatarUrl, size = 38.dp) }
                })
                if (state.callActive && !state.inCall) CallBanner(state.isGroup, onJoin = actions::joinCall)
                state.identityWarnings.forEach { w -> IdentityBanner(w, onAccept = { actions.acceptIdentity(w.userId) }, onVerify = { actions.verifyPerson(w.userId) }) }
            }
        },
        bottomBar = { Composer(state, actions, onAttach = { if (encrypted) attachOpen = true else askEncrypt = true }) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = list,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Shown just above the composer (the list is reversed), so it's always in view.
            if (state.encryption == Encryption.Off) item(key = "not-encrypted") { NotEncryptedBanner(onTurnOn = { askEncrypt = true }) }
            items(reversed, key = { it.key }) { item ->
                when (item) {
                    is ChatItem.Day -> DayChip(dayLabel(item.timestamp, now))
                    is ChatItem.System -> SystemLine(item.text)
                    is ChatItem.Message -> Bubble(item, state.isGroup, onLongPress = { menuFor = item }, onReact = { k -> actions.react(item, k) }, onOpen = { actions.openFile(item) })
                }
            }
            // Only claim encryption when the room really is encrypted.
            if (encrypted) item(key = "encrypted-note") { EncryptedNote() }
        }
    }

    if (attachOpen) {
        ModalBottomSheet(onDismissRequest = { attachOpen = false }) {
            SheetRow("Photo", Icons.Filled.Photo) { attachOpen = false; actions.pickPhoto() }
            SheetRow("File", Icons.Filled.Description) { attachOpen = false; actions.pickFile() }
            Text(
                "Photos and files are encrypted on your phone before they're sent.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Spacer(Modifier.navigationBarsPadding().heightIn(min = 12.dp))
        }
    }

    if (askEncrypt) {
        AlertDialog(
            onDismissRequest = { askEncrypt = false },
            icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            title = { Text("Turn on encryption?") },
            text = { Text("This chat isn't end-to-end encrypted. Turn it on so only the people in this chat can read messages, see photos and files, and join calls. Once it's on, it can't be turned off.") },
            confirmButton = { Button({ askEncrypt = false; actions.turnOnEncryption() }) { Text("Turn on") } },
            dismissButton = { TextButton({ askEncrypt = false }) { Text("Not now") } },
        )
    }

    menuFor?.let { m ->
        ModalBottomSheet(onDismissRequest = { menuFor = null }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                QuickReactions.forEach { r ->
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                            .combinedClickable(onClick = { actions.react(m, r); menuFor = null }),
                        contentAlignment = Alignment.Center,
                    ) { Text(r, style = MaterialTheme.typography.titleLarge) }
                }
            }
            if (m.canReply) SheetRow("Reply", Icons.AutoMirrored.Filled.Reply) { actions.reply(m); menuFor = null }
            if (m.body is MessageBody.Text) SheetRow("Copy text", Icons.Filled.ContentCopy) { actions.copy(m); menuFor = null }
            if (m.isMine && m.body != MessageBody.Deleted) SheetRow("Delete for everyone", Icons.Filled.Delete) { actions.delete(m); menuFor = null }
            Spacer(Modifier.navigationBarsPadding().heightIn(min = 12.dp))
        }
    }
}

@Composable
private fun SheetRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.combinedClickable(onClick = onClick).heightIn(min = 60.dp),
    ) { Text(text, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun DayChip(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp))
        }
    }
}

@Composable
private fun SystemLine(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    )
}

@Composable
private fun EncryptedNote() {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text("Messages are end-to-end encrypted", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun IdentityBanner(w: social.peerthings.chat.core.model.IdentityWarning, onAccept: () -> Unit, onVerify: () -> Unit) {
    val first = w.name.substringBefore(' ')
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 4.dp)) {
            Text(
                if (w.wasVerified) "$first was verified, but their security key has changed. New messages won't be shared with them until you check."
                else "$first's security key changed. That happens when someone resets their account, or if someone is trying to listen in.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(Modifier.align(Alignment.End)) {
                TextButton(onAccept) { Text(if (w.wasVerified) "Stop trusting the old key" else "OK") }
                TextButton(onVerify) { Text("Verify $first") }
            }
        }
    }
}

@Composable
private fun CallBanner(isGroup: Boolean, onJoin: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Call, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(if (isGroup) "A call is going on" else "Call in progress", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Button(onJoin) { Text("Join") }
        }
    }
}

@Composable
private fun NotEncryptedBanner(onTurnOn: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LockOpen, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("This chat is not encrypted", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            TextButton(onTurnOn) { Text("Turn on") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(m: ChatItem.Message, isGroup: Boolean, onLongPress: () -> Unit, onReact: (String) -> Unit, onOpen: () -> Unit = {}) {
    val mine = m.isMine
    val bg = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (!mine && isGroup) { Avatar(m.senderName, m.senderAvatarUrl, size = 34.dp); Spacer(Modifier.width(8.dp)) }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 300.dp)) {
            Surface(
                color = bg, contentColor = fg,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (mine) 20.dp else 6.dp, bottomEnd = if (mine) 6.dp else 20.dp),
                modifier = Modifier.combinedClickable(onClick = { if (m.body is MessageBody.File) onOpen() }, onLongClick = onLongPress),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                    if (!mine && isGroup) Text(m.senderName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    m.replyTo?.let { r ->
                        Surface(color = fg.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                if (r.senderName.isNotBlank()) Text(r.senderName, style = MaterialTheme.typography.labelMedium)
                                Text(r.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            }
                        }
                    }
                    MessageContent(m.body)
                    Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                        if (m.isEdited) Text("edited · ", style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.7f))
                        Text(clockTime(m.timestamp), style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.7f))
                        when (m.status) {
                            SendStatus.Sending -> Icon(Icons.Filled.Schedule, "Sending", Modifier.padding(start = 4.dp).size(14.dp), tint = fg.copy(alpha = 0.7f))
                            SendStatus.Failed -> Icon(Icons.Filled.ErrorOutline, "Not sent", Modifier.padding(start = 4.dp).size(16.dp), tint = MaterialTheme.colorScheme.error)
                            SendStatus.Sent -> Unit
                        }
                    }
                }
            }
            if (m.reactions.isNotEmpty()) {
                Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    m.reactions.forEach { r ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (r.mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.combinedClickable(onClick = { onReact(r.key) }),
                        ) {
                            Text("${r.key} ${r.count}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageContent(body: MessageBody) {
    when (body) {
        is MessageBody.Text -> Text(body.text, style = MaterialTheme.typography.bodyLarge)
        is MessageBody.Image -> {
            PhotoThumb(body)
            body.caption?.takeIf { it.isNotBlank() && !it.endsWith(".jpg") }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
        is MessageBody.File -> FileChip(body)
        MessageBody.Waiting -> Text(
            "Waiting for this message. It will appear when the sender's phone is online.",
            style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic,
        )
        MessageBody.Untrusted -> Text(
            "Hidden: sent from a device its owner hasn't confirmed. It could be someone else using their account.",
            style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic,
        )
        MessageBody.Deleted -> Text("Message deleted", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
        else -> Text(body.preview(), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun FileChip(body: MessageBody.File) {
    Row(Modifier.padding(vertical = 4.dp).widthIn(min = 180.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(LocalContentColorSafe().copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(body.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
            Text(listOfNotNull(fileKind(body), body.size?.let(::fileSize), "tap to open").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = LocalContentColorSafe().copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun LocalContentColorSafe() = androidx.compose.material3.LocalContentColor.current

private fun fileKind(body: MessageBody.File): String? =
    body.name.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 5 }?.uppercase()

/** "820 KB", "3.4 MB". */
fun fileSize(bytes: Long): String = when {
    bytes < 1_000 -> "$bytes bytes"
    bytes < 1_000_000 -> "${bytes / 1_000} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
}

@Composable
private fun PhotoThumb(body: MessageBody.Image) {
    val images = LocalImages.current
    var bitmap by remember(body.mediaJson) { mutableStateOf<ImageBitmap?>(body.mediaJson?.let { images.cached(it, 720) }) }
    LaunchedEffect(body.mediaJson) { if (bitmap == null && body.mediaJson != null) bitmap = images.media(body.mediaJson, 720) }
    val ratio = if ((body.width ?: 0) > 0 && (body.height ?: 0) > 0) body.width!!.toFloat() / body.height!! else 4f / 3f
    Box(
        Modifier.padding(vertical = 4.dp).width(240.dp).aspectRatio(ratio.coerceIn(0.7f, 1.8f))
            .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) Image(b, "Photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Filled.Photo, "Photo", modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Composer(state: ChatScreenState, actions: ChatActions, onAttach: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 2.dp) {
        Column(Modifier.navigationBarsPadding().imePadding()) {
            state.replyTo?.let { r ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Replying to ${if (r.isMine) "yourself" else r.senderName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(r.body.preview(), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                    IconButton({ actions.reply(null) }) { Icon(Icons.Filled.Close, contentDescription = "Cancel reply") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onAttach, Modifier.size(56.dp)) { Icon(Icons.Filled.AttachFile, contentDescription = "Send a photo or file", modifier = Modifier.size(28.dp)) }
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = actions::draft,
                    placeholder = { Text("Message", style = MaterialTheme.typography.bodyLarge) },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    maxLines = 5,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(actions::send, Modifier.size(56.dp), enabled = state.draft.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}
