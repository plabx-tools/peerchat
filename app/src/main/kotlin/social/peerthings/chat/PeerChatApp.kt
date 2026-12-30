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
        social.peerthings.chat.ui.Files.clearOpened(this)
        accounts = AccountService(this, SessionStore(SecureStore(this)))
        prefs = Prefs(this)
        notifier = Notifier(this, prefs)
        notifier.onRing = { nav.ringing.value = it }
        // Start syncing whenever an account is open; stop notifications when it's closed.
        scope.launch {
            accounts.session.collect { s ->
                if (s == null) notifier.stop()
                else {
                    runCatching { s.start() }
                    notifier.watch(scope, s)
                }
            }
        }
    }
}
