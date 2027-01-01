package social.peerthings.chat.core.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import social.peerthings.chat.MainActivity
import social.peerthings.chat.R
import social.peerthings.chat.core.matrix.MatrixSession

/**
 * Shows "New message from Mary" while PeerChat is running in the background. The message text is never shown.
 * Push notifications for when the app is closed (UnifiedPush) come in a later version.
 */
class Notifier(private val context: Context, private val prefs: Prefs) {
    private val jobs = HashMap<MatrixSession, Job>()
    private val lastUnread = HashMap<String, Int>()
    private val lastCall = HashMap<String, Boolean>()
    /** True for the account on screen. The others show notifications even while PeerChat is open. */
    var isOpen: (MatrixSession) -> Boolean = { true }
    /** The server to name in notifications, when there's more than one account. */
    var serverOf: (MatrixSession) -> String? = { null }
    /** Called with the room that's ringing on this phone, or null when it stops. */
    var onRing: (String?) -> Unit = {}
    private var ringingRoom: String? = null
    @Volatile var inForeground = false

    /** Watches these accounts (all the accounts on the phone), and stops watching any others. */
    fun watch(scope: CoroutineScope, sessions: List<MatrixSession>) {
        if (sessions.isEmpty()) { stop(); return }
        createChannels()
        (jobs.keys - sessions.toSet()).forEach { jobs.remove(it)?.cancel() }
        for (session in sessions) {
            if (session in jobs) continue
            jobs[session] = scope.launch {
                var first = true
                session.chats.collect { chats ->
                    val hidden = !inForeground || !isOpen(session)
                    val on = serverOf(session)?.let { " on $it" } ?: ""
                    for (c in chats) {
                        val before = lastUnread[c.roomId]
                        lastUnread[c.roomId] = c.unread
                        val isNew = (before != null && c.unread > before) || (before == null && !first && (c.unread > 0 || c.isInvite))
                        if (isNew && hidden && prefs.notifications) {
                            show(c.roomId, (if (c.isInvite) "${c.inviterName ?: c.name} invited you to chat" else if (c.isDirect) "New message from ${c.name}" else "New message in ${c.name}") + on)
                        }
                    }
                    calls(chats, first, hidden)
                    first = false
                }
            }
        }
    }

    /**
     * A call starting in a private chat rings this phone; in a group it's a quiet "call started" note. Ringing stops
     * when the call ends or this account joins it (from this phone or another).
     */
    private fun calls(chats: List<social.peerthings.chat.core.model.ChatSummary>, first: Boolean, hidden: Boolean) {
        for (c in chats) {
            val active = c.callActive && !c.inCall && !c.isInvite
            val before = lastCall[c.roomId]
            lastCall[c.roomId] = active
            val started = active && before == false || (active && before == null && !first)
            if (started) {
                if (c.isDirect) {
                    ringingRoom = c.roomId
                    onRing(c.roomId)
                    if (prefs.notifications) social.peerthings.chat.core.call.Calls.showIncoming(context, c.roomId, c.name)
                } else if (hidden && prefs.notifications) {
                    social.peerthings.chat.core.call.Calls.showStarted(context, c.roomId, c.name)
                }
            }
            if (!active && ringingRoom == c.roomId) {
                ringingRoom = null
                onRing(null)
                social.peerthings.chat.core.call.Calls.cancelIncoming(context)
            }
        }
    }

    fun stop() {
        jobs.values.forEach { it.cancel() }; jobs.clear()
        lastUnread.clear(); lastCall.clear()
        ringingRoom = null
        NotificationManagerCompat.from(context).cancelAll()
    }

    fun clear(roomId: String) = NotificationManagerCompat.from(context).cancel(roomId, ID)

    private fun show(roomId: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, roomId.hashCode(),
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROOM, roomId).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, if (prefs.sound) CHANNEL_SOUND else CHANNEL_QUIET)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PeerChat")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(roomId, ID, n) }
    }

    private fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_SOUND, "Messages", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_QUIET, "Messages (silent)", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) }
        )
    }

    private companion object {
        const val ID = 1
        const val CHANNEL_SOUND = "messages"
        const val CHANNEL_QUIET = "messages_quiet"
    }
}

/** Simple on/off choices. Nothing secret lives here. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    var notifications: Boolean
        get() = p.getBoolean("notifications", true)
        set(v) = p.edit().putBoolean("notifications", v).apply()
    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    var askedNotifications: Boolean
        get() = p.getBoolean("asked_notifications", false)
        set(v) = p.edit().putBoolean("asked_notifications", v).apply()
}
