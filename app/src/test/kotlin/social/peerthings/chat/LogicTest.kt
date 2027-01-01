package social.peerthings.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.peerthings.chat.core.auth.SafetyPhrase
import social.peerthings.chat.core.auth.Usernames
import social.peerthings.chat.core.links.PeerChatLink
import social.peerthings.chat.core.update.Updates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class LinksTest {
    @Test fun joinRoundTrip() {
        val link = PeerChatLink.join("chat.example.org", "abc_DEF-123")
        assertEquals(PeerChatLink.Join("chat.example.org", "abc_DEF-123"), PeerChatLink.parse(link))
    }

    @Test fun joinWithoutServer() {
        assertEquals(PeerChatLink.Join(null, "xyz"), PeerChatLink.parse("peerchat://join?code=xyz"))
    }

    @Test fun userAndCardRoundTrip() {
        assertEquals(PeerChatLink.User("@mary-k3f9:chat.example.org"), PeerChatLink.parse(PeerChatLink.user("@mary-k3f9:chat.example.org")))
        assertEquals(
            PeerChatLink.Card("chat.example.org", "@mary-k3f9:chat.example.org"),
            PeerChatLink.parse(PeerChatLink.card("chat.example.org", "@mary-k3f9:chat.example.org")),
        )
    }

    @Test fun rejectsOtherLinks() {
        assertNull(PeerChatLink.parse("https://example.org/join?code=x"))
        assertNull(PeerChatLink.parse("peerchat://join"))
        assertNull(PeerChatLink.parse("peerchat://u?id=not-a-user"))
        assertNull(PeerChatLink.parse("peerchat://card?s=&u=@a:b"))
        assertNull(PeerChatLink.parse("peerchat://somethingelse?x=1"))
        // Links keep @ and : readable, and still parse back (old encoded links too).
        assertEquals("peerchat://card?s=chat.example.org&u=@rosa:chat.example.org", PeerChatLink.card("chat.example.org", "@rosa:chat.example.org"))
        assertEquals(PeerChatLink.Card("chat.example.org", "@rosa:chat.example.org"), PeerChatLink.parse(PeerChatLink.card("chat.example.org", "@rosa:chat.example.org")))
        assertEquals(PeerChatLink.User("@rosa:chat.example.org"), PeerChatLink.parse("peerchat://u?id=%40rosa%3Achat.example.org"))
        assertNull(PeerChatLink.parse("not a link at all"))
    }
}

class UsernamesTest {
    @Test fun fromNameIsSafe() {
        val u = Usernames.fromName("  Zoë O'Brien-Smith!! ")
        assertTrue(u, Regex("^zoe-o-brien-smith-[a-z2-9]{4}$").matches(u))
    }

    @Test fun emptyNameStillWorks() {
        assertTrue(Regex("^member-[a-z2-9]{4}$").matches(Usernames.fromName("✨✨")))
    }
}

class SafetyPhraseTest {
    private val words = (1..1296).map { "w$it" }

    @Test fun sixWords() {
        val p = SafetyPhrase.generate(words)
        assertEquals(6, p.size)
        assertTrue(p.all { it in words })
    }

    @Test fun normalizeIgnoresCaseAndSpaces() {
        assertEquals("apple banana cherry", SafetyPhrase.normalize("  Apple   BANANA\ncherry "))
    }

    @Test fun passwordDependsOnPhraseAndUser() {
        val a = SafetyPhrase.loginPassword("one two three four five six", "@a:x")
        assertEquals(a, SafetyPhrase.loginPassword(" One two  three four five SIX", "@a:x"))
        assertNotEquals(a, SafetyPhrase.loginPassword("one two three four five six", "@b:x"))
        assertNotEquals(a, SafetyPhrase.loginPassword("one two three four five seven", "@a:x"))
        assertEquals(43, a.length)
    }
}

class UpdatesTest {
    @Test fun comparesVersions() {
        assertTrue(Updates.isNewer("v1.0.4", "1.0.3"))
        assertTrue(Updates.isNewer("v1.0.10", "1.0.9"))
        assertTrue(Updates.isNewer("v1.1", "1.0.9"))
        assertTrue(Updates.isNewer("2.0.0", "1.9.9"))
        assertTrue(!Updates.isNewer("v1.0.3", "1.0.3"))
        assertTrue(!Updates.isNewer("v1.0.2", "1.0.3"))
        assertTrue(!Updates.isNewer("v1.0.3-beta", "1.0.3"))
    }

