package social.peerthings.chat

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import social.peerthings.chat.core.auth.SecureStore
import social.peerthings.chat.core.auth.SessionStore
import social.peerthings.chat.core.matrix.AccountService
import social.peerthings.chat.core.notify.Notifier
import social.peerthings.chat.core.notify.Prefs
import social.peerthings.chat.ui.Nav

/** Holds the things that live as long as the app: the account, settings and the screen stack. */
class PeerChatApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var accounts: AccountService; private set
    lateinit var prefs: Prefs; private set
    lateinit var notifier: Notifier; private set
    val nav = Nav()

    /** The EFF short word list for safety phrases. */
    val words: List<String> by lazy {
        assets.open("safety_words.txt").bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    override fun onCreate() {
        super.onCreate()
        // Before anything touches the network: the SDK's HTTPS checks need the Android Context.
        runCatching { org.matrix.rustsdk.Android.init(this) }
            .onFailure { android.util.Log.e("PeerChat", "Couldn't give the Matrix SDK the Android context; connections will fail", it) }
        social.peerthings.chat.ui.Files.clearOpened(this)
        accounts = AccountService(this, SessionStore(SecureStore(this)))
        prefs = Prefs(this)
        notifier = Notifier(this, prefs)
        notifier.onRing = { nav.ringing.value = it }
        notifier.isOpen = { it === accounts.session.value }
        notifier.serverOf = { s -> if (accounts.accounts.value.size > 1) s.serverName else null }
        // The open account ended and another took its place: start again from its chats.
        accounts.onSwitched = { scope.launch { nav.reset(social.peerthings.chat.ui.Screen.Home) } }
        // Every account on the phone syncs, so messages and calls come in from all servers.
        scope.launch {
            accounts.accounts.collect { list ->
                list.forEach { a -> runCatching { a.session.start() } }   // does nothing if it's already running
                notifier.watch(scope, list.map { it.session })
            }
        }
    }
}
