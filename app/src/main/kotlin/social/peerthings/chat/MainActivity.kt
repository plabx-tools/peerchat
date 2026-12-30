package social.peerthings.chat

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import social.peerthings.chat.core.links.PeerChatLink
import social.peerthings.chat.ui.PeerChatRoot
import social.peerthings.chat.ui.theme.PeerChatTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as PeerChatApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent { PeerChatTheme { PeerChatRoot(app) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() { super.onStart(); app.notifier.inForeground = true }
    override fun onStop() { app.notifier.inForeground = false; super.onStop() }

    private fun handle(intent: Intent?) {
        intent ?: return
        intent.dataString?.let { PeerChatLink.parse(it) }?.let { app.nav.incoming.value = it }
        intent.getStringExtra(EXTRA_ROOM)?.let { app.nav.openRoom.value = it }
    }

    companion object { const val EXTRA_ROOM = "room" }
}
