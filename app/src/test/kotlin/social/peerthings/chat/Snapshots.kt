package social.peerthings.chat

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import org.junit.Rule
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Test
import social.peerthings.chat.core.links.PeerChatLink
import social.peerthings.chat.core.model.ChatItem
import social.peerthings.chat.feature.people.PersonScreen
import social.peerthings.chat.core.model.IdentityWarning
import social.peerthings.chat.core.model.VerifyStep
import social.peerthings.chat.feature.verify.VerifyScreen
import social.peerthings.chat.feature.settings.SafetyCardScreen
import social.peerthings.chat.feature.call.IncomingCallScreen
import social.peerthings.chat.core.model.Encryption
import social.peerthings.chat.core.model.ChatSummary
import social.peerthings.chat.core.model.MessageBody
import social.peerthings.chat.core.model.MyProfile
import social.peerthings.chat.core.model.Person
import social.peerthings.chat.core.model.Reaction
import social.peerthings.chat.core.model.ReplyPreview
import social.peerthings.chat.feature.chat.ChatActions
import social.peerthings.chat.feature.chat.ChatScreen
import social.peerthings.chat.feature.chat.ChatScreenState
import social.peerthings.chat.feature.chats.ChatsScreen
import social.peerthings.chat.feature.onboarding.JoinScreen
import social.peerthings.chat.feature.onboarding.JoinState
import social.peerthings.chat.feature.onboarding.ScanScreen
import social.peerthings.chat.feature.onboarding.WelcomeScreen
import social.peerthings.chat.feature.people.MyCodeScreen
import social.peerthings.chat.feature.people.PeopleScreen
import social.peerthings.chat.feature.people.PeopleState
import social.peerthings.chat.feature.settings.SafetyPhraseScreen
import social.peerthings.chat.feature.settings.SafetyPhraseState
import social.peerthings.chat.feature.settings.SettingsActions
import social.peerthings.chat.feature.settings.SettingsScreen
import social.peerthings.chat.feature.settings.SettingsState
import social.peerthings.chat.ui.HomeFrame
import social.peerthings.chat.ui.components.ServerChoice
import social.peerthings.chat.core.update.Update
import social.peerthings.chat.feature.settings.UpdateCheck
import social.peerthings.chat.feature.admin.InvitesActions
import social.peerthings.chat.feature.admin.InvitesScreen
import social.peerthings.chat.feature.admin.InvitesState
import social.peerthings.chat.core.model.Invite
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.requiredHeight
import social.peerthings.chat.ui.Tab
import social.peerthings.chat.ui.theme.PeerChatTheme

/**
 * Pictures of the real screens with made-up people, for the website and to catch accidental UI changes.
 * Record with: ./gradlew recordPaparazziDebug   (images land in app/src/test/snapshots/images)
 */
