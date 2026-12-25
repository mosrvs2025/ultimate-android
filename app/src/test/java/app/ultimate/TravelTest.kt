package app.ultimate

import app.ultimate.mesh.DeviceFling.Target
import app.ultimate.orb.Away
import app.ultimate.orb.Travel
import app.ultimate.orb.Trip
import app.ultimate.orb.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TravelTest {
    @Test fun theTripArrivesAsItWasSentAndNonsenseLandsSafely() {
        val t = Trip(Wall.Right, 0.25f, 450, true); assertEquals(t, Trip.decode(t.encode()))
        assertEquals(Trip(Wall.Left, 1f, 2_000), Trip.decode(mapOf("wall" to "Roof", "y" to "99", "wait" to "999999999"))); assertEquals(0.4f, Trip.decode(mapOf("y" to "NaN")).y, 0f); assertEquals(Trip(Wall.Left, 0.4f), Trip.decode(emptyMap()))
        for (w in Wall.entries) assertEquals(w, Trip.through(Trip.through(w)))
    }
    @Test fun whereHeIsIsKept() {
        val a = Away("id-1", "Kitchen\tphone", 5L, Wall.Left, 0.3f); assertEquals(a, Travel.decode(Travel.encode(a)))
        for (s in listOf(null, "", "a\tb", "a\tx\tLeft\t0.3\tn", "a\t5\tRoof\t0.3\tn", "a\t5\tLeft\tNaN\tn")) assertNull(s, Travel.decode(s))
    }
    @Test fun itKnowsWhichPhoneYouMean() {
        val all = listOf(Target("a", "Galaxy Z Fold6", "fold", true), Target("b", "Galaxy Z Flip6", "fold", false), Target("c", "Desk cam", "phone", false))
        assertEquals("b", Travel.match("my flip", all)?.id); assertEquals("a", Travel.match("the z fold", all)?.id); assertEquals("a", Travel.match("my other phone", all)?.id); assertEquals("c", Travel.match("the desk cam", all)?.id)
        assertNull(Travel.match("my tablet", all)); assertNull(Travel.match("my flip", emptyList()))
    }
}
