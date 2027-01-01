package social.peerthings.chat.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.peerthings.chat.BuildConfig
import social.peerthings.chat.core.update.Update
import social.peerthings.chat.core.update.Updates
import social.peerthings.chat.feature.settings.UpdateCheck
import social.peerthings.chat.feature.admin.InvitesActions
import social.peerthings.chat.feature.admin.InvitesScreen
import social.peerthings.chat.feature.admin.InvitesState
import social.peerthings.chat.core.model.Invite
import social.peerthings.chat.PeerChatApp
import social.peerthings.chat.core.auth.SafetyPhrase
import social.peerthings.chat.core.links.PeerChatLink
import social.peerthings.chat.core.matrix.AccountService
import social.peerthings.chat.core.matrix.MatrixSession
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.core.model.ChatSummary
import social.peerthings.chat.core.model.Device
import social.peerthings.chat.core.model.MessageBody
import social.peerthings.chat.core.model.Person
import social.peerthings.chat.feature.chat.ChatActions
import social.peerthings.chat.feature.chat.ChatScreen
import social.peerthings.chat.feature.chat.ChatScreenState
import social.peerthings.chat.feature.chats.ChatsScreen
import social.peerthings.chat.feature.onboarding.ScanScreen
import social.peerthings.chat.feature.people.MyCodeScreen
import social.peerthings.chat.feature.people.NewGroupScreen
import social.peerthings.chat.feature.people.NewGroupState
import social.peerthings.chat.feature.people.PeopleScreen
import social.peerthings.chat.feature.people.PeopleState
import social.peerthings.chat.feature.people.PersonScreen
import social.peerthings.chat.feature.settings.BlockedScreen
import social.peerthings.chat.feature.settings.DeleteAccountDialog
import social.peerthings.chat.feature.settings.DevicesScreen
import social.peerthings.chat.feature.settings.SafetyCardScreen
import social.peerthings.chat.feature.settings.SafetyPhraseScreen
import social.peerthings.chat.feature.settings.SafetyPhraseState
import social.peerthings.chat.feature.settings.SettingsActions
import social.peerthings.chat.feature.settings.SettingsScreen
import social.peerthings.chat.feature.settings.SettingsState
import social.peerthings.chat.ui.components.PeerTopBar
import social.peerthings.chat.ui.components.ServerChoice
import social.peerthings.chat.ui.components.ServerMenu

@Composable
fun SignedIn(app: PeerChatApp, session: MatrixSession, screen: Screen) {
    val nav = app.nav
    when (screen) {
        Screen.Home -> HomeRoute(app, session)
        Screen.NotificationsOptIn -> NotificationsOptInRoute(app)
        is Screen.Chat -> ChatRoute(app, session, screen.roomId)
        is Screen.Call -> CallRoute(app, session, screen.roomId, screen.video, screen.join)
        is Screen.Verify -> VerifyRoute(app, session, screen.userId, screen.name)
        is Screen.Person -> PersonRoute(app, session, screen.userId)
        Screen.MyCode -> {
            val profile by session.profile.collectAsState()
            MyCodeScreen(profile.name, profile.avatarUrl, PeerChatLink.user(session.myUserId), onBack = { nav.pop() })
        }
        Screen.ScanPerson -> {
            var error by remember { mutableStateOf<String?>(null) }
            ScanScreen("Scan a code", "Point the camera at someone's PeerChat code.", error, onResult = { text ->
                when (val link = PeerChatLink.parse(text)) {
                    is PeerChatLink.User -> {
                        val server = link.userId.substringAfter(':')
                        val other = app.accounts.accounts.value.firstOrNull { AccountService.sameServer(it.server, server) }
                        when {
                            link.userId == session.myUserId -> error = "That's your own code."
                            AccountService.sameServer(server, session.serverName) -> nav.replace(Screen.Person(link.userId))
                            // Someone on another of your servers: open that server and their card.
                            other != null -> { switchServer(app, other.key); nav.push(Screen.Person(link.userId)) }
                            else -> error = "That person is on $server. You need an invite to join that server first."
                        }
                    }
                    else -> error = "That isn't a PeerChat code."
                }
            }, onBack = { nav.pop() })
        }
        Screen.NewGroup -> NewGroupRoute(app, session)
        Screen.Invites -> InvitesRoute(app, session)
        Screen.SafetyPhrase -> SafetyPhraseRoute(app, session)
        Screen.SafetyCard -> {
            val context = LocalContext.current
            val profile by session.profile.collectAsState()
            val link = remember { session.safetyCardLink() }
            SafetyCardScreen(profile.name, session.serverName, link, onShare = { Sharing.safetyCard(context, profile.name, session.serverName, link) }, onBack = { nav.pop() })
        }
        Screen.Devices -> DevicesRoute(app, session)
        Screen.Blocked -> {
            val scope = rememberCoroutineScope()
            var people by remember { mutableStateOf<List<Person>?>(null) }
            LaunchedEffect(Unit) { people = runCatching { session.blocked() }.getOrDefault(emptyList()) }
            BlockedScreen(people, onUnblock = { p ->
                scope.launch { runCatching { session.unblock(p.userId) }; people = runCatching { session.blocked() }.getOrDefault(emptyList()) }
            }, onBack = { nav.pop() })
        }
        else -> Unit
    }
}

