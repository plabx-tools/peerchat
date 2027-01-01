package social.peerthings.chat.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** An error reply from the Matrix server, such as M_FORBIDDEN or M_USER_IN_USE. */
class MatrixHttpException(val status: Int, val errcode: String?, override val message: String, val body: JsonObject?) :
    Exception(message)

/**
 * A few Matrix endpoints the Rust SDK doesn't cover yet (registration with an invite code, the Synapse admin API,
 * devices, password change). Plain HTTPS and JSON, nothing else.
 */
class MatrixHttp(private val baseUrl: String, private val accessToken: String? = null) {

    suspend fun get(path: String): JsonObject = call("GET", path, null)

    suspend fun post(path: String, body: JsonObject): JsonObject = call("POST", path, body)

    suspend fun delete(path: String): JsonObject = call("DELETE", path, null)

    /** Like [post], but a 401 reply (a user-interactive auth step) is returned instead of thrown. */
    suspend fun postAllow401(path: String, body: JsonObject): Pair<Int, JsonObject> = request("POST", path, body)

    private suspend fun call(method: String, path: String, body: JsonObject?): JsonObject {
        val (status, json) = request(method, path, body)
        if (status !in 200..299) throw error(status, json)
        return json
    }

    private suspend fun request(method: String, path: String, body: JsonObject?): Pair<Int, JsonObject> =
        withContext(Dispatchers.IO) {
            val conn = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("Accept", "application/json")
                accessToken?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val status = conn.responseCode
                val text = (if (status < 400) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
                val json = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
                if (status == 401 || status in 200..299) status to json else throw error(status, json)
            } finally {
                conn.disconnect()
            }
        }

    private fun error(status: Int, json: JsonObject): MatrixHttpException {
        val code = json["errcode"].str()
        return MatrixHttpException(status, code, json["error"].str() ?: "Server error ($status)", json)
    }
}

fun JsonElement?.str(): String? = (this as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    ?: runCatching { this?.jsonPrimitive?.contentOrNull }.getOrNull()