class Snapshots {
    @get:Rule
    val paparazzi = siteShotsDir()?.let {
        Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, theme = THEME, showSystemUi = false, snapshotHandler = FullSizeWriter(it))
    } ?: Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, theme = THEME, showSystemUi = false)

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) =
        paparazzi.snapshot(name) { PeerChatTheme(dark = dark) { content() } }

    @Test fun welcome() = shot("welcome") { WelcomeScreen({}, {}) }
    @Test fun addServer() = shot("add_server") { WelcomeScreen({}, {}, onBack = {}) }

    @Test fun pasteInvite() = shot("paste_invite") {
        ScanScreen("Scan your invite", "Point the camera at the invite QR code you were sent.", null, {}, {},
            pasteLabel = "Paste an invite link instead", pasteFieldLabel = "Invite link", startPasting = true, pasteTitle = "Paste your invite")
    }

    @Test fun join() = shot("join") { JoinScreen(JoinState(name = "Rosa Delgado", checking = false, inviteOk = true), {}, {}, {}, {}) }

    @Test fun chats() = shot("chats") { home(Tab.Chats) }
    @Test fun chatsDark() = shot("chats_dark", dark = true) { home(Tab.Chats) }
    @Test fun rooms() = shot("rooms") { home(Tab.Rooms) }
    /** Signed in to three servers: the switcher at the top, with a dot for news on another server. */
    @Test fun chatsServers() = shot("chats_servers") { home(Tab.Chats, servers) }
    @Test fun settingsServers() = shot("settings_servers") {
        SettingsScreen(
            SettingsState(MyProfile("@rosa:riverside.example", "Rosa Delgado", null), safetyPhraseSet = true, version = "1.0.7",
                serverName = "riverside.example", servers = servers),
            NoSettingsActions,
        )
    }
    @Test fun noRooms() = shot("no_rooms") { HomeFrame(Tab.Rooms, emptyMap(), {}) { ChatsScreen(emptyList(), {}, {}, {}, {}, now = NOW, rooms = true) } }

    @Test fun chat() = shot("chat") { ChatScreen(chatState, NoChatActions, now = NOW) }
    @Test fun chatDark() = shot("chat_dark", dark = true) { ChatScreen(chatState, NoChatActions, now = NOW) }

    @Test fun chatFile() = shot("chat_file") { ChatScreen(fileChatState, NoChatActions, now = NOW) }
    @Test fun chatNotEncrypted() = shot("chat_not_encrypted") { ChatScreen(fileChatState.copy(name = "Old book club", items = fileChatState.items.take(3), encryption = Encryption.Off), NoChatActions, now = NOW) }

    @Test fun chatCall() = shot("chat_call") { ChatScreen(chatState.copy(name = "Mary Lopez", isGroup = false, items = chatState.items.take(4), callActive = true), NoChatActions, now = NOW) }
    @Test fun incomingCall() = shot("incoming_call") { IncomingCallScreen("Mary Lopez", null, {}, {}) }

    @Test fun safetyCard() = shot("safety_card") { SafetyCardScreen("Rosa Delgado", "your group's network", PeerChatLink.card("your-network.example", "@rosa-delgado-k3f9:your-network.example"), {}, {}) }

    @Test fun verifyEmojis() = shot("verify_emojis") {
        VerifyScreen("Mary", VerifyStep.Emojis("Mary", listOf("🐶" to "Dog", "🔑" to "Key", "🌵" to "Cactus", "🎸" to "Guitar", "🚀" to "Rocket", "🍎" to "Apple", "🎈" to "Balloon")), {}, {}, {}, {}, {})
    }
    @Test fun verifyIntro() = shot("verify_intro") { VerifyScreen("Mary", VerifyStep.Idle, {}, {}, {}, {}, {}) }
    @Test fun person() = shot("person") { PersonScreen(Person("@mary:x", "Mary Lopez", null), isBlocked = false, busy = false, onMessage = {}, onBlock = {}, onBack = {}, verified = false) }
    @Test fun personVerified() = shot("person_verified") { PersonScreen(Person("@mary:x", "Mary Lopez", null), isBlocked = false, busy = false, onMessage = {}, onBlock = {}, onBack = {}, verified = true) }
    @Test fun chatKeyChanged() = shot("chat_key_changed") {
        ChatScreen(chatState.copy(name = "Mary Lopez", isGroup = false, items = chatState.items.take(4), identityWarnings = listOf(IdentityWarning("@mary:x", "Mary Lopez", wasVerified = false))), NoChatActions, now = NOW)
    }

    @Test fun people() = shot("people") { home(Tab.People) }

    @Test fun settings() = shot("settings") { home(Tab.Settings) }
    /** The bottom of Settings for a server admin: the Admin and About sections. */
    @Test fun settingsAdmin() = shot("settings_admin") {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().wrapContentHeight(androidx.compose.ui.Alignment.Bottom, unbounded = true),
        ) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredHeight(androidx.compose.ui.unit.Dp(1500f))) { SettingsScreen(
            SettingsState(MyProfile("@rosa:chat.example.org", "Rosa Delgado", null), safetyPhraseSet = true, version = "1.0.5", isAdmin = true),
            NoSettingsActions,
        ) } }
    }
    @Test fun invites() = shot("invites") { InvitesScreen(InvitesState(open = openInvites, loading = false), NoInvitesActions, now = NOW) }
    @Test fun inviteMade() = shot("invite_made") {
        InvitesScreen(InvitesState(open = openInvites, loading = false, made = invite("Pq4nV9eYt2Wd", 3)), NoInvitesActions, now = NOW)
    }
    @Test fun invitesLocked() = shot("invites_locked") { InvitesScreen(InvitesState(loading = false, lockedOut = true), NoInvitesActions, now = NOW) }
    @Test fun settingsUpdate() = shot("settings_update") {
        SettingsScreen(
            SettingsState(MyProfile("@rosa:chat.example.org", "Rosa Delgado", null), safetyPhraseSet = true, version = "1.0.3",
                update = UpdateCheck.Available(Update("1.0.4", "https://example.org/releases/v1.0.4", null))),
            NoSettingsActions,
        )
    }

    @Test fun myCode() = shot("my_code") { MyCodeScreen("Rosa Delgado", null, PeerChatLink.user("@rosa-delgado-k3f9:your-network.example"), {}) }

    @Test fun safetyPhrase() = shot("safety_phrase") {
        SafetyPhraseScreen(
            SafetyPhraseState(isSet = false, phrase = "canal maple thump oyster lilac briskly", step = SafetyPhraseState.Step.Show),
            {}, {}, {}, {}, {}, {},
        )
    }

    private val servers = listOf(
        ServerChoice("a", "riverside.example", 2, open = true),
        ServerChoice("t", "maplegarden.example", 1, open = false),
        ServerChoice("x", "harborclub.example", 0, open = false),
    )

    @Composable
    private fun home(tab: Tab, servers: List<ServerChoice> = emptyList()) = HomeFrame(tab, badges = mapOf(Tab.Chats to 1, Tab.Rooms to 1), onTab = {}, servers = servers) {
        when (tab) {
            Tab.Chats -> ChatsScreen(chats.filter { it.isDirect }, {}, {}, {}, {}, now = NOW)
            Tab.Rooms -> ChatsScreen(chats.filterNot { it.isDirect }, {}, {}, {}, {}, now = NOW, rooms = true)
            Tab.People -> PeopleScreen(PeopleState(everyone = people, loading = false), {}, {}, {}, {}, {})
            Tab.Settings -> SettingsScreen(
                SettingsState(MyProfile("@rosa:chat.example.org", "Rosa Delgado", null), safetyPhraseSet = true, version = "1.0.0", serverName = "your group's network"),
                NoSettingsActions,
            )
        }
    }

    private companion object {
        const val THEME = "android:Theme.Material.Light.NoActionBar"

        /** ./gradlew testDebugUnitTest --tests '*Snapshots*' -PsiteShots=/some/dir  writes the PNGs for the website. */
        fun siteShotsDir(): File? = System.getProperty("peerchat.siteShots")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }

        // 30 Dec 2026, 16:20 local-ish: fixed so pictures don't change from day to day.
        const val NOW = 1_798_647_600_000L
        const val MIN = 60_000L

        val people = listOf(
            Person("@ana:x", "Ana Ruiz", null),
            Person("@ben:x", "Ben Okafor", null),
            Person("@chloe:x", "Chloe Martin", null),
            Person("@david:x", "David Kim", null),
            Person("@grace:x", "Grace Whitfield", null),
            Person("@james:x", "James Carter", null),
            Person("@lena:x", "Lena Novak", null),
            Person("@mary:x", "Mary Lopez", null),
            Person("@sam:x", "Sam Patel", null),
        )

        val chats = listOf(
            ChatSummary("!i", "Ana Ruiz", null, null, NOW - 4 * MIN, 0, isDirect = true, isInvite = true, inviterName = "Ana Ruiz"),
            ChatSummary("!g", "Garden club", null, "Mary: Bring gloves, the soil is still wet", NOW - 12 * MIN, 3, isDirect = false, isInvite = false, memberCount = 8),
            ChatSummary("!m", "Mary Lopez", null, "See you at 9 then!", NOW - 55 * MIN, 0, isDirect = true, isInvite = false),
            ChatSummary("!j", "James Carter", null, "Photo", NOW - 3 * 60 * MIN, 0, isDirect = true, isInvite = false),
            ChatSummary("!f", "Family", null, "Grace: Happy new year everyone 🎉", NOW - 26 * 60 * MIN, 0, isDirect = false, isInvite = false, memberCount = 5),
            ChatSummary("!b", "Ben Okafor", null, "You: Thanks, got it", NOW - 4 * 24 * 60 * MIN, 0, isDirect = true, isInvite = false),
        )

        private fun msg(
            key: String, from: String, mine: Boolean, minsAgo: Long, text: String,
            reactions: List<Reaction> = emptyList(), reply: ReplyPreview? = null,
        ) = ChatItem.Message(
            key = key, eventId = "\$$key", senderId = "@${from.lowercase()}:x", senderName = from, senderAvatarUrl = null,
            isMine = mine, timestamp = NOW - minsAgo * MIN, body = MessageBody.Text(text), reactions = reactions, replyTo = reply,
        )

        val chatState = ChatScreenState(
            name = "Garden club",
            avatarUrl = null,
            isGroup = true,
            items = listOf(
                ChatItem.Day("d1", NOW - 90 * MIN),
                ChatItem.System("s1", "Sam joined"),
                msg("1", "Mary", false, 80, "Morning all! Planting day is still on for Saturday 🌱"),
                msg("2", "James", false, 74, "I'll bring the seedlings from the greenhouse"),
                msg("3", "Rosa", true, 70, "Great. I can do the watering rota for January", reactions = listOf(Reaction("👍", 3, false), Reaction("❤️", 1, false))),
                msg("4", "Sam", false, 31, "Hi everyone, thanks for having me. What time do we start?"),
                msg("5", "Rosa", true, 28, "Welcome Sam! We start at 9", reply = ReplyPreview("Sam", "What time do we start?")),
                msg("6", "Mary", false, 12, "Bring gloves, the soil is still wet", reactions = listOf(Reaction("😂", 2, true))),
            ),
            draft = "",
        )

        val fileChatState = ChatScreenState(
            name = "Garden club",
            avatarUrl = null,
            isGroup = true,
            items = listOf(
                ChatItem.Day("d1", NOW - 40 * MIN),
                msg("1", "Mary", false, 38, "Here's the planting plan for Saturday"),
                ChatItem.Message(
                    key = "f1", eventId = "\$f1", senderId = "@mary:x", senderName = "Mary", senderAvatarUrl = null, isMine = false,
                    timestamp = NOW - 37 * MIN, body = MessageBody.File("Planting plan.pdf", "{}", "application/pdf", 842_000),
                    reactions = listOf(Reaction("🙏", 2, false)),
                ),
                msg("2", "Rosa", true, 20, "Thanks! I've added the watering rota"),
                ChatItem.Message(
                    key = "f2", eventId = "\$f2", senderId = "@rosa:x", senderName = "Rosa", senderAvatarUrl = null, isMine = true,
                    timestamp = NOW - 19 * MIN, body = MessageBody.File("Watering rota.xlsx", "{}", null, 24_000),
                ),
            ),
        )

        object NoChatActions : ChatActions {
            override fun back() = Unit
            override fun draft(text: String) = Unit
            override fun send() = Unit
            override fun pickPhoto() = Unit
            override fun pickFile() = Unit
            override fun openFile(message: ChatItem.Message) = Unit
            override fun turnOnEncryption() = Unit
            override fun call(video: Boolean) = Unit
            override fun joinCall() = Unit
            override fun acceptIdentity(userId: String) = Unit
            override fun verifyPerson(userId: String) = Unit
            override fun reply(message: ChatItem.Message?) = Unit
            override fun react(message: ChatItem.Message, key: String) = Unit
            override fun copy(message: ChatItem.Message) = Unit
            override fun delete(message: ChatItem.Message) = Unit
            override fun loadOlder() = Unit
            override fun openInfo() = Unit
        }

        object NoSettingsActions : SettingsActions {
            override fun changePhoto() = Unit
            override fun rename(name: String) = Unit
            override fun myCode() = Unit
            override fun switchServer(key: String) = Unit
            override fun addServer() = Unit
            override fun notifications(on: Boolean) = Unit
            override fun sound(on: Boolean) = Unit
            override fun safetyPhrase() = Unit
            override fun safetyCard() = Unit
            override fun devices() = Unit
            override fun blocked() = Unit
            override fun signOut() = Unit
            override fun deleteAccount() = Unit
            override fun checkForUpdates() = Unit
            override fun download(update: Update) = Unit
            override fun whatsNew(update: Update) = Unit
            override fun invites() = Unit
        }

        object NoInvitesActions : InvitesActions {
            override fun days(days: Int) = Unit
            override fun make() = Unit
            override fun share(invite: Invite) = Unit
            override fun done() = Unit
            override fun cancel(invite: Invite) = Unit
            override fun back() = Unit
        }

        private fun invite(code: String, days: Int) =
            Invite(code, PeerChatLink.join("your-network.example", code), NOW + days * 24 * 60 * MIN, 1, 0)

        val openInvites = listOf(invite("k3f9TQ2mXbLp", 1), invite("Hw7cR2pZq8sN", 3))
    }
}

/** Saves each picture to a folder under its plain name (chat.png, people.png…), ready for the website. Paparazzi caps images at 1000px. */
private class FullSizeWriter(private val dir: File) : SnapshotHandler {
    override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int) = object : SnapshotHandler.FrameHandler {
        override fun handle(image: BufferedImage) { ImageIO.write(image, "png", File(dir, "${snapshot.name}.png")) }
        override fun close() = Unit
    }
    override fun close() = Unit
}