/** The Home screen's frame: title, the four tabs, and the current tab's content. */
@Composable
fun HomeFrame(
    tab: Tab, badges: Map<Tab, Int>, onTab: (Tab) -> Unit,
    /** With more than one server, the top bar gets the server switcher. */
    servers: List<ServerChoice> = emptyList(), onSwitchServer: (String) -> Unit = {}, onAddServer: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            PeerTopBar(tab.label, actions = { if (servers.size > 1) ServerMenu(servers, onSwitchServer, onAddServer) })
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { onTab(t) },
                        label = { Text(t.label, style = MaterialTheme.typography.labelLarge) },
                        icon = {
                            val icon = when (t) {
                                Tab.Chats -> Icons.AutoMirrored.Filled.Chat; Tab.Rooms -> Icons.Filled.Groups
                                Tab.People -> Icons.Filled.People; Tab.Settings -> Icons.Filled.Settings
                            }
                            val unread = badges[t] ?: 0
                            if (unread > 0) BadgedBox(badge = { Badge { Text("$unread") } }) { Icon(icon, null) } else Icon(icon, null)
                        },
                    )
                }
            }
        },
    ) { pad -> Box(Modifier.fillMaxSize().padding(pad)) { content() } }
}

// ---- Home: the four tabs ----------------------------------------------------------------------------------------

