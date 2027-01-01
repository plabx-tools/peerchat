package social.peerthings.chat.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import social.peerthings.chat.core.model.Device
import social.peerthings.chat.core.model.MyProfile
import social.peerthings.chat.core.model.Person
import social.peerthings.chat.core.update.Update
import social.peerthings.chat.feature.people.PersonRow
import social.peerthings.chat.ui.components.Avatar
import social.peerthings.chat.ui.components.BigButton
import social.peerthings.chat.ui.components.ErrorText
import social.peerthings.chat.ui.components.CodeText
import social.peerthings.chat.ui.components.QrCode
import social.peerthings.chat.ui.components.ServerChoice
import social.peerthings.chat.ui.components.SimpleScreen
import social.peerthings.chat.ui.components.shortTime

data class SettingsState(
    val profile: MyProfile,
    val notifications: Boolean = true,
    val sound: Boolean = true,
    val safetyPhraseSet: Boolean = false,
    val version: String = "",
    val serverName: String = "",
    val update: UpdateCheck = UpdateCheck.Idle,
    /** A server admin (set in the server panel) also gets the Admin section. */
    val isAdmin: Boolean = false,
    /** Every server this phone has an account on, the open one included. */
    val servers: List<ServerChoice> = emptyList(),
)

/** Where "Check for updates" is up to. */
sealed interface UpdateCheck {
    data object Idle : UpdateCheck
    data object Checking : UpdateCheck
    data object UpToDate : UpdateCheck
    data object Failed : UpdateCheck
    data class Available(val update: Update) : UpdateCheck
}

interface SettingsActions {
    fun changePhoto()
    fun rename(name: String)
    fun myCode()
    fun notifications(on: Boolean)
    fun sound(on: Boolean)
    fun safetyPhrase()
    fun safetyCard()
    fun devices()
    fun blocked()
    fun signOut()
    fun deleteAccount()
    fun checkForUpdates()
    /** Opens the APK for this phone (or the releases page) in the browser. */
    fun download(update: Update)
    fun whatsNew(update: Update)
    fun invites()
    fun switchServer(key: String)
    fun addServer()
}

