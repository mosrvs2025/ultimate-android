package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadWatchTest {
    private val w = 640
    private val f = RoadGeometry.focalPx(w, null, null)

    /** A car centred in the picture (or at [cx]) whose box is as wide as one [d] metres away would be. */
    private fun car(d: Float, cx: Float = 0.5f, kind: RoadKind = RoadKind.Car): Seen {
        val half = f * kind.widthM / d / w / 2f
        return Seen(kind, cx - half, 0.5f, cx + half, 0.7f, 0.8f)
    }

    @Test fun focalLengthFromTheLensOrATypicalOne() {
        assertEquals(70.0, RoadGeometry.fovDeg(w, f), 0.01)
        // A 6 mm lens on a sensor 8 mm across: 4:3 of 640 px gives 480 px focal length (about 67°).
        assertEquals(480f, RoadGeometry.focalPx(w, 6f, 8f), 0.01f)
    }

    @Test fun distanceFromTheWidthOfTheBox() {
        assertEquals(20f, RoadGeometry.distanceM(car(20f), w, f), 0.01f)
        assertEquals(8f, RoadGeometry.distanceM(car(8f, kind = RoadKind.Truck), w, f), 0.01f)
        // The same distance in a portrait picture (narrower, in pixels) gives the same answer.
        val portrait = 360
        val half = f * 1.8f / 15f / portrait / 2f
        assertEquals(15f, RoadGeometry.distanceM(Seen(RoadKind.Car, 0.5f - half, 0.4f, 0.5f + half, 0.6f, 0.9f), portrait, f), 0.01f)
    }

    @Test fun theLeadIsTheNearestVehicleInYourPath() {
        val r = RoadWatch()
        val v = r.feed(0, 20f, listOf(car(30f), car(10f, cx = 0.15f), car(18f, cx = 0.55f), Seen(RoadKind.Person, 0.48f, 0.4f, 0.52f, 0.8f, 0.9f)), w, f)
        // The nearest car is off to the side (another lane); the one in the middle 18 m away is ahead.
        assertEquals(18f, v.lead!!.distanceM, 0.01f)
        assertEquals(0.9f, v.lead!!.gapS!!, 0.01f)
        assertEquals(3, v.vehicles); assertEquals(1, v.people); assertEquals(0, v.bikes)
        assertNull(RoadWatch().feed(0, 20f, listOf(car(10f, cx = 0.85f)), w, f).lead)
    }

    @Test fun tooCloseNeedsRoadSpeedAndThreeSeconds() {
        val r = RoadWatch()
        // 20 m/s, 15 m behind: 0.75 s. Warned once after 3 s, then quiet for 30 s.
        var alerts = (0..2900 step 250).mapNotNull { r.feed(it.toLong(), 20f, listOf(car(15f)), w, f).alert }
        assertTrue(alerts.isEmpty())
        assertEquals(RoadAlert.TooClose, r.feed(3_000, 20f, listOf(car(15f)), w, f).alert)
        alerts = (3250..20000 step 250).mapNotNull { r.feed(it.toLong(), 20f, listOf(car(15f)), w, f).alert }
        assertTrue(alerts.isEmpty())
        // At walking pace in a queue, the same gap is fine.
        val slow = RoadWatch()
        assertTrue((0..10000 step 250).none { slow.feed(it.toLong(), 3f, listOf(car(2.5f)), w, f).alert != null })
        // A two-second gap is fine at speed.
        val ok = RoadWatch()
        assertTrue((0..10000 step 250).none { ok.feed(it.toLong(), 20f, listOf(car(40f)), w, f).alert != null })
    }

    @Test fun brakeWhenClosingFastWithLittleTimeLeft() {
        val r = RoadWatch()
        // You at 15 m/s; the car ahead stops hard: the gap shrinks 8 m/s from 25 m.
        var got: RoadAlert? = null; var at = -1L
        for (i in 0..12) {
            val t = i * 250L
            val a = r.feed(t, 15f, listOf(car(25f - 8f * t / 1000f)), w, f).alert
            if (a != null && got == null) { got = a; at = t }
        }
        assertEquals(RoadAlert.Brake, got)
        assertTrue("warned at $at ms", at in 1_000..2_500)
        // Following at a steady distance never warns to brake.
        val steady = RoadWatch()
        assertTrue((0..20000 step 250).none { steady.feed(it.toLong(), 15f, listOf(car(30f)), w, f).alert == RoadAlert.Brake })
    }

    @Test fun noWarningsWithoutASpeed() {
        val r = RoadWatch()
        for (i in 0..40) assertNull(r.feed(i * 250L, null, listOf(car(25f - 0.6f * i)), w, f).alert)
    }

    @Test fun trafficMovedWhenTheCarAheadPullsAwayWhileYouWait() {
        val r = RoadWatch()
        var t = 0L
        // Stopped 6 m behind a car for 5 s: nothing.
        repeat(20) { assertNull(r.feed(t, 0f, listOf(car(6f)), w, f).alert); t += 250 }
        // It pulls away; you're still stopped: told once.
        var told = 0
        for (i in 1..20) { if (r.feed(t, 0f, listOf(car(6f + i * 0.5f)), w, f).alert == RoadAlert.TrafficMoved) told++; t += 250 }
        assertEquals(1, told)
        // A car stopping in front of you while you wait (getting closer) is not "moved".
        val q = RoadWatch()
        assertTrue((0..40).none { q.feed(it * 250L, 0f, listOf(car(maxOf(5f, 15f - it * 0.4f))), w, f).alert != null })
    }

    @Test fun warningsCanBeTurnedOff() {
        val r = RoadWatch(warnTooClose = false)
        assertTrue((0..10000 step 250).none { r.feed(it.toLong(), 20f, listOf(car(15f)), w, f).alert != null })
    }

    @Test fun aNewVehicleStartsTheHistoryAgain() {
        val r = RoadWatch()
        r.feed(0, 15f, listOf(car(30f)), w, f); r.feed(250, 15f, listOf(car(30f)), w, f); r.feed(500, 15f, listOf(car(30f)), w, f)
        // A car cutting in at 10 m is a new lead, not a 20 m drop in 0.25 s (which would read as 80 m/s closing).
        val v = r.feed(750, 15f, listOf(car(10f)), w, f)
        assertEquals(10f, v.lead!!.distanceM, 0.01f)
        assertNull(v.lead!!.closingMps)
        assertFalse(v.alert == RoadAlert.Brake)
    }

    @Test fun words() {
        val l = RoadWatch().feed(0, 20f, listOf(car(18f)), w, f).lead
        assertNotNull(l)
        assertEquals("Car ahead · 18 m · 0.9 s behind", RoadText.lead(l!!, mph = false))
        assertEquals("Car ahead · 59 ft · 0.9 s behind", RoadText.lead(l, mph = true))
        assertEquals("1 vehicle · 0 people · 0 bikes", RoadText.counts(RoadWatch().feed(0, null, listOf(car(18f)), w, f)))
        assertEquals(RoadKind.Truck, RoadKind.of("truck")); assertNull(RoadKind.of("dog"))
    }

    @Test fun nextTurnText() {
        assertEquals(Triple("200 m", "Turn right onto Main St", "12 min · 4 km"), NavText.of(" 200 m ", "Turn right onto Main St", "12 min · 4 km"))
        assertEquals(Triple("Head north", "", null), NavText.of("", "Head north", " "))
        assertNull(NavText.of(null, "  ", null))
    }
}
