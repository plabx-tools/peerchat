package social.peerthings.chat.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.core.content.FileProvider
import social.peerthings.chat.ui.components.qrBitmap
import java.io.File

object Sharing {
    fun text(context: Context, text: String, title: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, title))
    }

    fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("PeerChat", text))
    }

    /** Draws the safety card as a picture the person can save to their files or print from the share menu. */
    fun safetyCard(context: Context, name: String, server: String, link: String) {
        val w = 1200; val h = 1600
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F7A6D.toInt(); textSize = 72f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f; textAlign = Paint.Align.CENTER }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF444444.toInt(); textSize = 36f; textAlign = Paint.Align.CENTER }
        c.drawText("PeerChat safety card", w / 2f, 150f, title)
        c.drawText(name, w / 2f, 240f, body)
        c.drawText(server, w / 2f, 300f, small)
        val qr = qrBitmap(link)
        c.drawBitmap(qr, null, Rect(200, 360, 1000, 1160), null)
        c.drawText("To sign in on a new phone: open PeerChat,", w / 2f, 1260f, small)
        c.drawText("tap “I have a safety card”, scan this code,", w / 2f, 1310f, small)
        c.drawText("then type your six-word safety phrase.", w / 2f, 1360f, small)
        c.drawText("Keep your phrase somewhere else, not with this card.", w / 2f, 1460f, small)

        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "peerchat-safety-card.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Save or print your safety card"))
    }
}
