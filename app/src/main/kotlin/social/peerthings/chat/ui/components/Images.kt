package social.peerthings.chat.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import social.peerthings.chat.core.matrix.MatrixSession

/** Loads and caches avatars and photo thumbnails from the Matrix server. */
open class Images(private val session: MatrixSession?) {
    private val cache = LruCache<String, ImageBitmap>(120)

    open fun cached(key: String, size: Int): ImageBitmap? = cache.get("$key@$size")

    open suspend fun avatar(mxcUrl: String, size: Int): ImageBitmap? = load(mxcUrl, size) { session?.thumbnail(mxcUrl, size) }

    open suspend fun media(mediaJson: String, size: Int): ImageBitmap? = load(mediaJson, size) { session?.mediaThumbnail(mediaJson, size) }

    private suspend fun load(key: String, size: Int, fetch: suspend () -> ByteArray?): ImageBitmap? {
        cached(key, size)?.let { return it }
        val bytes = fetch() ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() ?: return null
        cache.put("$key@$size", bmp)
        return bmp
    }
}

val LocalImages = staticCompositionLocalOf { Images(null) }
