package app.ultimate.edge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The edge-swipe classifier: which slot a drag lands in, and which drags are ignored. */
class EdgeClassifierTest {
    private val w = 1000f
    private val h = 2000f
    private val t = 100f // threshold px

    private fun right(y: Float, dx: Float, dy: Float, held: Boolean = false, sens: Float = 1f, split: ZoneSplit = ZoneSplit()) =
        EdgeClassifier.classify(Edge.RIGHT, EdgePoint(w - 2f, y), EdgePoint(w - 2f - dx, y + dy), h, held, t, sens, split)
    private fun left(y: Float, dx: Float, dy: Float, held: Boolean = false) =
        EdgeClassifier.classify(Edge.LEFT, EdgePoint(2f, y), EdgePoint(2f + dx, y + dy), h, held, t)

    @Test fun rightEdgeStraightDiagonalUpAndDown() {
        assertEquals(EdgeGesture(Edge.RIGHT, Zone.MIDDLE, Direction.STRAIGHT, Variant.SHORT), right(1000f, 200f, 10f))
        assertEquals(Direction.DIAGONAL_UP, right(1000f, 200f, -200f)?.direction)
        assertEquals(Direction.DIAGONAL_DOWN, right(1000f, 200f, 200f)?.direction)
    }

    @Test fun moesFlashlightSwipeFromTheMiddleTowardsTheTopLeftIsDiagonalUp() {
        val g = right(1000f, 300f, -260f)!!
        assertEquals(Zone.MIDDLE, g.zone); assertEquals(Direction.DIAGONAL_UP, g.direction)
        assertEquals(EdgeAction.Flashlight, EdgeSettings().actionFor(Slot(g.edge, g.zone, g.direction, g.variant)).action)
    }

    @Test fun leftEdgeIsMirrored() {
        assertEquals(EdgeGesture(Edge.LEFT, Zone.MIDDLE, Direction.STRAIGHT, Variant.SHORT), left(1000f, 200f, 0f))
        assertEquals(Direction.DIAGONAL_UP, left(1000f, 200f, -180f)?.direction)
        assertEquals(Direction.DIAGONAL_DOWN, left(1000f, 200f, 180f)?.direction)
        assertNull("a left-edge drag going outward is not a swipe", EdgeClassifier.classify(Edge.LEFT, EdgePoint(200f, 1000f), EdgePoint(0f, 1000f), h, false, t))
    }

    @Test fun holdIsItsOwnVariant() {
        assertEquals(Variant.HOLD, right(1000f, 200f, 0f, held = true)?.variant)
        assertEquals(Variant.SHORT, right(1000f, 200f, 0f, held = false)?.variant)
    }

    @Test fun angleBoundaries() {
        // 29° is straight, 31° a diagonal, 74° a diagonal, 76° is vertical (ignored: you were scrolling along the edge).
        fun at(deg: Double) = Math.toRadians(deg).let { r -> right(1000f, (500 * Math.cos(r)).toFloat(), -(500 * Math.sin(r)).toFloat()) }
        assertEquals(Direction.STRAIGHT, at(29.0)?.direction)
        assertEquals(Direction.DIAGONAL_UP, at(31.0)?.direction)
        assertEquals(Direction.DIAGONAL_UP, at(74.0)?.direction)
        assertNull(at(76.0))
        assertNull("straight up the edge", right(1000f, 0f, -400f))
    }

    @Test fun tooShortOrAWobbleIsNothing() {
        assertNull(right(1000f, 99f, 0f))
        assertNull(right(1000f, 5f, 3f))
        assertTrue(right(1000f, 100f, 0f) != null)
    }

    @Test fun sensitivityScalesTheDistance() {
        assertNull(right(1000f, 80f, 0f, sens = 1f))
        assertEquals(Direction.STRAIGHT, right(1000f, 80f, 0f, sens = 1.5f)?.direction)
        assertNull("low sensitivity needs a longer swipe", right(1000f, 140f, 0f, sens = 0.6f))
        assertEquals("sensitivity is clamped", 100f / 1.6f, EdgeClassifier.threshold(100f, 9f), 0.01f)
    }

    @Test fun zonesFollowTheSplitAndOutsideIsIgnored() {
        assertEquals(Zone.TOP, right(400f, 200f, 0f)?.zone)
        assertEquals(Zone.MIDDLE, right(1000f, 200f, 0f)?.zone)
        assertEquals(Zone.BOTTOM, right(1600f, 200f, 0f)?.zone)
        assertNull("above the handle", right(100f, 200f, 0f))
        assertNull("below the handle", right(1900f, 200f, 0f))
        val custom = ZoneSplit(0.1f, 0.5f, 0.6f, 0.9f)
        assertEquals(Zone.TOP, right(900f, 200f, 0f, split = custom)?.zone)
    }

    @Test fun liveDirectionAndHoldSlop() {
        assertNull(EdgeClassifier.liveDirection(Edge.RIGHT, EdgePoint(1000f, 500f), EdgePoint(995f, 500f), 10f))
        assertEquals(Direction.STRAIGHT, EdgeClassifier.liveDirection(Edge.RIGHT, EdgePoint(1000f, 500f), EdgePoint(980f, 502f), 10f))
        assertTrue(EdgeClassifier.stillHolding(EdgePoint(10f, 10f), EdgePoint(15f, 15f), 12f))
        assertFalse(EdgeClassifier.stillHolding(EdgePoint(10f, 10f), EdgePoint(30f, 10f), 12f))
    }

    @Test fun aBrokenSplitIsMadeSane() {
        val s = ZoneSplit(0.9f, 0.1f, 0.05f, 0.2f).sane()
        assertTrue(s.start < s.topEnd && s.topEnd < s.bottomStart && s.bottomStart < s.end)
        assertNull("no screen height, no gesture", EdgeClassifier.classify(Edge.RIGHT, EdgePoint(1f, 1f), EdgePoint(0f, 1f), 0f, false, 1f))
    }

    @Test fun describeReadsLikeTheTestPad() {
        assertEquals("Right · middle · diagonal up · short", EdgeGesture(Edge.RIGHT, Zone.MIDDLE, Direction.DIAGONAL_UP, Variant.SHORT).describe())
    }
}
