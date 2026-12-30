package social.peerthings.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.peerthings.chat.core.auth.SafetyPhrase
import social.peerthings.chat.core.auth.Usernames
import social.peerthings.chat.core.links.PeerChatLink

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
