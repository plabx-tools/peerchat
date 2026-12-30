package social.peerthings.chat.core.auth

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The safety phrase: six common words. It does two jobs:
 *  1. It's the passphrase for Matrix secret storage, which unlocks old encrypted messages on a new phone.
 *  2. The account password is derived from it, so the phrase plus the safety card signs you in.
 * The server never sees the phrase: it gets the derived password, and secret storage uses its own derivation.
 *
 * Words: the EFF short word list (1,296 words, CC BY 3.0, https://www.eff.org/dice). Six words are about 62 bits.
 */
object SafetyPhrase {
    const val WORDS = 6
    private val random = SecureRandom()

    fun generate(wordList: List<String>): List<String> = List(WORDS) { wordList[random.nextInt(wordList.size)] }

    /** Lower-case words separated by single spaces, so the phrase is typed the same way every time. */
    fun normalize(text: String): String = text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * The login password for this account, derived from the phrase. PBKDF2-HMAC-SHA256, salted with the user ID and a
     * label so it can't be mixed up with the secret-storage key made from the same phrase.
     */
    fun loginPassword(phrase: String, userId: String): String {
        val spec = PBEKeySpec(normalize(phrase).toCharArray(), "peerchat-login:$userId".toByteArray(), ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.getUrlEncoder().withoutPadding().encodeToString(key)
    }

    private const val ITERATIONS = 310_000
}
