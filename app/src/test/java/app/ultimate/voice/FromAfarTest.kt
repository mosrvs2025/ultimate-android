package app.ultimate.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FromAfarTest {
    private val p = VoiceParser(emptyList())
    @Test fun `answers, notes and music work from the wrist`() { listOf("why am I so tired today", "remind me to call Mom at 5", "volume up", "what's new").forEach { assertTrue(it, FromAfar.fits(p.parse(it))) } }
    @Test fun `nothing opens or calls in your pocket`() { listOf("call Mom", "take me home", "goodnight").forEach { assertFalse(it + " " + p.parse(it), FromAfar.fits(p.parse(it))) } }
    @Test fun `a long answer keeps whole sentences`() {
        assertEquals("Noted\nmilk", FromAfar.short("Noted", " milk ")); assertEquals("Just this.", FromAfar.short("", "Just this."))
        val one = "You slept badly, probably because of the late shift yesterday, and that keeps happening. "; val s = FromAfar.short("", one.repeat(4)); assertEquals(one.repeat(2).trim(), s)
        val w = FromAfar.short("", "word ".repeat(100)); assertTrue(w, w.length <= 231 && w.endsWith("word\u2026"))
    }
}
