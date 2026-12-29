package app.ultimate.launcher

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class HomePastTest {
    private val a = mapOf("homeStyle" to "Lists", "favs" to "one,two"); private val b = a + ("homeStyle" to "Grid"); private val c = a + ("favs" to "one"); private val min = 60_000L; private val day = 1440 * min
    @Test fun whatLastedIsKept() { var k = PastMath.see(null, a, 0); assertTrue(k.old.isEmpty()); assertSame("nothing changed", k, PastMath.see(k, a, 5 * min)); k = PastMath.see(k, b, 30 * min); assertEquals(listOf(PastHome(0, 30 * min, a)), k.old); assertEquals(30 * min, k.since) }
    @Test fun tryingSomethingLeavesNothingBehind() { var k = PastMath.see(null, a, 0); k = PastMath.see(k, b, 30 * min); k = PastMath.see(k, a, 32 * min); assertTrue("a is what you have, b was only tried", k.old.isEmpty()); assertEquals("and it goes on from where it began", 0L, k.since)
        k = PastMath.see(k, c, 33 * min); assertEquals(listOf(a), k.old.map { it.state }) }
    @Test fun goingBackCanBeUndone() { var k = PastMath.see(null, a, 0); k = PastMath.see(k, b, 30 * min); k = PastMath.see(k, a, 31 * min, keep = true); assertEquals("however short it was", listOf(b), k.old.map { it.state }); k = PastMath.see(k, b, 32 * min, keep = true); assertEquals(listOf(a), k.old.map { it.state }) }
    @Test fun oldOnesGo() { var k = PastMath.see(null, a + ("n" to "0"), 0); for (i in 1..40) k = PastMath.see(k, a + ("n" to "$i"), i * day); assertEquals(PastMath.MOST, k.old.size); assertEquals("39", k.old[0].state["n"]); k = PastMath.see(k, b, 90 * day); k = PastMath.see(k, c, 200 * day); assertEquals("60 days", 1, k.old.size) }
    @Test fun aClockSetBackDoesNoHarm() { val k = PastMath.see(PastMath.see(null, a, day), b, 5 * min); assertEquals(b, k.now); assertTrue(k.old.isEmpty()) }
    @Test fun itSurvivesBeingWritten() { val k = PastBook(5, b, listOf(PastHome(1, 5, a + ("rules" to "a|b\n\"c\"")))); assertEquals(k, PastMath.read(PastMath.write(k))); assertNull(PastMath.read("{")); assertNull(PastMath.read(null)) }
    @Test fun differencesInWords() { assertEquals(listOf("home style"), PastMath.differs(a, b)); assertEquals(listOf("home style", "favourites"), PastMath.differs(b, c)); assertEquals("only one knew about it", emptyList<String>(), PastMath.differs(a, a + ("newer" to "x") + ("dial" to "x"))) }
    @Test fun whenInWords() { val z = ZoneId.of("UTC"); val t = { d: Int, h: Int -> LocalDateTime.of(2030, 5, d, h, 5).atZone(z).toInstant().toEpochMilli() }; val now = t(20, 12)
        assertEquals("Until 09:05", PastMath.until(t(20, 9), now, z)); assertEquals("Until yesterday, 21:05", PastMath.until(t(19, 21), now, z)); assertEquals("Until yesterday, 9:05 PM", PastMath.until(t(19, 21), now, z, false)); assertTrue(PastMath.until(t(16, 8), now, z).endsWith("day, 08:05")); assertEquals("Until May 2", PastMath.until(t(2, 8), now, z))
        assertEquals("for 1 hour", PastMath.lasted(61 * min)); assertEquals("for 3 days", PastMath.lasted(3 * day + 5)); assertEquals("for a moment", PastMath.lasted(20)) }
}