@Composable
private fun HomeRoute(app: PeerChatApp, session: MatrixSession) {
    val nav = app.nav
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chats by session.chats.collectAsState()
    val (direct, groups) = chats.partition { it.isDirect }
    val badges = mapOf(
        Tab.Chats to direct.count { it.unread > 0 || it.isInvite },
        Tab.Rooms to groups.count { it.unread > 0 || it.isInvite },
    )
    var declining by remember { mutableStateOf<ChatSummary?>(null) }
    val servers = rememberServers(app)

    HomeFrame(
        nav.tab, badges, onTab = { nav.tab = it },
        servers = servers, onSwitchServer = { switchServer(app, it) }, onAddServer = { nav.push(Screen.Welcome) },
    ) {
        when (nav.tab) {
            Tab.Chats, Tab.Rooms -> ChatsScreen(
                if (nav.tab == Tab.Rooms) groups else direct,
                rooms = nav.tab == Tab.Rooms,
                onOpen = { nav.push(Screen.Chat(it.roomId)) },
                onAccept = { c ->
                    scope.launch {
                        runCatching { session.acceptInvite(c.roomId) }
                            .onSuccess { nav.push(Screen.Chat(c.roomId)) }
                            .onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show() }
                    }
                },
                onDecline = { declining = it },
                onFindPeople = { nav.tab = Tab.People },
            )
            Tab.People -> PeopleTab(app, session)
            Tab.Settings -> SettingsTab(app, session)
        }
    }

    declining?.let { c ->
        val who = c.inviterName ?: c.name
        AlertDialog(
            onDismissRequest = { declining = null },
            title = { Text("Say no to $who?") },
            text = { Text("The chat will go away. If you block $who, they can't invite you again.", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton({ declining = null; scope.launch { runCatching { session.declineInvite(c.roomId, block = false) } } }) { Text("No thanks") }
            },
            dismissButton = {
                TextButton({ declining = null; scope.launch { runCatching { session.declineInvite(c.roomId, block = true) } } }) {
                    Text("No, and block", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

/** The servers on this phone, with what's new on each, for the switcher and Settings. */
@Composable
private fun rememberServers(app: PeerChatApp): List<ServerChoice> {
    val accounts by app.accounts.accounts.collectAsState()
    val open by app.accounts.session.collectAsState()
    val unread by app.accounts.unread.collectAsState(emptyMap())
    return accounts.map { ServerChoice(it.key, it.server, unread[it.key] ?: 0, it.session === open) }
}

/** Opens another server's account and starts from its chats. */
private fun switchServer(app: PeerChatApp, key: String) {
    app.accounts.switchTo(key)
    app.nav.reset(Screen.Home)
}

@Composable
private fun PeopleTab(app: PeerChatApp, session: MatrixSession) {
    val nav = app.nav
    var state by remember { mutableStateOf(PeopleState()) }
    LaunchedEffect(session) {
        val everyone = runCatching { session.everyone() }.getOrDefault(emptyList())
        state = state.copy(everyone = everyone, loading = false)
    }
    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.length < 2) { state = state.copy(results = emptyList()); return@LaunchedEffect }
        delay(300)
        state = state.copy(results = runCatching { session.searchPeople(q) }.getOrDefault(emptyList()))
    }
    PeopleScreen(
        state,
        onQuery = { state = state.copy(query = it) },
        onPerson = { nav.push(Screen.Person(it.userId)) },
        onScan = { nav.push(Screen.ScanPerson) },
        onMyCode = { nav.push(Screen.MyCode) },
        onNewGroup = { nav.push(Screen.NewGroup) },
    )
}

@Composable
private fun SettingsTab(app: PeerChatApp, session: MatrixSession) {
    val nav = app.nav
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = LocalPhotoPicker.current
    val profile by session.profile.collectAsState()
    var notifications by remember { mutableStateOf(app.prefs.notifications) }
    var sound by remember { mutableStateOf(app.prefs.sound) }
    var phraseSet by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf(false) }
    var deleteBusy by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<UpdateCheck>(UpdateCheck.Idle) }
    var isAdmin by remember { mutableStateOf(false) }
    val servers = rememberServers(app)
    LaunchedEffect(session) { phraseSet = runCatching { session.safetyPhraseIsSet() }.getOrDefault(false) }
    // Checked each time Settings opens, so making someone admin (or not) in the panel shows up straight away.
    LaunchedEffect(session) { isAdmin = session.isAdmin() }

    fun act(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show() }
    }

    SettingsScreen(
        SettingsState(profile, notifications, sound, phraseSet, BuildConfig.VERSION_NAME, session.serverName, update, isAdmin, servers),
        object : SettingsActions {
            override fun changePhoto() = picker.pick(512) { jpeg -> act { session.setAvatar(jpeg.bytes) } }
            override fun rename(name: String) { if (name.isNotBlank()) act { session.setDisplayName(name) } }
            override fun myCode() = nav.push(Screen.MyCode)
            override fun notifications(on: Boolean) { notifications = on; app.prefs.notifications = on }
            override fun sound(on: Boolean) { sound = on; app.prefs.sound = on }
            override fun safetyPhrase() = nav.push(Screen.SafetyPhrase)
            override fun safetyCard() = nav.push(Screen.SafetyCard)
            override fun devices() = nav.push(Screen.Devices)
            override fun blocked() = nav.push(Screen.Blocked)
            override fun signOut() { act { session.signOut() } }
            override fun deleteAccount() { deleteError = null; deleting = true }
            override fun checkForUpdates() {
                update = UpdateCheck.Checking
                scope.launch {
                    update = runCatching { Updates.check(BuildConfig.VERSION_NAME) }
                        .fold({ it?.let(UpdateCheck::Available) ?: UpdateCheck.UpToDate }, { UpdateCheck.Failed })
                }
            }
            override fun download(update: Update) = openInBrowser(context, update.apkUrl ?: update.pageUrl)
            override fun whatsNew(update: Update) = openInBrowser(context, update.pageUrl)
            override fun invites() = nav.push(Screen.Invites)
            override fun switchServer(key: String) = switchServer(app, key)
            override fun addServer() = nav.push(Screen.Welcome)
        },
    )
    if (deleting) {
        DeleteAccountDialog(deleteBusy, deleteError, onDelete = {
            deleteBusy = true
            scope.launch {
                runCatching { session.deleteAccount() }
                    .onFailure { e -> deleteError = friendly(e) }
                deleteBusy = false
            }
        }, onCancel = { deleting = false })
    }
}

// ---- A chat ------------------------------------------------------------------------------------------------------

@Composable
private fun ChatRoute(app: PeerChatApp, session: MatrixSession, roomId: String) {
    val nav = app.nav
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = LocalPhotoPicker.current
    val filePicker = LocalFilePicker.current
    val calls = LocalCallStarter.current
    val timeline = remember(roomId) { session.openTimeline(roomId) }
    val encryption by timeline.encryption.collectAsState()
    val identityWarnings by timeline.identityWarnings.collectAsState()
    DisposableEffect(timeline) { onDispose { timeline.close() } }
    val items by timeline.items.collectAsState()
    val name by timeline.name.collectAsState()
    val chats by session.chats.collectAsState()
    val summary = chats.firstOrNull { it.roomId == roomId }
    var draft by rememberSaveable(roomId) { mutableStateOf("") }
    var replyTo by remember(roomId) { mutableStateOf<ChatItem.Message?>(null) }

    LaunchedEffect(items.size) {
        runCatching { timeline.markRead() }
        app.notifier.clear(roomId)
    }

    fun act(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show() }
    }

    ChatScreen(
        ChatScreenState(
            name = name.ifBlank { summary?.name.orEmpty() },
            avatarUrl = summary?.avatarUrl,
            isGroup = summary?.isDirect == false,
            items = items,
            draft = draft,
            replyTo = replyTo,
            encryption = encryption,
            callActive = summary?.callActive == true,
            inCall = summary?.inCall == true,
            identityWarnings = identityWarnings,
        ),
        object : ChatActions {
            override fun back() { nav.pop() }
            override fun draft(text: String) { draft = text }
            override fun send() {
                val text = draft.trim()
                if (text.isEmpty()) return
                val reply = replyTo?.eventId
                draft = ""; replyTo = null
                act { timeline.sendText(text, reply) }
            }
            override fun pickPhoto() {
                val reply = replyTo?.eventId
                picker.pick(1600) { jpeg -> replyTo = null; act { timeline.sendImage(jpeg.bytes, jpeg.width, jpeg.height, reply) } }
            }
            override fun pickFile() {
                val reply = replyTo?.eventId
                filePicker.pick { uri ->
                    replyTo = null
                    act {
                        val f = Files.copyForUpload(context, uri)
                        try { timeline.sendFile(f.file.path, f.mimetype, f.size, reply) } finally { f.file.delete() }
                    }
                }
            }
            override fun openFile(message: ChatItem.Message) {
                val body = message.body as? MessageBody.File ?: return
                val media = body.mediaJson ?: return
                Toast.makeText(context, "Opening ${body.name}…", Toast.LENGTH_SHORT).show()
                act {
                    val mime = body.mimetype ?: Files.mimeFor(body.name)
                    val file = Files.openedFile(context, body.name)
                    session.downloadFile(media, file.name, mime, file)
                    Files.open(context, file, mime)
                }
            }
            override fun turnOnEncryption() { act { timeline.turnOnEncryption() } }
            override fun call(video: Boolean) { calls.start(roomId, video, join = summary?.callActive == true) }
            override fun joinCall() { calls.start(roomId, false, join = true) }
            override fun acceptIdentity(userId: String) { act { session.acceptNewIdentity(userId); timeline.dismissIdentityWarning(userId) } }
            override fun verifyPerson(userId: String) {
                val w = identityWarnings.firstOrNull { it.userId == userId }
                nav.push(Screen.Verify(userId, w?.name ?: "them"))
            }
            override fun reply(message: ChatItem.Message?) { replyTo = message }
            override fun react(message: ChatItem.Message, key: String) { act { timeline.react(message, key) } }
            override fun copy(message: ChatItem.Message) {
                (message.body as? MessageBody.Text)?.let { Sharing.copy(context, it.text) }
            }
            override fun delete(message: ChatItem.Message) { act { timeline.delete(message) } }
            override fun loadOlder() { scope.launch { runCatching { timeline.loadOlder() } } }
            override fun openInfo() = Unit
        },
    )
}

