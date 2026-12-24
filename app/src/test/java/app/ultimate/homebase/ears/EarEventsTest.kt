package app.ultimate.homebase.ears

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class EarEventsTest {
    private val at = ZonedDateTime.parse("2024-01-01T23:00:00Z")

    @Test fun wakeRequiresDistinctConsecutiveHops() {
        val ears = EarEvents()
        fun hop(t: Long, p: Float = .9f) = ears.accept(Cue.HEY_ALFIE,p,t,at)
        assertNull(hop(0))
        assertNull(hop(0))
        assertNull(hop(80,Float.NaN))
        assertNull(hop(160))
        assertNull(hop(500))
        assertNull(hop(499))
        assertTrue(hop(580)!!.mayNotify)
        assertTrue(hop(600)!!.extension)
        assertNull(hop(2000))
        assertFalse(hop(2080)!!.mayNotify)
        assertNull(hop(3000))
        assertTrue(hop(3080)!!.mayNotify)
    }

    @Test fun quietIsSilentAndStillCounted() {
        val q = QuietHours(1320,420)
        assertTrue(q.contains(1320))
        assertTrue(q.contains(419))
        assertFalse(q.contains(420))
        assertFalse(QuietHours(20,20).contains(20))
        val ears = EarEvents(q)
        val one = ears.accept(Cue.KNOCK,.8f,0,at)!!
        val two = ears.accept(Cue.KNOCK,.95f,100,at)!!
        val dog = ears.accept(Cue.BEEP,.9f,100,at)!!
        val next = ears.accept(Cue.KNOCK,.9f,32400000,at.plusHours(9))!!
        assertFalse(one.mayNotify)
        assertTrue(two.extension)
        assertEquals(.95f,two.event.peak,0f)
        assertTrue(next.mayNotify)
        val summary = noticedToday(at.toLocalDate(),listOf(one,two,dog,next))
        assertEquals(2,summary.size)
        assertTrue(summary.all { it.count == 1 })
    }
}
