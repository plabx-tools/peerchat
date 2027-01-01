package social.peerthings.chat.ui

import social.peerthings.chat.core.links.PeerChatLink

/** Every screen in the app. The app keeps a simple back stack of these. */
sealed interface Screen {
    // Before signing in
    data object Welcome : Screen
    data object ScanInvite : Screen
    data class Join(val invite: PeerChatLink.Join) : Screen
    data class Restore(val card: PeerChatLink.Card?) : Screen
    data object ScanCard : Screen

    // Signed in
    data object Home : Screen
    data object NotificationsOptIn : Screen
    data class Chat(val roomId: String) : Screen
    data class Person(val userId: String) : Screen
    data object MyCode : Screen
    data object ScanPerson : Screen
    data object NewGroup : Screen
    /** Admins only. */
    data object Invites : Screen
    data object SafetyPhrase : Screen
    data object SafetyCard : Screen
    data object Devices : Screen
    data object Blocked : Screen
    /** A call in this chat. [join] joins one that's already going. */
    data class Call(val roomId: String, val video: Boolean, val join: Boolean) : Screen
    /** Emoji verification with a person (an empty userId means "answer the request someone sent"). */
    data class Verify(val userId: String, val name: String) : Screen
}

/** Chats holds one-to-one chats, Rooms holds group chats. */
enum class Tab(val label: String) { Chats("Chats"), Rooms("Rooms"), People("People"), Settings("Settings") }
