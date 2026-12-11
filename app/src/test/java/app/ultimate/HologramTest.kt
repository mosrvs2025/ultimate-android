package app.ultimate

import app.ultimate.holo.EyeSmoother
import app.ultimate.holo.HoloLayout
import app.ultimate.holo.HoloMath
import app.ultimate.holo.HoloRenderer
import app.ultimate.holo.HoloWords
import app.ultimate.holo.OneEuro
import app.ultimate.holo.V3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HologramTest {
    private val eyes = listOf(V3(0f, 260f, 330f), V3(-120f, 200f, 300f), V3(90f, 350f, 150f), V3(30f, 120f, 500f))

    private fun near(e: Float, a: Float, tol: Float = 1e-3f, what: String = "") = assertTrue("$what expected $e got $a", abs(e - a) < tol)

    @Test fun panelCornersLandOnThePictureCornersFromAnyEye() {
        for (hinge in listOf(90f, 110f, 180f)) {
            val panels = listOf(HoloMath.floor(66f, 78f), HoloMath.wall(66f, 78f, hinge))
            for (p in panels) for (eye in eyes) {
                if (hinge == 180f && p == panels[1] && eye.z < 0f) continue
                val m = HoloMath.offAxis(p, eye)
                val upperRight = p.upperLeft + (p.lowerRight - p.lowerLeft)
                listOf(p.lowerLeft to (-1f to -1f), p.lowerRight to (1f to -1f), p.upperLeft to (-1f to 1f), upperRight to (1f to 1f)).forEach { (pt, ndc) ->
                    val q = HoloMath.project(m, pt)
                    near(ndc.first, q.x, what = "x at $hinge°"); near(ndc.second, q.y, what = "y at $hinge°")
                }
            }
        }
    }

    @Test fun aPointOnTheGlassStaysPutWhileTheEyeMoves() {
        val floor = HoloMath.floor(66f, 78f)
        val spot = V3(10f, 0f, 30f)
        val first = HoloMath.project(HoloMath.offAxis(floor, eyes[0]), spot)
        for (eye in eyes.drop(1)) {
            val q = HoloMath.project(HoloMath.offAxis(floor, eye), spot)
            near(first.x, q.x); near(first.y, q.y)
        }
    }

    @Test fun somethingStandingOnTheFloorShiftsAgainstTheEye() {
        // Moving your head right, the floor behind a standing object comes into view on its right, so its picture slides left.
        val floor = HoloMath.floor(66f, 78f)
        val top = V3(0f, 30f, 25f)
        val centre = HoloMath.project(HoloMath.offAxis(floor, V3(0f, 260f, 330f)), top)
        val right = HoloMath.project(HoloMath.offAxis(floor, V3(100f, 260f, 330f)), top)
        assertTrue("${right.x} < ${centre.x}", right.x < centre.x)
    }

    @Test fun theTopHalfFollowsTheHinge() {
        val up = HoloMath.wallDirection(90f); near(0f, up.x); near(1f, up.y); near(0f, up.z)
        val flat = HoloMath.wallDirection(180f); near(0f, flat.y); near(-1f, flat.z)
        // Its face always points at a viewer in front of the phone.
        assertTrue(HoloMath.wall(66f, 78f, 90f).normal.z > 0.99f)
        assertTrue(HoloMath.wall(66f, 78f, 180f).normal.y > 0.99f)
        assertTrue(HoloMath.floor(66f, 78f).normal.y > 0.99f)
    }

    @Test fun eyesAreFoundFromThePupils() {
        val f = 500f
        // Face centred in a 480×640 picture, pupils 50 px apart: 630 mm straight out of the upright top half.
        val e = HoloMath.eyeFromPupils(215f / 480, 0.5f, 265f / 480, 0.5f, 480, 640, f, 90f, 70f)!!
        near(0f, e.x, 0.01f); near(70f, e.y, 0.01f); near(f * HoloMath.IPD_MM / 50f, e.z, 0.01f)
        // Nearer face, larger gap.
        val close = HoloMath.eyeFromPupils(190f / 480, 0.5f, 290f / 480, 0.5f, 480, 640, f, 90f, 70f)!!
        assertTrue(close.z < e.z)
        // A face on the left of the unmirrored selfie picture is on the viewer's right of the phone (world +x);
        // higher in the picture is higher up.
        val left = HoloMath.eyeFromPupils(0.2f, 0.3f, 0.3f, 0.3f, 480, 640, f, 90f, 70f)!!
        assertTrue(left.x > 0f); assertTrue(left.y > 70f)
        // Lying flat, straight out of the glass is straight up.
        val flat = HoloMath.eyeFromPupils(215f / 480, 0.5f, 265f / 480, 0.5f, 480, 640, f, 180f, 70f)!!
        near(-70f, flat.z, 0.01f); near(f * HoloMath.IPD_MM / 50f, flat.y, 0.01f)
        assertNull(HoloMath.eyeFromPupils(0.5f, 0.5f, 0.5f, 0.5f, 480, 640, f, 90f, 70f))
    }

    @Test fun anEyeTooCloseToTheGlassIsKeptAtFiveCentimetres() {
        val floor = HoloMath.floor(66f, 78f)
        // Right on the glass, or even below it, gives the same picture as 50 mm above that spot.
        val m = HoloMath.offAxis(floor, V3(10f, 0f, 40f))
        val ok = HoloMath.offAxis(floor, V3(10f, HoloMath.MIN_EYE_MM, 40f))
        for (k in 0 until 16) near(ok[k], m[k], 1e-4f)
        assertTrue(HoloMath.offAxis(floor, V3(10f, -20f, 40f)).all { it.isFinite() })
    }

    @Test fun aFaceTiltedOnItsSideIsIgnored() {
        assertNull(HoloMath.eyeFromPupils(0.5f, 0.3f, 0.52f, 0.6f, 480, 640, 500f, 90f, 70f))
        // A slight tilt is fine.
        assertTrue(HoloMath.eyeFromPupils(0.45f, 0.5f, 0.55f, 0.52f, 480, 640, 500f, 90f, 70f) != null)
    }

    @Test fun focalLengthInPixels() {
        near(640f * 2.5f / 5f, HoloMath.focalPx(2.5f, 5f, 640))
        // An 80° lens across 640 px.
        near(381.4f, HoloMath.focalPxFallback(640), 0.5f)
    }

    @Test fun oneEuroIsSteadyWhenStillAndCatchesUpWhenMoving() {
        val f = OneEuro(1f, 0.02f)
        val s0 = EyeSmoother()
        // Depth is smoothed harder than side to side.
        s0.filter(V3(0f, 0f, 0f), 0L)
        val step = s0.filter(V3(100f, 0f, 100f), 33L)
        assertTrue("${step.z} < ${step.x}", step.z < step.x)
        var t = 0L
        repeat(30) { near(100f, f.filter(100f, t), 1e-3f); t += 33 }
        // Jitter of ±3 is cut down.
        var maxDev = 0f
        repeat(60) { i -> val v = f.filter(if (i % 2 == 0) 103f else 97f, t); t += 33; maxDev = maxOf(maxDev, abs(v - 100f)) }
        assertTrue("jitter $maxDev", maxDev < 2.5f)
        // A real move of 200 is followed within half a second.
        var v = 0f
        repeat(15) { v = f.filter(300f, t); t += 33 }
        assertTrue("caught up to $v", v > 290f)
        val s = EyeSmoother()
        val p = s.filter(V3(1f, 2f, 3f), 0L)
        assertEquals(V3(1f, 2f, 3f), p)
    }

    @Test fun layoutSizesThePanelsFromTheScreen() {
        // A 1080×2640 screen at 420 dpi with the fold in the middle: 65 mm wide, two 80 mm halves.
        val l = HoloLayout.of(1080, 2640, 1320, 420f, 420f, 95f, HoloMath.DEFAULT_EYE)
        near(65.3f, l.widthMm, 0.1f); near(79.8f, l.wallMm, 0.1f); near(79.8f, l.floorMm, 0.1f)
        // Standing, the octopus is on the table just in front of the fold; flat, it sinks into the well.
        assertEquals(0f, l.anchor.y); assertTrue(l.anchor.z > 0f)
        val flat = l.copy(hingeDeg = 180f)
        near(-HoloLayout.WELL_MM, flat.anchor.y)
        // It turns to face a viewer off to the side.
        assertTrue(l.copy(eye = V3(200f, 200f, 200f)).faceTurn > 0.5f)
        near(0f, l.copy(eye = V3(0f, 200f, 300f)).faceTurn)
    }

    @Test fun sphereMeshIsClosedAndUnit() {
        val (v, i) = HoloRenderer.sphereMesh(20, 14)
        assertEquals(21 * 15 * 3, v.size)
        assertEquals(20 * 14 * 6, i.size)
        for (k in v.indices step 3) near(1f, kotlin.math.sqrt(v[k] * v[k] + v[k + 1] * v[k + 1] + v[k + 2] * v[k + 2]), 1e-4f)
        assertTrue(i.all { it in 0 until v.size / 3 })
    }

    @Test fun wordsSayHowToHoldItAndWhatTheCameraDoes() {
        assertEquals(HoloWords.Pose.NO_SENSOR, HoloWords.pose(null))
        assertEquals(HoloWords.Pose.FLEX, HoloWords.pose(92f))
        assertEquals(HoloWords.Pose.FLAT, HoloWords.pose(178f))
        assertEquals(HoloWords.Pose.OTHER, HoloWords.pose(20f))
        assertTrue(HoloWords.tip(HoloWords.Pose.OTHER, false, false, false).contains("about 90°"))
        assertTrue(HoloWords.tip(HoloWords.Pose.FLEX, false, false, false).contains("Drag to look around"))
        assertTrue(HoloWords.tip(HoloWords.Pose.FLEX, true, false, true).contains("Too dark"))
        assertTrue(HoloWords.tip(HoloWords.Pose.FLEX, true, true, false).contains("one person"))
        assertTrue(HoloWords.CAMERA_NOTE.contains("Nothing is recorded"))
    }
}
