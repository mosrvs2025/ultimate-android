package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class RoadAimTest {
    private val w = 360; private val f = RoadGeometry.focalPx(640, null, null)
    /** A car [d] metres ahead and [side] metres to the right, seen by a phone whose straight-ahead is at [ahead]. */
    private fun car(d: Float, side: Float, ahead: Float = 0.5f): Seen { val half = f * 1.8f / d / w / 2f; val c = ahead + f * side / d / w; return Seen(RoadKind.Car, c - half, 0.5f, c + half, 0.5f + f * 1.3f / d / 640, 0.8f) }
    private fun lines(at: Float) = floatArrayOf(at - .05f, at + .05f, .55f, at - .25f, at + .25f, .65f)

    @Test fun nextLaneIsNotYoursAndYourOwnIs() {
        val a = RoadAim(); for (d in listOf(8f, 15f, 30f)) { assertTrue(a.mine(0, car(d, 0.4f), d)); assertFalse("$d m", a.mine(0, car(d, 3.5f), d)); assertFalse(a.mine(0, car(d, -3.5f), d)) }
    }

    @Test fun aHolderThatPointsSidewaysIsLearnedFromTheLines() {
        val a = RoadAim()
        // Before: the car in front of you looks like next lane's.
        assertFalse(a.mine(0, car(25f, 0f, ahead = 0.62f), 25f))
        for (i in 0..60) a.lanes(i * 250L, lines(.62f), 0f)
        assertEquals(.62f, a.ahead, .01f)
        val later = 60_000L; assertTrue(a.mine(later, car(25f, 0f, .62f), 25f)); assertFalse(a.mine(later, car(15f, -3.5f, .62f), 15f))
        // Lines on a bend teach nothing, and a knock forgets.
        for (i in 0..60) a.lanes(later + i * 250L, lines(.4f), .2f); assertEquals(.62f, a.ahead, .01f)
        a.reset(); assertEquals(.5f, a.ahead, 0f)
    }

    @Test fun onALeftBendTheCarStraightAheadIsInTheOtherLane() {
        // 60 m radius to the left at 12 m/s: 0.2 rad/s. Your own lane is 3.3 m to the left by 20 m ahead.
        val bend = RoadAim.bend(.2f, 12f); assertTrue(bend < 0)
        val a = RoadAim(); assertFalse(a.mine(0, car(20f, 0f), 20f, bend)); assertTrue(a.mine(0, car(20f, -3.3f), 20f, bend))
        assertEquals(0f, RoadAim.bend(.5f, 1f), 0f); assertEquals(0f, RoadAim.bend(null, 12f), 0f)
    }

    @Test fun yourOwnBonnetIsNeverACar() {
        val bonnet = Seen(RoadKind.Car, .1f, .55f, .95f, .97f, .8f)
        assertTrue(RoadFilter().keep(0, 10f, listOf(bonnet)).isEmpty())
        // Stopped, a wide low box can be the car you're queueing behind.
        assertEquals(1, RoadFilter().keep(0, 0f, listOf(bonnet)).size)
    }

    @Test fun boxesDontBlinkOut() {
        val s = BoxSteady(); val c = car(12f, 0f); fun v(t: Long, vararg x: Seen) = RoadView(t, x.firstOrNull()?.let { Lead(it.kind, 12f, 1.5f, null, null, it) }, x.size, 0, 0, null, x.toList())
        for (i in 0..3) s.feed(v(i * 250L, c)); val gone = s.feed(v(1_000)); assertEquals(1, gone.seen.size); assertNotNull(gone.lead); assertTrue(gone.lead!!.box in gone.seen)
        assertTrue(s.feed(v(1_700)).seen.isEmpty()); assertNull(s.feed(v(1_750)).lead)
        // A single odd look isn't held on to.
        val o = BoxSteady(); o.feed(v(0, c)); assertTrue(o.feed(v(250)).seen.isEmpty())
    }
}
