package social.peerthings.chat.core.update

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import social.peerthings.chat.core.net.str
import java.net.HttpURLConnection
import java.net.URL

/** A newer PeerChat on the releases page. [apkUrl] is the download for this phone's processor, if there is one. */
data class Update(val version: String, val pageUrl: String, val apkUrl: String?)

/**
 * Asks GitHub for the latest PeerChat release. Only runs when the person taps "Check for updates":
 * nothing is checked in the background, and nothing about the person or their server is sent.
 */
object Updates {
    const val RELEASES_PAGE = "https://github.com/plabx-tools/peerchat/releases"
    private const val LATEST = "https://api.github.com/repos/plabx-tools/peerchat/releases/latest"

    /** The newer release, or null when [current] is already the latest. Throws if GitHub can't be reached. */
    suspend fun check(current: String, abis: List<String> = Build.SUPPORTED_ABIS.toList()): Update? =
        withContext(Dispatchers.IO) {
            val conn = URL(LATEST).openConnection() as HttpURLConnection
            val json = try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "PeerChat")
                val status = conn.responseCode
                if (status == 404) return@withContext null // no release published yet
                if (status !in 200..299) error("GitHub answered $status")
                Json.parseToJsonElement(conn.inputStream.use { it.readBytes().decodeToString() }) as JsonObject
            } finally {
                conn.disconnect()
            }
            fromRelease(json, current, abis)
        }

    /** Turns GitHub's release JSON into an [Update] if its version is newer than [current]. */
    fun fromRelease(release: JsonObject, current: String, abis: List<String>): Update? {
        val tag = release["tag_name"].str() ?: return null
        if (!isNewer(tag, current)) return null
        val assets = (release["assets"] as? JsonArray).orEmpty().mapNotNull { a ->
            val o = a as? JsonObject ?: return@mapNotNull null
            val name = o["name"].str() ?: return@mapNotNull null
            val url = o["browser_download_url"].str() ?: return@mapNotNull null
            name to url
        }.filter { it.first.endsWith(".apk", ignoreCase = true) }
        val apk = abis.firstNotNullOfOrNull { abi -> assets.firstOrNull { it.first.contains(abi) }?.second }
            ?: assets.singleOrNull()?.second
        return Update(tag.trimStart('v', 'V'), release["html_url"].str() ?: RELEASES_PAGE, apk)
    }

    /** "v1.0.10" is newer than "1.0.9". Anything after a dash or plus (like "-beta") is ignored. */
    fun isNewer(tag: String, current: String): Boolean {
        val a = parts(tag)
        val b = parts(current)
        if (a.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parts(v: String): List<Int> =
        v.trim().trimStart('v', 'V').substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
}
