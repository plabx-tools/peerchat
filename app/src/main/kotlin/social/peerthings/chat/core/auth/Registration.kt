package social.peerthings.chat.core.auth

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import social.peerthings.chat.core.net.MatrixHttp
import social.peerthings.chat.core.net.MatrixHttpException
import social.peerthings.chat.core.net.str
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.Normalizer

data class RegisteredAccount(val userId: String, val deviceId: String, val accessToken: String, val refreshToken: String?)

/** Sign-up with an invite code (a Synapse registration token). The person never sees a username or password. */
class Registration(private val homeserverUrl: String) {
    private val http = MatrixHttp(homeserverUrl)

    /** True if the invite code can still be used. */
    suspend fun inviteIsValid(code: String): Boolean = runCatching {
        http.get("/_matrix/client/v1/register/m.login.registration_token/validity?token=" + URLEncoder.encode(code, "UTF-8"))["valid"].str() == "true"
    }.getOrDefault(false)

    suspend fun register(displayName: String, inviteCode: String, password: String): RegisteredAccount {
        var lastError: Exception? = null
        repeat(3) {
            val username = Usernames.fromName(displayName)
            try {
                val body = buildJsonObject {
                    put("username", username)
                    put("password", password)
                    put("initial_device_display_name", "PeerChat")
                    put("inhibit_login", false)
                }
                val reply = InteractiveAuth(http, registrationToken = inviteCode).post("/_matrix/client/v3/register", body)
                return RegisteredAccount(
                    userId = reply["user_id"].str() ?: error("No user ID in reply"),
                    deviceId = reply["device_id"].str() ?: error("No device ID in reply"),
                    accessToken = reply["access_token"].str() ?: error("No access token in reply"),
                    refreshToken = reply["refresh_token"].str(),
                )
            } catch (e: MatrixHttpException) {
                if (e.errcode != "M_USER_IN_USE") throw e
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Sign-up failed")
    }
}

object Usernames {
    private val random = SecureRandom()
    private const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"

    /** "Mary Smith" -> "mary-smith-k3f9". Hidden from people; only the app uses it. */
    fun fromName(name: String): String {
        val ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val base = ascii.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(20).ifEmpty { "member" }
        val suffix = (1..4).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("")
        return "$base-$suffix"
    }

    fun randomPassword(): String {
        val bytes = ByteArray(32).also { random.nextBytes(it) }
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING)
    }
}
