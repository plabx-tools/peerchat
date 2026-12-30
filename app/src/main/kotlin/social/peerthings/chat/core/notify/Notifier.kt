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
    private var job: Job? = null
    private val lastUnread = HashMap<String, Int>()
    @Volatile var inForeground = false

    fun watch(scope: CoroutineScope, session: MatrixSession) {
        job?.cancel()
        lastUnread.clear()
        createChannels()
        job = scope.launch {
            var first = true
            session.chats.collect { chats ->
                for (c in chats) {
                    val before = lastUnread[c.roomId]
                    lastUnread[c.roomId] = c.unread
                    val isNew = (before != null && c.unread > before) || (before == null && !first && (c.unread > 0 || c.isInvite))
                    if (isNew && !inForeground && prefs.notifications) {
                        show(c.roomId, if (c.isInvite) "${c.inviterName ?: c.name} invited you to chat" else if (c.isDirect) "New message from ${c.name}" else "New message in ${c.name}")
                    }
                }
                first = false
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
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
