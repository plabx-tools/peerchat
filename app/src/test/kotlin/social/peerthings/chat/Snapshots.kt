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

    @Test fun join() = shot("join") { JoinScreen(JoinState(name = "Rosa Delgado", checking = false, inviteOk = true), {}, {}, {}, {}) }

    @Test fun chats() = shot("chats") { home(Tab.Chats) }
    @Test fun chatsDark() = shot("chats_dark", dark = true) { home(Tab.Chats) }

    @Test fun chat() = shot("chat") { ChatScreen(chatState, NoChatActions, now = NOW) }
    @Test fun chatDark() = shot("chat_dark", dark = true) { ChatScreen(chatState, NoChatActions, now = NOW) }

    @Test fun people() = shot("people") { home(Tab.People) }

    @Test fun settings() = shot("settings") { home(Tab.Settings) }

    @Test fun myCode() = shot("my_code") { MyCodeScreen("Rosa Delgado", null, PeerChatLink.user("@rosa-delgado-k3f9:chat.example.org"), {}) }

    @Test fun safetyPhrase() = shot("safety_phrase") {
        SafetyPhraseScreen(
            SafetyPhraseState(isSet = false, phrase = "canal maple thump oyster lilac briskly", step = SafetyPhraseState.Step.Show),
            {}, {}, {}, {}, {}, {},
        )
    }

    @Composable
    private fun home(tab: Tab) = HomeFrame(tab, unread = 2, onTab = {}) {
        when (tab) {
            Tab.Chats -> ChatsScreen(chats, {}, {}, {}, {}, now = NOW)
            Tab.People -> PeopleScreen(PeopleState(everyone = people, loading = false, isAdmin = true), {}, {}, {}, {}, {}, {})
            Tab.Settings -> SettingsScreen(
                SettingsState(MyProfile("@rosa:chat.example.org", "Rosa Delgado", null), safetyPhraseSet = true, version = "0.1.0", serverName = "chat.example.org"),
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

        object NoChatActions : ChatActions {
            override fun back() = Unit
            override fun draft(text: String) = Unit
            override fun send() = Unit
            override fun pickPhoto() = Unit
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
            override fun notifications(on: Boolean) = Unit
            override fun sound(on: Boolean) = Unit
            override fun safetyPhrase() = Unit
            override fun safetyCard() = Unit
            override fun devices() = Unit
            override fun blocked() = Unit
            override fun signOut() = Unit
            override fun deleteAccount() = Unit
        }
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
