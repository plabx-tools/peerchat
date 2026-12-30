package social.peerthings.chat.feature.people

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import social.peerthings.chat.core.model.Person
import social.peerthings.chat.ui.components.Avatar
import social.peerthings.chat.ui.components.BigButton
import social.peerthings.chat.ui.components.ErrorText
import social.peerthings.chat.ui.components.CodeText
import social.peerthings.chat.ui.components.QrCode
import social.peerthings.chat.ui.components.SimpleScreen

data class PeopleState(
    val everyone: List<Person> = emptyList(),
    val query: String = "",
    val results: List<Person> = emptyList(),
    val loading: Boolean = true,
    val isAdmin: Boolean = false,
)

@Composable
fun PeopleScreen(
    state: PeopleState,
    onQuery: (String) -> Unit,
    onPerson: (Person) -> Unit,
    onScan: () -> Unit,
    onMyCode: () -> Unit,
    onNewGroup: () -> Unit,
    onInvite: () -> Unit,
) {
    val searching = state.query.isNotBlank()
    val shown = if (searching) {
        (state.everyone.filter { it.name.contains(state.query.trim(), ignoreCase = true) } + state.results).distinctBy { it.userId }
    } else state.everyone
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                placeholder = { Text("Search by name", style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (!searching) item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Scan a code", Icons.Filled.QrCodeScanner, onScan, Modifier.weight(1f))
                ActionTile("My code", Icons.Filled.QrCode2, onMyCode, Modifier.weight(1f))
                ActionTile("New group", Icons.Filled.GroupAdd, onNewGroup, Modifier.weight(1f))
            }
        }
        if (!searching && state.isAdmin) item {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onInvite).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(16.dp))
                Text("Invite someone", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        item {
            Text(
                when {
                    searching -> "Results"
                    state.loading -> "Loading people…"
                    else -> "Everyone here (${state.everyone.size})"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp),
            )
        }
        items(shown, key = { it.userId }) { p -> PersonRow(p, onClick = { onPerson(p) }) }
        if (shown.isEmpty() && !state.loading) item {
            Text(
                if (searching) "Nobody found with that name." else "Nobody else is here yet.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(20.dp),
            )
        }
    }
}

@Composable
private fun ActionTile(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 76.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
fun PersonRow(p: Person, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(p.name, p.avatarUrl, size = 52.dp)
        Spacer(Modifier.width(16.dp))
        Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun PersonScreen(
    person: Person, isBlocked: Boolean, busy: Boolean, onMessage: () -> Unit, onBlock: () -> Unit, onBack: () -> Unit,
    verified: Boolean? = null, onVerify: () -> Unit = {},
) {
    SimpleScreen("", onBack) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(person.name, person.avatarUrl, size = 160.dp)
            Text(person.name, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            social.peerthings.chat.feature.verify.TrustBadge(verified)
        }
        BigButton("Message", onMessage, icon = Icons.AutoMirrored.Filled.Chat, busy = busy, enabled = !isBlocked)
        if (verified == false) {
            BigButton("Verify ${person.name.substringBefore(' ')}", onVerify, icon = Icons.Filled.VerifiedUser, outlined = true)
            Text(
                "Compare seven emoji with ${person.name.substringBefore(' ')} on a call or in person, to make sure nobody is listening in between you.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BigButton(if (isBlocked) "Unblock" else "Block", onBlock, icon = Icons.Filled.Block, outlined = true)
        if (isBlocked) Text("You've blocked ${person.name}. You won't see their messages.", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun MyCodeScreen(name: String, avatarUrl: String?, link: String, onBack: () -> Unit) {
    SimpleScreen("My code", onBack) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(name, avatarUrl, size = 84.dp)
            Text(name, style = MaterialTheme.typography.headlineMedium)
            QrCode(link)
            Text(
                "Let someone scan this with PeerChat (People → Scan a code) to start a chat with you.",
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            )
            CodeText(link)
            Text(
                "The code is just your PeerChat address, so the app knows who to start a chat with. It doesn't contain your password or messages, and it only works for people on your group's network.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun InviteScreen(link: String?, busy: Boolean, error: String?, onCreate: () -> Unit, onShare: (String) -> Unit, onBack: () -> Unit) {
    SimpleScreen("Invite someone", onBack) {
        if (link == null) {
            Text(
                "An invite lets one new person join this server. It works once and expires after 7 days.",
                style = MaterialTheme.typography.bodyLarge,
            )
            ErrorText(error)
            BigButton("Make an invite", onCreate, icon = Icons.Filled.PersonAdd, busy = busy)
        } else {
            Text("Ask them to install PeerChat, tap “I have an invite”, and scan this code.", style = MaterialTheme.typography.bodyLarge)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QrCode(link) }
            BigButton("Send the invite as a link", { onShare(link) }, icon = Icons.Filled.Share, outlined = true)
            BigButton("Make another invite", onCreate, busy = busy, outlined = true)
        }
    }
}

data class NewGroupState(val name: String = "", val picked: Set<String> = emptySet(), val busy: Boolean = false, val error: String? = null)

@Composable
fun NewGroupScreen(state: NewGroupState, people: List<Person>, onName: (String) -> Unit, onToggle: (String) -> Unit, onCreate: () -> Unit, onBack: () -> Unit) {
    SimpleScreen("New group", onBack) {
        OutlinedTextField(
            value = state.name, onValueChange = onName, label = { Text("Group name") }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth(),
        )
        Text("Who's in it? (${state.picked.size} picked)", style = MaterialTheme.typography.titleMedium)
        people.forEach { p ->
            PersonRow(p, onClick = { onToggle(p.userId) }) {
                if (p.userId in state.picked) Icon(Icons.Filled.CheckCircle, "Picked", tint = MaterialTheme.colorScheme.primary)
                else Icon(Icons.Outlined.Circle, "Not picked", tint = MaterialTheme.colorScheme.outline)
            }
        }
        ErrorText(state.error)
        BigButton("Create group", onCreate, enabled = state.name.isNotBlank() && state.picked.isNotEmpty(), busy = state.busy)
    }
}

@Composable
fun ScanPersonHint() = Text("Point the camera at someone's PeerChat code.", style = MaterialTheme.typography.bodyLarge)
