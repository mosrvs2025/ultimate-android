package app.ultimate.wear

import app.ultimate.glance.Glance
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlanceTest {
    @Test fun itArrivesAsItWasSent() { val g = Glance(3, 14, listOf("Sam (2)", "Mia: the second")); assertEquals(g, Glance.read(g.pack())); assertEquals(Glance(0, 0, emptyList()), Glance.read(Glance(0, 0, emptyList()).pack())) }
    @Test fun offIsNeverReadAsNothing() { assertNull(Glance.read(Glance.OFF)); assertNull(Glance.read(Glance.ASK)); assertNull(Glance.read("glance:x:1")) }
    @Test fun oneTapEachThenALongOneForMore() {
        fun taps(n: Int) = Glance(n, 0, emptyList()).buzz().filterIndexed { i, _ -> i % 2 == 1 }
        assertEquals(listOf(65L), taps(1)); assertEquals(3, taps(3).size); assertEquals(List(5) { 65L } + 320L, taps(12)); assertArrayEquals(longArrayOf(0, 260), Glance(0, 9, emptyList()).buzz())
    }
}
