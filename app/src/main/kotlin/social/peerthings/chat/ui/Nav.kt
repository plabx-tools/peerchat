package social.peerthings.chat.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import social.peerthings.chat.core.links.PeerChatLink

/** A plain back stack. It lives in the Application, so turning the phone doesn't lose your place. */
class Nav {
    val stack = mutableStateListOf<Screen>()
    var tab by mutableStateOf(Tab.Chats)

    /** A peerchat:// link the app was opened with, waiting to be handled. */
    val incoming = MutableStateFlow<PeerChatLink?>(null)
    /** A chat to open, from tapping a notification. */
    val openRoom = MutableStateFlow<String?>(null)
    /** A private chat whose call is ringing on this phone, or null. */
    val ringing = MutableStateFlow<String?>(null)
    /** A call to answer, from the incoming-call notification: room ID and whether to turn the camera on. */
    val answer = MutableStateFlow<Pair<String, Boolean>?>(null)
    /** Bumped when "Hang up" is tapped in the call notification. */
    val hangUp = MutableStateFlow(0)

    val top: Screen? get() = stack.lastOrNull()

    fun push(s: Screen) { if (top != s) stack.add(s) }

    fun pop(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false

    fun replace(s: Screen) { if (stack.isNotEmpty()) stack[stack.lastIndex] = s else stack.add(s) }

    fun reset(vararg s: Screen) { stack.clear(); stack.addAll(s); tab = Tab.Chats }
}