// ---- People ------------------------------------------------------------------------------------------------------

@Composable
private fun PersonRoute(app: PeerChatApp, session: MatrixSession, userId: String) {
    val nav = app.nav
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var person by remember(userId) { mutableStateOf(Person(userId, "", null)) }
    var blocked by remember(userId) { mutableStateOf(false) }
    var verified by remember(userId) { mutableStateOf<Boolean?>(null) }
    // Refresh when coming back from verifying.
    LaunchedEffect(userId, nav.top) { verified = session.isVerified(userId) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(userId) {
        person = runCatching { session.person(userId) }.getOrDefault(person)
        blocked = runCatching { session.blocked().any { it.userId == userId } }.getOrDefault(false)
    }
    PersonScreen(
        person, blocked, busy,
        onMessage = {
            busy = true
            scope.launch {
                runCatching { session.openDirectChat(userId) }
                    .onSuccess { nav.replace(Screen.Chat(it)) }
                    .onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show() }
                busy = false
            }
        },
        onBlock = {
            scope.launch {
                runCatching { if (blocked) session.unblock(userId) else session.block(userId) }
                    .onSuccess { blocked = !blocked }
                    .onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show() }
            }
        },
        onBack = { nav.pop() },
        verified = verified,
        onVerify = { nav.push(Screen.Verify(userId, person.name.ifBlank { "them" })) },
    )
}