    private val release = Json.parseToJsonElement(
        """{"tag_name":"v1.0.4","html_url":"https://github.com/plabx-tools/peerchat/releases/tag/v1.0.4","assets":[
            {"name":"peerchat-v1.0.4-armeabi-v7a.apk","browser_download_url":"https://dl/v7a.apk"},
            {"name":"peerchat-v1.0.4-arm64-v8a.apk","browser_download_url":"https://dl/arm64.apk"},
            {"name":"SHA256SUMS-v1.0.4","browser_download_url":"https://dl/sums"}]}"""
    ) as JsonObject

    @Test fun picksThisPhonesApk() {
        val u = Updates.fromRelease(release, "1.0.3", listOf("arm64-v8a", "armeabi-v7a", "armeabi"))!!
        assertEquals("1.0.4", u.version)
        assertEquals("https://dl/arm64.apk", u.apkUrl)
        assertEquals("https://github.com/plabx-tools/peerchat/releases/tag/v1.0.4", u.pageUrl)
        // No APK for this processor: fall back to the releases page.
        assertNull(Updates.fromRelease(release, "1.0.3", listOf("x86_64"))!!.apkUrl)
    }

    @Test fun nothingWhenUpToDate() {
        assertNull(Updates.fromRelease(release, "1.0.4", listOf("arm64-v8a")))
    }
}

class NamesTest {
    private fun nameFor(n: String?, id: String) = social.peerthings.chat.core.matrix.RustMatrixSession.nameFor(n, id)

    @Test fun hidesTheUsernameSuffix() {
        // The starting name a new account gets is its username: show the person's name without the letters.
        assertEquals("Mr T", nameFor("mr-t-qxws", "@mr-t-qxws:chat.example.org"))
        assertEquals("Mary Smith", nameFor(null, "@mary-smith-k3f9:chat.example.org"))
        assertEquals("Mary Smith", nameFor("  ", "@mary-smith-k3f9:chat.example.org"))
        // A name the person chose is kept as it is.
        assertEquals("RedPillWarrior", nameFor("RedPillWarrior", "@mr-t-qxws:chat.example.org"))
        // A name that is just the username is tidied up the same way.
        assertEquals("Admin", nameFor("admin", "@admin:chat.example.org"))
    }
}

class InvitesTest {
    private val reply = Json.parseToJsonElement(
        """{"registration_tokens":[
            {"token":"abcd1234","uses_allowed":1,"pending":0,"completed":0,"expiry_time":2000000000000},
            {"token":"used5678","uses_allowed":1,"pending":0,"completed":1,"expiry_time":2000000000000},
            {"token":"old90000","uses_allowed":1,"pending":0,"completed":0,"expiry_time":1000},
            {"token":"forever0","uses_allowed":null,"pending":0,"completed":4,"expiry_time":null}]}"""
    ) as JsonObject

    @Test fun readsSynapseTokens() {
        val all = social.peerthings.chat.core.matrix.RustMatrixSession.invitesFrom(reply, "chat.example.org")
        assertEquals(4, all.size)
        assertEquals(PeerChatLink.Join("chat.example.org", "abcd1234"), PeerChatLink.parse(all[0].link))
        assertEquals(listOf("abcd1234", "forever0"), all.filter { it.isOpen(now = 1_700_000_000_000) }.map { it.code })
    }

    @Test fun saysWhenItExpires() {
        val now = 1_700_000_000_000
        fun inv(hours: Long?) = social.peerthings.chat.core.model.Invite("x", "l", hours?.let { now + it * 3_600_000 }, 1, 0)
        assertEquals("expires in 3 days", social.peerthings.chat.feature.admin.expiry(inv(72), now))
        assertEquals("expires in 5 hours", social.peerthings.chat.feature.admin.expiry(inv(5), now))
        assertEquals("expires soon", social.peerthings.chat.feature.admin.expiry(inv(1), now))
        assertEquals("never expires", social.peerthings.chat.feature.admin.expiry(inv(null), now))
    }
}

class ServersTest {
    private fun same(a: String, b: String) = social.peerthings.chat.core.matrix.AccountService.sameServer(a, b)

    @Test fun sameServerInAnySpelling() {
        assertTrue(same("alpha.boxi.io", "https://alpha.boxi.io/"))
        assertTrue(same("ALPHA.boxi.io:443", "alpha.boxi.io"))
        assertFalse(same("alpha.boxi.io", "tango.boxi.io"))
        assertFalse(same("alpha.boxi.io", "alpha.boxi.io.evil.example"))
    }
}
