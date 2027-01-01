package social.peerthings.chat.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import social.peerthings.chat.PeerChatApp
import social.peerthings.chat.core.links.PeerChatLink
import social.peerthings.chat.core.media.Jpeg
import social.peerthings.chat.core.media.Photos
import social.peerthings.chat.feature.onboarding.JoinScreen
import social.peerthings.chat.feature.onboarding.JoinState
import social.peerthings.chat.feature.onboarding.NotificationsScreen
import social.peerthings.chat.feature.onboarding.RestoreScreen
import social.peerthings.chat.feature.onboarding.RestoreState
import social.peerthings.chat.feature.onboarding.ScanScreen
import social.peerthings.chat.feature.onboarding.WelcomeScreen
import social.peerthings.chat.ui.components.Images
import social.peerthings.chat.ui.components.LocalImages

/** Opens the system photo picker; the picked photo comes back already shrunk to JPEG. */
fun interface PhotoPicker {
    fun pick(maxSide: Int, onPicked: (Jpeg) -> Unit)
}

val LocalPhotoPicker = staticCompositionLocalOf<PhotoPicker> { PhotoPicker { _, _ -> } }

/** Lets the person choose any document or file. */
fun interface FilePicker {
    fun pick(onPicked: (Uri) -> Unit)
}

val LocalFilePicker = staticCompositionLocalOf<FilePicker> { FilePicker { } }

/** Starts or joins a call after asking for the microphone (and camera for video). */
fun interface CallStarter {
    fun start(roomId: String, video: Boolean, join: Boolean)
}

val LocalCallStarter = staticCompositionLocalOf<CallStarter> { CallStarter { _, _, _ -> } }

/** Turns an error into a sentence for the screen. */
fun friendly(e: Throwable): String {
    val m = e.message.orEmpty()
    return when {
        "M_FORBIDDEN" in m || "Invalid username or password" in m -> "That didn't work. Check the words and try again."
        "UnknownHost" in m || "Unable to resolve" in m || "timeout" in m.lowercase() || "connect" in m.lowercase() -> "Can't reach the server. Check your internet connection."
        "simplified_msc3575" in m -> "This server doesn't support PeerChat's fast sync (it needs a recent Synapse). Tell whoever runs it."
        "rustls" in m || "certificate" in m.lowercase() || "tls" in m.lowercase() -> "Couldn't make a secure connection to the server. Check the date and time on your phone, then try again."
        m.isNotBlank() && m.length < 160 -> m
        else -> "Something went wrong. Please try again."
    }
}

