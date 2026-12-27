package app.ultimate

import app.ultimate.fusion.WalkStory
import org.junit.Assert.*
import org.junit.Test

class WalkStoryTest {
    @Test fun theWatchsPartCountsToo() {
        val t = WalkStory.of(365.0, 42.0, 91.0, false, 262.0, 432, "Work"); assertEquals("6 minutes on foot at Work", t.title); assertEquals(523L, t.steps); assertTrue(t.guessed); assertEquals(42 + 432 * 42.0 / 91, t.metres!!, 0.5); assertTrue(t.note!!.startsWith("432 of the steps"))
    }
    @Test fun withoutTheWatchItIsJustThePhone() { val t = WalkStory.of(80.0, 60.0, 90.0, true, 0.0, null, null); assertEquals("80 seconds running", t.title); assertEquals(60.0, t.metres!!, 0.0); assertFalse(t.guessed); assertNull(t.note) }
    @Test fun nothingSeenSaysNothing() { val t = WalkStory.of(4_000.0, null, null, false, 0.0, null, null); assertNull(t.steps); assertNull(t.metres); assertEquals("1 h 7 min on foot", t.title) }
    @Test fun aRecordingThatWasCutOffComesBack() {
        val l = sequenceOf("{\"type\":\"meta\"}", "{\"type\":\"early\",\"t\":1000000000,\"seconds\":120,\"wsteps\":9}", "{\"type\":\"s\",\"t\":2000000000}", "{\"type\":\"s\",\"t\":601000000000}")
        assertEquals(880_000L to 720.0, WalkStory.rescue(l, 1_000_000L)); assertNull(WalkStory.rescue(sequenceOf("{\"t\":5}", "{\"t\":9}"), 1L)); assertNull(WalkStory.rescue(emptySequence(), 1L))
    }
}
