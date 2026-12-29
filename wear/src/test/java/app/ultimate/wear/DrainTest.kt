package app.ultimate.wear

import app.ultimate.air.Drain
import app.ultimate.air.Sip
import org.junit.Assert.assertEquals
import org.junit.Test

class DrainTest {
    private val h = Drain.HOUR
    /** A note every half hour from [from] on, losing [per] percent an hour. */
    private fun run(from: Long, hours: Int, full: Int, per: Int, on: Set<String>) = (0..hours * 2).map { Sip(from + it * h / 2, full - per * it / 2, false, on) }

    @Test fun comparesWithAndWithout() {
        val l = run(0, 10, 90, 4, setOf("Finger taps")) + Sip(11 * h, 60, true, emptySet()) + run(12 * h, 20, 100, 2, emptySet()); val s = Drain.seen(l)
        assertEquals(30.0, s.all!!.hours, 0.01); assertEquals(80 / 30.0, s.all!!.perHour, 0.01); assertEquals("4.0% an hour with it, 2.0% without", Drain.words(s.parts.single()))
        assertEquals("2.7% an hour, over 30 h; Finger taps: 4.0% an hour with it, 2.0% without; on now: nothing", Drain.tell(l))
    }
    @Test fun saysNothingTooEarly() {
        assertEquals(null, Drain.tell(run(0, 7, 90, 3, emptySet()))); assertEquals(null, Drain.tell(emptyList()))
        // All day on: there is nothing to compare with.
        assertEquals(emptyList<Drain.Part>(), Drain.seen(run(0, 20, 90, 2, setOf("Magic wand"))).parts)
    }
    @Test fun chargingAndHolesDontCount() {
        assertEquals(null, Drain.seen(listOf(Sip(0, 90, false, emptySet()), Sip(20 * h, 40, false, emptySet()))).all)
        assertEquals(null, Drain.seen((0..20).map { Sip(it * h, 40 + it, true, emptySet()) }).all)
    }
    @Test fun keepsAWeekAndReadsBack() {
        val s = Sip(9 * 24 * h, 55, false, setOf("Magic wand", "Heart rate")); assertEquals(s, Drain.read(Drain.line(s))); assertEquals(null, Drain.read("x")); assertEquals(null, Drain.read("1\t400\t0\t"))
        assertEquals(listOf(3 * 24 * h, 9 * 24 * h), Drain.add(listOf(Sip(0, 80, false, emptySet()), Sip(3 * 24 * h, 70, false, emptySet()), Sip(10 * 24 * h, 70, false, emptySet())), s).map { it.at })
    }
}