@Composable
fun PeerChatRoot(app: PeerChatApp) {
    val nav = app.nav
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by app.accounts.session.collectAsStateWithLifecycle()
    var ready by remember { mutableStateOf(nav.stack.isNotEmpty()) }

    // Photo picker shared by every screen.
    var pending by remember { mutableStateOf<Pair<Int, (Jpeg) -> Unit>?>(null) }
    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val p = pending; pending = null
        if (uri != null && p != null) scope.launch {
            Photos.load(context, uri, p.first)?.let(p.second) ?: Toast.makeText(context, "Couldn't open that photo.", Toast.LENGTH_SHORT).show()
        }
    }
    val picker = remember {
        PhotoPicker { maxSide, onPicked ->
            pending = maxSide to onPicked
            pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    // File picker shared by every screen.
    var pendingFile by remember { mutableStateOf<((Uri) -> Unit)?>(null) }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val p = pendingFile; pendingFile = null
        if (uri != null && p != null) p(uri)
    }
    val filePicker = remember {
        FilePicker { onPicked -> pendingFile = onPicked; fileLauncher.launch(arrayOf("*/*")) }
    }

    // Calls: ask for the microphone (and camera), then open the call screen.
    var pendingCall by remember { mutableStateOf<Screen.Call?>(null) }
    val callPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val call = pendingCall; pendingCall = null
        call ?: return@rememberLauncherForActivityResult
        if (granted[Manifest.permission.RECORD_AUDIO] == true) nav.push(call.copy(video = call.video && granted[Manifest.permission.CAMERA] == true))
        else Toast.makeText(context, "PeerChat needs the microphone for calls. You can allow it in Android Settings.", Toast.LENGTH_LONG).show()
    }
    // Opens the account that has this chat, if it isn't open already. Never during a call: that would end it.
    fun openAccountFor(roomId: String): Boolean {
        val a = app.accounts.accountFor(roomId) ?: return app.accounts.session.value != null
        if (a.session !== app.accounts.session.value) {
            if (nav.stack.any { it is Screen.Call }) return false
            app.accounts.switchTo(a.key)
            nav.reset(Screen.Home)
        }
        return true
    }
    val callStarter = remember {
        CallStarter { roomId, video, join ->
            if (nav.stack.any { it is Screen.Call }) return@CallStarter
            pendingCall = Screen.Call(roomId, video, join)
            callPermissions.launch(social.peerthings.chat.core.call.Calls.permissionsFor(video))
        }
    }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        nav.answer.collect { a ->
            a ?: return@collect
            nav.answer.value = null
            if (openAccountFor(a.first)) callStarter.start(a.first, a.second, true)
        }
    }

    LaunchedEffect(Unit) {
        if (nav.stack.isEmpty()) {
            val s = app.accounts.restore()
            nav.reset(if (s != null) Screen.Home else Screen.Welcome)
        }
        ready = true
    }

    // Signed out (or account deleted): back to the start.
    LaunchedEffect(session, ready) {
        if (ready && session == null && nav.top?.let { isSignedInScreen(it) } == true) nav.reset(Screen.Welcome)
    }

    // Links from outside the app: invites, people's codes and safety cards.
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        nav.incoming.collect { link ->
            link ?: return@collect
            nav.incoming.value = null
            if (nav.stack.any { it is Screen.Call }) return@collect
            val signedIn = app.accounts.session.value != null
            when (link) {
                // Signed in already: an invite or a safety card adds another server (the Join screen says if it's
                // one this phone is already on).
                is PeerChatLink.Join -> if (signedIn) nav.push(Screen.Join(link)) else { nav.reset(Screen.Welcome); nav.push(Screen.Join(link)) }
                is PeerChatLink.User -> if (signedIn) {
                    val server = link.userId.substringAfter(':')
                    val a = app.accounts.accounts.value.firstOrNull { social.peerthings.chat.core.matrix.AccountService.sameServer(it.server, server) }
                    when {
                        a == null -> Toast.makeText(context, "That person is on $server. You need an invite to join it.", Toast.LENGTH_LONG).show()
                        else -> {
                            if (a.session !== app.accounts.session.value) { app.accounts.switchTo(a.key); nav.reset(Screen.Home) }
                            nav.push(Screen.Person(link.userId))
                        }
                    }
                }
                is PeerChatLink.Card -> if (signedIn) nav.push(Screen.Restore(link)) else { nav.reset(Screen.Welcome); nav.push(Screen.Restore(link)) }
            }
        }
    }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        nav.openRoom.collect { room ->
            room ?: return@collect
            nav.openRoom.value = null
            // During a call the call screen stays on top: leaving it would end the call.
            if (nav.stack.none { it is Screen.Call } && openAccountFor(room)) { nav.reset(Screen.Home); nav.push(Screen.Chat(room)) }
        }
    }

    BackHandler(enabled = nav.stack.size > 1 || (nav.top == Screen.Home && nav.tab != Tab.Chats)) {
        if (nav.stack.size > 1) nav.pop() else nav.tab = Tab.Chats
    }

    val images = remember(session) { Images(session) }
    CompositionLocalProvider(LocalImages provides images, LocalPhotoPicker provides picker, LocalFilePicker provides filePicker, LocalCallStarter provides callStarter) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val top = nav.top
            val s = session
            when {
                !ready || top == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                isSignedInScreen(top) && s != null -> {
                    // Each account gets fresh screen state.
                    key(s) { SignedIn(app, s, top) }
                    // Someone asked to verify with you: offer to open the verification screen.
                    val verify by s.verification.collectAsStateWithLifecycle()
                    val incoming = verify as? social.peerthings.chat.core.model.VerifyStep.Incoming
                    if (incoming != null && top !is Screen.Verify && top !is Screen.Call) {
                        social.peerthings.chat.feature.verify.IncomingVerifyDialog(
                            incoming.name,
                            onOpen = { nav.push(Screen.Verify(incoming.userId, incoming.name)) },
                            onDismiss = { scope.launch { s.cancelVerification() } },
                        )
                    }
                    val ringing by nav.ringing.collectAsStateWithLifecycle()
                    val room = ringing
                    if (room != null && top !is Screen.Call) {
                        // The call may be on another of this phone's servers.
                        val caller = app.accounts.accountFor(room)?.session ?: s
                        val chats by caller.chats.collectAsStateWithLifecycle()
                        val chat = chats.firstOrNull { it.roomId == room }
                        social.peerthings.chat.feature.call.IncomingCallScreen(
                            chat?.name ?: "Someone", chat?.avatarUrl,
                            onAnswer = { video ->
                                social.peerthings.chat.core.call.Calls.cancelIncoming(context)
                                nav.ringing.value = null
                                if (openAccountFor(room)) callStarter.start(room, video, true)
                            },
                            onDecline = { social.peerthings.chat.core.call.Calls.cancelIncoming(context); nav.ringing.value = null },
                        )
                    }
                }
                isSignedInScreen(top) -> Box(Modifier.fillMaxSize())
                else -> SignedOut(app, top)
            }
        }
    }
}

