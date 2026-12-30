package social.peerthings.chat.core.links

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * The three kinds of PeerChat link, used in QR codes and shared links:
 *  - peerchat://join?s=SERVER&code=CODE   an invite to sign up
 *  - peerchat://u?id=@user:server          a person's code ("My code")
 *  - peerchat://card?s=SERVER&u=@user:server  the safety card, used with the safety phrase to sign in on a new phone
 */
sealed interface PeerChatLink {
    data class Join(val server: String?, val code: String) : PeerChatLink
    data class User(val userId: String) : PeerChatLink
    data class Card(val server: String, val userId: String) : PeerChatLink

    companion object {
        fun parse(text: String): PeerChatLink? {
            val uri = runCatching { URI(text.trim()) }.getOrNull() ?: return null
            if (!uri.scheme.equals("peerchat", ignoreCase = true)) return null
            val q = query(uri.rawQuery)
            return when (uri.host?.lowercase()) {
                "join" -> q["code"]?.takeIf { it.isNotBlank() }?.let { Join(q["s"]?.takeIf { s -> s.isNotBlank() }, it) }
                "u" -> q["id"]?.takeIf { isUserId(it) }?.let { User(it) }
                "card" -> {
                    val s = q["s"]; val u = q["u"]
                    if (!s.isNullOrBlank() && u != null && isUserId(u)) Card(s, u) else null
                }
                else -> null
            }
        }

        fun join(server: String, code: String) = "peerchat://join?s=${enc(server)}&code=${enc(code)}"
        fun user(userId: String) = "peerchat://u?id=${enc(userId)}"
        fun card(server: String, userId: String) = "peerchat://card?s=${enc(server)}&u=${enc(userId)}"

        fun isUserId(s: String) = Regex("^@[a-z0-9._=\\-/+]+:[A-Za-z0-9.\\-]+(:[0-9]+)?$").matches(s)

        /** Encodes a value, but leaves @ and : readable so the link can be read (and typed) by people. */
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("%40", "@").replace("%3A", ":")

        private fun query(raw: String?): Map<String, String> =
            raw.orEmpty().split('&').filter { '=' in it }.associate {
                val (k, v) = it.split('=', limit = 2)
                URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
            }
    }
}
