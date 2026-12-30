package social.peerthings.chat.core.auth

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import social.peerthings.chat.core.net.MatrixHttp
import social.peerthings.chat.core.net.MatrixHttpException
import social.peerthings.chat.core.net.str

/**
 * Matrix user-interactive auth: the server answers 401 with a list of steps ("flows"), and the client completes them
 * one by one. PeerChat only ever needs these steps: an invite code, accepting terms, a dummy step, or the password.
 */
class InteractiveAuth(
    private val http: MatrixHttp,
    private val registrationToken: String? = null,
    private val userId: String? = null,
    private val password: String? = null,
) {
    suspend fun post(path: String, body: JsonObject): JsonObject {
        var (status, reply) = http.postAllow401(path, body)
        var guard = 0
        while (status == 401) {
            if (++guard > 6) throw MatrixHttpException(401, "M_FORBIDDEN", "Too many sign-in steps", reply)
            val session = reply["session"].str()
            val completed = (reply["completed"] as? JsonArray)?.mapNotNull { it.str() }.orEmpty()
            reply["errcode"].str()?.let { code ->
                // A step was tried and refused (for example an expired invite).
                if (completed.isNotEmpty() || code != "M_UNAUTHORIZED" || guard > 1) {
                    throw MatrixHttpException(401, code, reply["error"].str() ?: "Not allowed", reply)
                }
            }
            val flow = chooseFlow(reply) ?: throw MatrixHttpException(401, "M_UNSUPPORTED", "This server needs a sign-up step PeerChat doesn't support", reply)
            val next = flow.firstOrNull { it !in completed } ?: break
            val auth = buildJsonObject {
                put("type", next)
                session?.let { put("session", it) }
                when (next) {
                    TOKEN -> put("token", registrationToken)
                    PASSWORD -> {
                        put("identifier", buildJsonObject { put("type", "m.id.user"); put("user", userId) })
                        put("password", password)
                    }
                }
            }
            val withAuth = JsonObject(body + ("auth" to auth))
            val r = http.postAllow401(path, withAuth)
            status = r.first; reply = r.second
        }
        return reply
    }

    private fun chooseFlow(reply: JsonObject): List<String>? {
        val flows = (reply["flows"] as? JsonArray)?.map { f -> f.jsonObject["stages"]?.jsonArray?.mapNotNull { it.str() }.orEmpty() }.orEmpty()
        val supported = buildSet {
            add(DUMMY); add(TERMS)
            if (registrationToken != null) add(TOKEN)
            if (password != null) add(PASSWORD)
        }
        return flows.filter { it.all { s -> s in supported } }.minByOrNull { it.size }
    }

    companion object {
        const val TOKEN = "m.login.registration_token"
        const val PASSWORD = "m.login.password"
        const val DUMMY = "m.login.dummy"
        const val TERMS = "m.login.terms"
    }
}