@Composable
private fun InvitesRoute(app: PeerChatApp, session: MatrixSession) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(InvitesState()) }
    // Invites made on this phone, to notice the server panel removing them (it does while sign-up is locked).
    val mine = remember { mutableSetOf<String>() }
    suspend fun refresh() {
        val all = runCatching { session.invites() }.getOrNull() ?: return
        // A used or expired invite stays in the list; one that's gone entirely was deleted on the server.
        val gone = mine.filter { code -> all.none { it.code == code } }
        mine -= gone.toSet()
        state = state.copy(
            open = all.filter { it.isOpen() }, loading = false,
            lockedOut = state.lockedOut || gone.isNotEmpty(),
            made = state.made?.takeIf { m -> m.code !in gone },
        )
    }
    LaunchedEffect(Unit) {
        while (true) { refresh(); delay(10_000) }
    }
    InvitesScreen(state, object : InvitesActions {
        override fun days(days: Int) { state = state.copy(days = days) }
        override fun make() {
            state = state.copy(busy = true, error = null, lockedOut = false)
            scope.launch {
                runCatching { session.createInvite(state.days) }
                    .onSuccess { inv -> mine += inv.code; state = state.copy(made = inv, busy = false); refresh() }
                    .onFailure { e -> state = state.copy(busy = false, error = friendly(e)) }
            }
        }
        override fun share(invite: Invite) =
            Sharing.text(context, "You're invited to PeerChat. Install the app, then open this link:\n${invite.link}", "Send the invite")
        override fun done() { state = state.copy(made = null) }
        override fun cancel(invite: Invite) {
            scope.launch {
                mine -= invite.code
                runCatching { session.cancelInvite(invite.code) }
                    .onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show() }
                if (state.made?.code == invite.code) state = state.copy(made = null)
                refresh()
            }
        }
        override fun back() { app.nav.pop() }
    })
}

