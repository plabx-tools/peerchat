package social.peerthings.chat.ui

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import social.peerthings.chat.PeerChatApp
import social.peerthings.chat.core.call.CallService
import social.peerthings.chat.core.call.Calls
import social.peerthings.chat.core.matrix.CallWidget
import social.peerthings.chat.core.matrix.MatrixSession
import social.peerthings.chat.feature.call.CallBar
import social.peerthings.chat.feature.call.LeaveCallDialog

/**
 * A call: Element Call from the app's assets in a WebView, talking to the SDK's widget driver. Messages from the page
 * reach us only through a listener restricted to the asset origin; messages from the SDK are posted into the page.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CallRoute(app: PeerChatApp, session: MatrixSession, roomId: String, video: Boolean, join: Boolean) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val chats by session.chats.collectAsState()
    val name = chats.firstOrNull { it.roomId == roomId }?.name ?: "PeerChat"
    var widget by remember { mutableStateOf<CallWidget?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var speaker by remember { mutableStateOf(video) }
    var askLeave by remember { mutableStateOf(false) }

    fun leave() { app.nav.pop() }

    LaunchedEffect(roomId) {
        runCatching { session.openCall(roomId, video, join, dark) }
            .onSuccess { widget = it }
            .onFailure { e -> Toast.makeText(context, friendly(e), Toast.LENGTH_LONG).show(); leave() }
    }
    // Messages from the SDK to the page.
    LaunchedEffect(widget, webView) {
        val w = widget ?: return@LaunchedEffect
        val view = webView ?: return@LaunchedEffect
        while (true) {
            val message = w.receive() ?: break
            withContext(Dispatchers.Main) { view.evaluateJavascript("window.postMessage($message, '*')", null) }
        }
    }
    // "Hang up" in the notification.
    LaunchedEffect(Unit) {
        val start = app.nav.hangUp.value
        app.nav.hangUp.collect { if (it != start) leave() }
    }
    DisposableEffect(Unit) {
        CallService.start(context, name, video)
        val audio = context.getSystemService(AudioManager::class.java)
        val oldMode = audio.mode
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        onDispose {
            widget?.close()
            webView?.destroy()
            route(audio, speaker = false, reset = true)
            audio.mode = oldMode
            CallService.stop(context)
        }
    }
    LaunchedEffect(speaker) { route(context.getSystemService(AudioManager::class.java), speaker, reset = false) }
    BackHandler { askLeave = true }

    Column(Modifier.fillMaxSize()) {
        CallBar(name, speaker, onSpeaker = { speaker = !speaker }, onLeave = { askLeave = true })
        Box(Modifier.weight(1f).navigationBarsPadding(), contentAlignment = Alignment.Center) {
            val w = widget
            if (w == null) CircularProgressIndicator()
            else AndroidView(factory = { ctx -> callWebView(ctx, w, onClose = { leave() }).also { webView = it } }, modifier = Modifier.fillMaxSize())
        }
    }
    if (askLeave) LeaveCallDialog(onLeave = { askLeave = false; leave() }, onStay = { askLeave = false })
}

private fun route(audio: AudioManager, speaker: Boolean, reset: Boolean) {
    if (Build.VERSION.SDK_INT >= 31) {
        if (reset) { audio.clearCommunicationDevice(); return }
        val want = if (speaker) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        // A headset or Bluetooth device, if connected, wins over the earpiece.
        val devices = audio.availableCommunicationDevices
        val pick = devices.firstOrNull { !speaker && it.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) }
            ?: devices.firstOrNull { it.type == want }
        pick?.let { audio.setCommunicationDevice(it) }
    } else {
        @Suppress("DEPRECATION")
        audio.isSpeakerphoneOn = speaker && !reset
    }
}

/** Outside services the bundled Element Call can reach for optional extras. None are needed for a call. */
private val BLOCKED_HOSTS = listOf("posthog.com", "sentry.io", "googleapis.com", "google.com", "recaptcha.net", "element.io", "element.dev", "matrix.org")

/** Forwards widget API messages from the page (requests from Element Call, and its replies to the SDK). */
private const val BRIDGE = """
window.addEventListener('message', function (event) {
  var d = event.data;
  if (!d || typeof d !== 'object') return;
  if ((d.response && d.api === 'toWidget') || (!d.response && d.api === 'fromWidget')) {
    peerchat.postMessage(JSON.stringify(d));
  }
});
"""

@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
private fun callWebView(context: Context, widget: CallWidget, onClose: () -> Unit): WebView {
    val assets = WebViewAssetLoader.Builder()
        .setDomain(Calls.ASSET_HOST)
        .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()
    val origin = setOf(Calls.ORIGIN)
    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                // Keep calls inside the group's own network: no analytics, crash reports or downloaded add-ons.
                val host = request.url.host.orEmpty()
                if (BLOCKED_HOSTS.any { host == it || host.endsWith(".$it") }) {
                    return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                }
                return assets.shouldInterceptRequest(request.url)
            }
            // Links inside the call never navigate the call page away.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.host != Calls.ASSET_HOST
        }
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                // Only the bundled call page gets the microphone and camera.
                if (request.origin == Uri.parse(Calls.ORIGIN + "/") || request.origin.host == Calls.ASSET_HOST) {
                    request.grant(request.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }.toTypedArray())
                } else request.deny()
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addWebMessageListener(this, "peerchat", origin) { _, message, _, _, _ ->
                val text = message.data ?: return@addWebMessageListener
                val action = runCatching { JSONObject(text).optString("action") }.getOrDefault("")
                widget.send(text)
                if (action == "im.vector.hangup" || action == "io.element.close") onClose()
            }
            WebViewCompat.addDocumentStartJavaScript(this, BRIDGE, origin)
            loadUrl(widget.url)
        } else {
            Toast.makeText(context, "Calls need a newer Android System WebView. Update it from the Play Store.", Toast.LENGTH_LONG).show()
            onClose()
        }
    }
}
