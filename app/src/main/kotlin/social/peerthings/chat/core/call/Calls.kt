package social.peerthings.chat.core.call

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import social.peerthings.chat.MainActivity
import social.peerthings.chat.PeerChatApp
import social.peerthings.chat.R

/**
 * Voice and video calls use MatrixRTC through Element Call, which ships inside the APK (the element-call-embedded
 * package) and is served to the WebView from the app's own assets. Nothing is loaded from an outside website, and the
 * call's media goes through the LiveKit server of the group's own private network.
 */
object Calls {
    /** The WebView serves the app's assets at this address (WebViewAssetLoader's reserved domain). */
    const val ASSET_HOST = "appassets.androidplatform.net"
    const val ORIGIN = "https://$ASSET_HOST"
    const val EMBEDDED_URL = "$ORIGIN/element-call/index.html"

    const val CHANNEL_RING = "calls_ring"
    const val CHANNEL_ONGOING = "calls_ongoing"
    const val CHANNEL_STARTED = "calls_started"
    const val RING_ID = 20
    const val ONGOING_ID = 21
    const val STARTED_ID = 22

    fun permissionsFor(video: Boolean): Array<String> =
        if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA) else arrayOf(Manifest.permission.RECORD_AUDIO)

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ONGOING, "Call in progress", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_STARTED, "Group calls", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun activity(context: Context, code: Int, build: Intent.() -> Unit) = PendingIntent.getActivity(
        context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).apply(build),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun broadcast(context: Context, code: Int, action: String) = PendingIntent.getBroadcast(
        context, code, Intent(context, CallActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** "Mary is calling" with Answer and Decline. Shown while PeerChat is running (push for a closed app comes later). */
    fun showIncoming(context: Context, roomId: String, caller: String) {
        if (!canNotify(context)) return
        createChannels(context)
        val answer = activity(context, 1) { putExtra(MainActivity.EXTRA_ANSWER, roomId) }
        val decline = broadcast(context, 2, CallActionReceiver.DECLINE)
        val full = activity(context, 3) { putExtra(MainActivity.EXTRA_ROOM, roomId) }
        val n = NotificationCompat.Builder(context, CHANNEL_RING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(caller)
            .setContentText("PeerChat call")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setTimeoutAfter(45_000)
            .setFullScreenIntent(full, true)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(Person.Builder().setName(caller).setImportant(true).build(), decline, answer))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(RING_ID, n) }
    }

    fun cancelIncoming(context: Context) = NotificationManagerCompat.from(context).cancel(RING_ID)

    /** "Call started in Garden club" for group chats. */
    fun showStarted(context: Context, roomId: String, chatName: String) {
        if (!canNotify(context)) return
        createChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_STARTED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PeerChat")
            .setContentText("A call started in $chatName")
            .setContentIntent(activity(context, roomId.hashCode()) { putExtra(MainActivity.EXTRA_ROOM, roomId) })
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(roomId, STARTED_ID, n) }
    }

    fun ongoing(context: Context, chatName: String): Notification {
        createChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Call in $chatName")
            .setContentText("Tap to go back to the call")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(activity(context, 4) { })
            .addAction(0, "Hang up", broadcast(context, 5, CallActionReceiver.HANG_UP))
            .build()
    }
}

/** Keeps the call running (microphone, camera) when PeerChat goes to the background, and shows "Call in …". */
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val name = intent?.getStringExtra(EXTRA_NAME) ?: "PeerChat"
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val type = if (Build.VERSION.SDK_INT >= 30) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or (if (video) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        } else 0
        runCatching { ServiceCompat.startForeground(this, Calls.ONGOING_ID, Calls.ongoing(this, name), type) }
            .onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val EXTRA_NAME = "name"
        private const val EXTRA_VIDEO = "video"

        fun start(context: Context, chatName: String, video: Boolean) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, CallService::class.java).putExtra(EXTRA_NAME, chatName).putExtra(EXTRA_VIDEO, video))
            }
        }

        fun stop(context: Context) { context.stopService(Intent(context, CallService::class.java)) }
    }
}

/** Decline (incoming) and Hang up (ongoing) from the notifications. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PeerChatApp
        when (intent.action) {
            DECLINE -> { Calls.cancelIncoming(context); app.nav.ringing.value = null }
            HANG_UP -> app.nav.hangUp.value = app.nav.hangUp.value + 1
        }
    }

    companion object {
        const val DECLINE = "social.peerthings.chat.DECLINE_CALL"
        const val HANG_UP = "social.peerthings.chat.HANG_UP"
    }
}