@Composable
private fun NewGroupRoute(app: PeerChatApp, session: MatrixSession) {
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf(emptyList<Person>()) }
    var state by remember { mutableStateOf(NewGroupState()) }
    LaunchedEffect(Unit) { people = runCatching { session.everyone() }.getOrDefault(emptyList()) }
    NewGroupScreen(
        state, people,
        onName = { state = state.copy(name = it.take(80)) },
        onToggle = { id -> state = state.copy(picked = if (id in state.picked) state.picked - id else state.picked + id) },
        onCreate = {
            state = state.copy(busy = true, error = null)
            scope.launch {
                runCatching { session.createGroup(state.name.trim(), state.picked.toList()) }
                    .onSuccess { app.nav.replace(Screen.Chat(it)) }
                    .onFailure { e -> state = state.copy(busy = false, error = friendly(e)) }
            }
        },
        onBack = { app.nav.pop() },
    )
}

// ---- Privacy & security ------------------------------------------------------------------------------------------

@Composable
private fun SafetyPhraseRoute(app: PeerChatApp, session: MatrixSession) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(SafetyPhraseState(isSet = false)) }
    LaunchedEffect(Unit) { state = state.copy(isSet = runCatching { session.safetyPhraseIsSet() }.getOrDefault(false)) }
    SafetyPhraseScreen(
        state,
        onStart = { state = state.copy(phrase = SafetyPhrase.generate(app.words).joinToString(" "), step = SafetyPhraseState.Step.Show) },
        onWrittenDown = { state = state.copy(step = SafetyPhraseState.Step.Confirm, confirm = "", error = null) },
        onConfirm = { state = state.copy(confirm = it, error = null) },
        onSave = {
            val phrase = state.phrase ?: return@SafetyPhraseScreen
            if (SafetyPhrase.normalize(state.confirm) != phrase) {
                state = state.copy(error = "Those words don't match. Check each word and its order.")
                return@SafetyPhraseScreen
            }
            state = state.copy(busy = true)
            scope.launch {
                runCatching { session.setSafetyPhrase(phrase) }
                    .onSuccess { state = state.copy(busy = false, isSet = true, step = SafetyPhraseState.Step.Done) }
                    .onFailure { e -> state = state.copy(busy = false, error = friendly(e)) }
            }
        },
        onCard = { app.nav.replace(Screen.SafetyCard) },
        onBack = { app.nav.pop() },
    )
}

@Composable
private fun DevicesRoute(app: PeerChatApp, session: MatrixSession) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<Device>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        runCatching { session.devices() }.onSuccess { devices = it }.onFailure { e -> devices = emptyList(); error = friendly(e) }
    }
    LaunchedEffect(Unit) { load() }
    DevicesScreen(devices, error, onRemove = { d ->
        scope.launch { runCatching { session.removeDevice(d.id) }.onFailure { e -> error = friendly(e) }; load() }
    }, onBack = { app.nav.pop() })
}


// ---- Verification --------------------------------------------------------------------------------------------

@Composable
private fun VerifyRoute(app: PeerChatApp, session: MatrixSession, userId: String, name: String) {
    val nav = app.nav
    val scope = rememberCoroutineScope()
    val step by session.verification.collectAsState()
    val shownName = (step as? social.peerthings.chat.core.model.VerifyStep.Incoming)?.name ?: name
    fun close() { session.clearVerification(); nav.pop() }
    social.peerthings.chat.feature.verify.VerifyScreen(
        shownName, step,
        onStart = { scope.launch { session.startVerification(userId, name) } },
        onAccept = { scope.launch { session.acceptVerification() } },
        onMatch = { match -> scope.launch { session.confirmEmojis(match) } },
        onCancel = {
            val s = step
            if (s is social.peerthings.chat.core.model.VerifyStep.Done || s is social.peerthings.chat.core.model.VerifyStep.Stopped) close()
            else scope.launch { session.cancelVerification(); nav.pop() }
        },
        onDone = { close() },
    )
}

/** Opens a web address in the phone's browser. */
private fun openInBrowser(context: android.content.Context, url: String) {
    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        .onFailure { Toast.makeText(context, "No browser found to open $url", Toast.LENGTH_LONG).show() }
}