private fun isSignedInScreen(s: Screen) = when (s) {
    Screen.Welcome, Screen.ScanInvite, Screen.ScanCard, is Screen.Join, is Screen.Restore -> false
    else -> true
}

@Composable
private fun SignedOut(app: PeerChatApp, screen: Screen) {
    val nav = app.nav
    val scope = rememberCoroutineScope()
    val picker = LocalPhotoPicker.current
    when (screen) {
        Screen.Welcome -> WelcomeScreen(
            onHaveInvite = { nav.push(Screen.ScanInvite) }, onHaveCard = { nav.push(Screen.Restore(null)) },
            // Signed in already: this is "Add a server", and Back returns to the open account.
            onBack = if (app.accounts.session.value != null) ({ nav.pop() }) else null,
        )

        Screen.ScanInvite -> {
            var error by remember { mutableStateOf<String?>(null) }
            ScanScreen("Scan your invite", "Point the camera at the invite QR code you were sent.", error, onResult = { text ->
                when (val link = PeerChatLink.parse(text)) {
                    is PeerChatLink.Join -> nav.replace(Screen.Join(link))
                    else -> error = "That isn't a PeerChat invite. Invite links start with peerchat://join"
                }
            }, onBack = { nav.pop() }, pasteLabel = "Paste an invite link instead", pasteFieldLabel = "Invite link", pasteTitle = "Paste your invite")
        }

        is Screen.Join -> {
            var state by remember(screen) { mutableStateOf(JoinState()) }
            var photo by remember(screen) { mutableStateOf<Jpeg?>(null) }
            LaunchedEffect(screen) {
                state = runCatching { app.accounts.checkInvite(screen.invite) }.fold(
                    { ok -> state.copy(checking = false, inviteOk = ok, error = if (ok) null else "This invite has been used or has expired. Ask for a new one.") },
                    { e -> state.copy(checking = false, inviteOk = false, error = friendly(e)) },
                )
            }
            JoinScreen(
                state,
                onName = { state = state.copy(name = it.take(60)) },
                onPickPhoto = {
                    picker.pick(512) { jpeg ->
                        photo = jpeg
                        state = state.copy(photo = android.graphics.BitmapFactory.decodeByteArray(jpeg.bytes, 0, jpeg.bytes.size)?.asImageBitmap())
                    }
                },
                onJoin = {
                    state = state.copy(busy = true, error = null)
                    scope.launch {
                        runCatching { app.accounts.signUp(screen.invite, state.name, photo?.bytes) }
                            .onSuccess {
                                nav.reset(Screen.Home)
                                if (!app.prefs.askedNotifications && Build.VERSION.SDK_INT >= 33) nav.push(Screen.NotificationsOptIn)
                            }
                            .onFailure { e -> state = state.copy(busy = false, error = friendly(e)) }
                    }
                },
                onBack = { nav.pop() },
            )
        }

        is Screen.Restore -> {
            var state by remember(screen) { mutableStateOf(RestoreState()) }
            RestoreScreen(
                hasCard = screen.card != null, state = state,
                onScanCard = { nav.push(Screen.ScanCard) },
                onCardText = { text ->
                    when (val link = PeerChatLink.parse(text)) {
                        is PeerChatLink.Card -> nav.replace(Screen.Restore(link))
                        else -> state = state.copy(error = "That text isn't from a PeerChat safety card. Check it and try again.")
                    }
                },
                onPhrase = { state = state.copy(phrase = it, error = null) },
                onSignIn = {
                    val card = screen.card ?: return@RestoreScreen
                    state = state.copy(busy = true, error = null)
                    scope.launch {
                        runCatching { app.accounts.signInWithCard(card, state.phrase) }
                            .onSuccess {
                                nav.reset(Screen.Home)
                                if (!app.prefs.askedNotifications && Build.VERSION.SDK_INT >= 33) nav.push(Screen.NotificationsOptIn)
                            }
                            .onFailure { e -> state = state.copy(busy = false, error = friendly(e)) }
                    }
                },
                onBack = { nav.pop() },
            )
        }

        Screen.ScanCard -> {
            var error by remember { mutableStateOf<String?>(null) }
            ScanScreen("Scan your safety card", "Point the camera at the QR code on your safety card.", error, onResult = { text ->
                when (val link = PeerChatLink.parse(text)) {
                    is PeerChatLink.Card -> { nav.pop(); nav.replace(Screen.Restore(link)) }
                    else -> error = "That isn't a PeerChat safety card."
                }
            }, onBack = { nav.pop() })
        }

        else -> Unit
    }
}

@Composable
fun NotificationsOptInRoute(app: PeerChatApp) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.prefs.notifications = granted
        app.nav.pop()
    }
    NotificationsScreen(
        onAllow = {
            app.prefs.askedNotifications = true
            if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else app.nav.pop()
        },
        onSkip = { app.prefs.askedNotifications = true; app.prefs.notifications = false; app.nav.pop() },
    )
}