/** The Settings tab: three sections, an Admin section for server admins, and About. */
@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions) {
    var renaming by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var showUpdate by remember { mutableStateOf<Update?>(null) }
    LaunchedEffect(state.update) { (state.update as? UpdateCheck.Available)?.let { showUpdate = it.update } }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Section("Profile") {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable(onClick = actions::changePhoto)) { Avatar(state.profile.name, state.profile.avatarUrl, size = 72.dp) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.profile.name, style = MaterialTheme.typography.titleLarge)
                    if (state.serverName.isNotBlank()) Text("on ${state.serverName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Divider()
            Item("Change name", Icons.Filled.Edit) { renaming = true }
            Divider()
            Item("Change photo", Icons.Filled.PhotoCamera, onClick = actions::changePhoto)
            Divider()
            Item("My code", Icons.Filled.QrCode2, onClick = actions::myCode)
        }
        Section("Servers") {
            state.servers.forEach { s ->
                ServerItem(s) { actions.switchServer(s.key) }
                Divider()
            }
            Item("Add a server", Icons.Filled.Add, detail = "Join another group with its invite", onClick = actions::addServer)
        }
        Section("Notifications") {
            Toggle("Notify me about new messages", Icons.Filled.Notifications, state.notifications, actions::notifications)
            Divider()
            Toggle("Play a sound", Icons.AutoMirrored.Filled.VolumeUp, state.sound, actions::sound, enabled = state.notifications)
        }
        Section("Privacy & security") {
            Item(
                "Safety phrase", Icons.Filled.Key,
                detail = if (state.safetyPhraseSet) "Set" else "Not set: you could lose your messages",
                warn = !state.safetyPhraseSet, onClick = actions::safetyPhrase,
            )
            Divider()
            Item("Safety card", Icons.Filled.Badge, detail = "Print or save it with your phrase", onClick = actions::safetyCard)
            Divider()
            Item("Your devices", Icons.Filled.Smartphone, onClick = actions::devices)
            Divider()
            Item("Blocked people", Icons.Filled.Block, onClick = actions::blocked)
            Divider()
            Item("Sign out", Icons.AutoMirrored.Filled.Logout) { confirmSignOut = true }
            Divider()
            Item("Delete my account", Icons.Filled.DeleteForever, warn = true, onClick = actions::deleteAccount)
        }
        if (state.isAdmin) Section("Admin") {
            Item("Invites", Icons.Filled.PersonAdd, detail = "Let new people join this server", onClick = actions::invites)
        }
        Section("About") {
            val u = state.update
            Item(
                if (u is UpdateCheck.Available) "Update to version ${u.update.version}" else "Check for updates",
                Icons.Filled.SystemUpdate,
                detail = when (u) {
                    UpdateCheck.Idle -> "PeerChat ${state.version}"
                    UpdateCheck.Checking -> "Checking…"
                    UpdateCheck.UpToDate -> "PeerChat ${state.version} is the latest version"
                    UpdateCheck.Failed -> "Couldn't check right now. Try again later."
                    is UpdateCheck.Available -> "A new version is ready to download"
                },
                warn = u is UpdateCheck.Failed,
                onClick = {
                    when (u) {
                        is UpdateCheck.Available -> showUpdate = u.update
                        UpdateCheck.Checking -> Unit
                        else -> actions.checkForUpdates()
                    }
                },
            )
            Divider()
            Info("Private by design", Icons.Filled.Lock, "Messages and calls are end-to-end encrypted")
            Divider()
            Info("Calls use Element Call", Icons.Filled.Code, "Open source (AGPL-3.0)")
        }
        Spacer(Modifier.height(16.dp))
    }
    if (renaming) {
        var name by remember { mutableStateOf(state.profile.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Your name") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton({ actions.rename(name.trim()); renaming = false }, enabled = name.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } },
        )
    }
    showUpdate?.let { u ->
        AlertDialog(
            onDismissRequest = { showUpdate = null },
            title = { Text("PeerChat ${u.version} is ready") },
            text = {
                Text(
                    "Tap Download, then open the file when it finishes to install it. The first time, Android may ask you " +
                        "to allow installs from your browser. Your chats and your account stay just as they are.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = { TextButton({ showUpdate = null; actions.download(u) }) { Text("Download") } },
            dismissButton = {
                Row {
                    TextButton({ actions.whatsNew(u) }) { Text("What's new") }
                    TextButton({ showUpdate = null }) { Text("Not now") }
                }
            },
        )
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(if (state.servers.size > 1) "Sign out of ${state.serverName}?" else "Sign out?") },
            text = {
                Text(
                    (if (state.safetyPhraseSet) "You can sign in again with your safety card and safety phrase."
                    else "You haven't set a safety phrase. If you sign out you won't be able to sign in again or read your messages.") +
                        (if (state.servers.size > 1) " You stay signed in to your other servers." else ""),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = { TextButton({ confirmSignOut = false; actions.signOut() }) { Text("Sign out") } },
            dismissButton = { TextButton({ confirmSignOut = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) { Column { content() } }
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun Item(text: String, icon: ImageVector, detail: String? = null, warn: Boolean = false, onClick: () -> Unit) {
    val color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (warn) color else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = if (warn && detail == null) color else MaterialTheme.colorScheme.onSurface)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = if (warn) color else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** A server in the Servers section: tap another one to open it. */
@Composable
private fun ServerItem(s: ServerChoice, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !s.open, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(s.server, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = when {
                s.open -> "Open now"
                s.unread == 1 -> "1 chat with something new"
                s.unread > 1 -> "${s.unread} chats with something new"
                else -> "Tap to switch"
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (s.open) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        else if (s.unread > 0) androidx.compose.material3.Badge { Text("${s.unread}") }
        else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** A row that only tells you something: no arrow, nothing to tap. */
@Composable
private fun Info(text: String, icon: ImageVector, detail: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Toggle(text: String, icon: ImageVector, on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!on) }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange, enabled = enabled)
    }
}

// ---- Safety phrase ----

data class SafetyPhraseState(
    val isSet: Boolean,
    val phrase: String? = null,
    val step: Step = Step.Intro,
    val confirm: String = "",
    val busy: Boolean = false,
    val error: String? = null,
) {
    enum class Step { Intro, Show, Confirm, Done }
}

@Composable
fun SafetyPhraseScreen(
    state: SafetyPhraseState,
    onStart: () -> Unit,
    onWrittenDown: () -> Unit,
    onConfirm: (String) -> Unit,
    onSave: () -> Unit,
    onCard: () -> Unit,
    onBack: () -> Unit,
) {
    SimpleScreen("Safety phrase", onBack) {
        when (state.step) {
            SafetyPhraseState.Step.Intro -> {
                Text(
                    "Your safety phrase is six words. With it and your safety card you can sign in on a new phone and read your old messages.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    if (state.isSet) "You already have one. Making a new one replaces it: the old phrase will stop working."
                    else "Keep it somewhere safe, like a notebook. Nobody, not even the server, can get it back for you.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                BigButton(if (state.isSet) "Make a new phrase" else "Make my phrase", onStart, icon = Icons.Filled.Key)
            }
            SafetyPhraseState.Step.Show -> {
                Text("Write these six words down, in order.", style = MaterialTheme.typography.bodyLarge)
                PhraseWords(state.phrase.orEmpty())
                BigButton("I've written them down", onWrittenDown)
            }
            SafetyPhraseState.Step.Confirm -> {
                Text("Type your six words to check you have them.", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    state.confirm, onConfirm, label = { Text("Safety phrase") }, minLines = 2,
                    textStyle = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth(),
                )
                ErrorText(state.error)
                BigButton("Save my phrase", onSave, busy = state.busy, enabled = state.confirm.isNotBlank())
            }
            SafetyPhraseState.Step.Done -> {
                Text("Your safety phrase is set.", style = MaterialTheme.typography.headlineSmall)
                Text("Now save your safety card. You need both to sign in on a new phone.", style = MaterialTheme.typography.bodyLarge)
                BigButton("Show my safety card", onCard, icon = Icons.Filled.Badge)
            }
        }
    }
}

@Composable
fun PhraseWords(phrase: String) {
    val words = phrase.split(' ').filter { it.isNotBlank() }
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            words.chunked(2).forEachIndexed { row, pair ->
                Row(Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { col, w ->
                        Text("${row * 2 + col + 1}. $w", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ---- Safety card ----

@Composable
fun SafetyCardScreen(name: String, server: String, link: String, onShare: () -> Unit, onBack: () -> Unit) {
    SimpleScreen("Safety card", onBack) {
        Text("Your way back in", style = MaterialTheme.typography.titleLarge)
        Text(
            "If you lose your phone, break it or get a new one, this card and your six-word safety phrase get you back into your account, with your chats and old messages.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("PeerChat safety card", style = MaterialTheme.typography.titleLarge)
                Text("$name · $server", style = MaterialTheme.typography.bodyLarge)
                QrCode(link, size = 220.dp)
                Text("Scan this on a new phone, then type your safety phrase.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
        CodeText(link, label = "The card's code as text")
        Text(
            "It says which network you're on and which account is yours. It's like a username: it isn't a password.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("On a new phone", style = MaterialTheme.typography.titleMedium)
        Text(
            "1. Install PeerChat and tap “I have my safety card”.\n2. Scan this code, or type the text above.\n3. Type your six-word safety phrase.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text("Keep it safe", style = MaterialTheme.typography.titleMedium)
        Text(
            "Print it or save it somewhere other than this phone, like a printed copy at home. The card alone can't open your account: it also needs your safety phrase, so keep the two in different places.",
            style = MaterialTheme.typography.bodyLarge,
        )
        BigButton("Save or print the card", onShare, outlined = true)
    }
}

// ---- Devices ----

@Composable
fun DevicesScreen(devices: List<Device>?, error: String?, onRemove: (Device) -> Unit, onBack: () -> Unit, now: Long = System.currentTimeMillis()) {
    var removing by remember { mutableStateOf<Device?>(null) }
    SimpleScreen("Your devices", onBack) {
        Text("Phones and computers signed in to your account. Remove any you don't recognise.", style = MaterialTheme.typography.bodyLarge)
        ErrorText(error)
        when {
            devices == null -> Text("Loading…", style = MaterialTheme.typography.bodyLarge)
            else -> devices.forEach { d ->
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Smartphone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (d.isThisDevice) "This phone" else d.lastSeen?.let { "Last used ${shortTime(it, now)}" } ?: "",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!d.isThisDevice) TextButton({ removing = d }) { Text("Remove") }
                }
            }
        }
    }
    removing?.let { d ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${d.name}?") },
            text = { Text("It will be signed out straight away.", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton({ onRemove(d); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
        )
    }
}

// ---- Blocked ----

@Composable
fun BlockedScreen(people: List<Person>?, onUnblock: (Person) -> Unit, onBack: () -> Unit) {
    SimpleScreen("Blocked people", onBack) {
        when {
            people == null -> Text("Loading…", style = MaterialTheme.typography.bodyLarge)
            people.isEmpty() -> Text("You haven't blocked anyone.", style = MaterialTheme.typography.bodyLarge)
            else -> people.forEach { p ->
                PersonRow(p, onClick = {}) { TextButton({ onUnblock(p) }) { Text("Unblock") } }
            }
        }
    }
}

// ---- Delete account ----

@Composable
fun DeleteAccountDialog(busy: Boolean, error: String?, onDelete: () -> Unit, onCancel: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Delete your account?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("This removes your account from the server for good. Your chats can't be brought back.", style = MaterialTheme.typography.bodyLarge)
                Text("Type DELETE to confirm.", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(typed, { typed = it }, singleLine = true)
                ErrorText(error)
            }
        },
        confirmButton = { TextButton(onDelete, enabled = typed.trim() == "DELETE" && !busy) { Text(if (busy) "Deleting…" else "Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onCancel) { Text("Cancel") } },
    )
}
