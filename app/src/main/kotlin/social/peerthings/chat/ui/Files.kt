package social.peerthings.chat.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Files people send and open. Sending copies the chosen file into the app's cache under its real name (the SDK
 * uses the file name as the name people see), then the SDK encrypts and uploads it. Opening saves the decrypted
 * file in cache/shared/files, the only folder other apps may read, and that folder is emptied each time the app starts.
 */
object Files {
    /** Matches a typical Synapse max_upload_size. */
    const val MAX_BYTES = 100L * 1024 * 1024

    class Picked(val file: File, val mimetype: String, val size: Long)

    suspend fun copyForUpload(context: Context, uri: Uri): Picked = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size > MAX_BYTES) error("That file is too big. Files can be up to 100 MB.")
        val dir = File(context.cacheDir, "upload/${UUID.randomUUID()}").apply { mkdirs() }
        val out = File(dir, safeName(name))
        var copied = 0L
        resolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    copied += n
                    if (copied > MAX_BYTES) { output.close(); dir.deleteRecursively(); error("That file is too big. Files can be up to 100 MB.") }
                    output.write(buf, 0, n)
                }
            }
        } ?: error("Couldn't open that file.")
        Picked(out, resolver.getType(uri) ?: mimeFor(name), copied)
    }

    fun openedFile(context: Context, name: String): File =
        File(context.cacheDir, "shared/files/${UUID.randomUUID()}/${safeName(name)}")

    fun open(context: Context, file: File, mimetype: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimetype).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            // No app opens this kind of file: offer to save or share it instead.
            val send = Intent(Intent.ACTION_SEND).setType(mimetype).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, "Save or open ${file.name}"))
        }
    }

    /** Removes files opened earlier, so decrypted copies don't pile up. */
    fun clearOpened(context: Context) {
        File(context.cacheDir, "shared/files").deleteRecursively()
        File(context.cacheDir, "upload").deleteRecursively()
    }

    fun mimeFor(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    /** Keeps the name readable but safe as a single file name. */
    fun safeName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimStart('.')
        return cleaned.take(120).ifBlank { "file" }
    }
}
