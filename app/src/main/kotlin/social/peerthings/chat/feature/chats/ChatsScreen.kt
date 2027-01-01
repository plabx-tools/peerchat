package social.peerthings.chat.feature.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import social.peerthings.chat.core.model.ChatSummary
import social.peerthings.chat.ui.components.Avatar
import social.peerthings.chat.ui.components.shortTime

@Composable
fun ChatsScreen(
    chats: List<ChatSummary>,
    onOpen: (ChatSummary) -> Unit,
    onAccept: (ChatSummary) -> Unit,
    onDecline: (ChatSummary) -> Unit,
    onFindPeople: () -> Unit,
    now: Long = System.currentTimeMillis(),
    /** This list is the Rooms tab (group chats), not the Chats tab (one-to-one chats). */
    rooms: Boolean = false,
) {
    if (chats.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Text(if (rooms) "No rooms yet" else "No chats yet", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (rooms) "A room is a chat with a group of people. Go to People and tap New group to make one."
                else "Find someone in People and tap Message to start a chat.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(onFindPeople, Modifier.heightIn(min = 56.dp)) { Text("Go to People", style = MaterialTheme.typography.labelLarge) }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(chats, key = { it.roomId }) { chat ->
            if (chat.isInvite) InviteRow(chat, onAccept, onDecline) else ChatRow(chat, onOpen, now)
            HorizontalDivider(Modifier.padding(start = 92.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun ChatRow(chat: ChatSummary, onOpen: (ChatSummary) -> Unit, now: Long) {
    val unread = chat.unread > 0
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(chat) }.heightIn(min = 84.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(chat.name, chat.avatarUrl, size = 58.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    chat.name, style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(
                    shortTime(chat.timestamp, now), style = MaterialTheme.typography.bodySmall,
                    color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    chat.lastMessage ?: if (chat.isDirect) "Say hello" else "${chat.memberCount} people",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (unread) {
                    Box(
                        Modifier.padding(start = 8.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (chat.unread > 99) "99+" else chat.unread.toString(), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}

@Composable
private fun InviteRow(chat: ChatSummary, onAccept: (ChatSummary) -> Unit, onDecline: (ChatSummary) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(chat.inviterName ?: chat.name, chat.avatarUrl, size = 52.dp)
                Spacer(Modifier.width(14.dp))
                Text(
                    if (chat.isDirect) "${chat.inviterName ?: chat.name} wants to chat" else "${chat.inviterName ?: "Someone"} added you to ${chat.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ onAccept(chat) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Accept", style = MaterialTheme.typography.labelLarge) }
                OutlinedButton({ onDecline(chat) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("No thanks", style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}
