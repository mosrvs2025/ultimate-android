package app.ultimate.alfie

import org.junit.Assert.*
import org.junit.Test

class OrbitRulesTest {
    @Test fun explicitNavigationOnly() {
        assertEquals("PC", OrbitRules.page(" Ask my PC ", true))
        assertNull(OrbitRules.page("ask my pc", false))
        assertNull(OrbitRules.page("ask my pc to summarize this", true))
        assertEquals("Memory", OrbitRules.page("Show memories", false))
        assertNull("he answers this himself", OrbitRules.page("What do you remember about me", true))
    }

    @Test fun allWordsInAnyOrder() {
        assertTrue(OrbitRules.matches("drums  BLUE", "Blue room drums"))
        assertFalse(OrbitRules.matches("red drums", "Blue room drums"))
    }

    @Test fun onlyPrivateServeHostAndValidQuestion() {
        val key = "a".repeat(32)
        val good = "my-pc.example.ts.net"
        assertTrue(OrbitRules.canSend(good, key, "hi"))
        listOf("http://$good", "$good/path", "$good@evil.example", "$good.evil.example",
            "localhost", "127.0.0.1", "$good:443", "user@$good").forEach {
            assertFalse(OrbitRules.canSend(it, key, "hi"))
        }
        assertFalse(OrbitRules.canSend(good, "", "hi"))
        assertFalse(OrbitRules.canSend(good, key, " "))
        assertFalse(OrbitRules.canSend(good, key, "x".repeat(1201)))
    }
}
