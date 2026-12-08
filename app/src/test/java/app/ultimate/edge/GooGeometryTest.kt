package app.ultimate.edge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The goo's shape: it hugs the edge, ends under the thumb, stretches thinner, and the arrow points the right way. */
class GooGeometryTest {
    private val s = GooGeometry.GooSizes.of(1f)

    @Test fun membraneStartsAndEndsOnTheEdgeAndReachesTheFinger() {
        val m = GooGeometry.membrane(Edge.RIGHT, 400f, 400f, EdgePoint(300f, 400f), Direction.STRAIGHT, s)
        assertEquals(400f, m.start.x, 0.01f)
        assertEquals(400f, m.curves.last().end.x, 0.01f)
        assertEquals(4, m.curves.size)
        val front = m.curves[1].end
        assertTrue("the blob's front is past the finger, towards the middle", front.x < 300f)
    }

    @Test fun stretchingNarrowsTheBase() {
        val near = GooGeometry.membrane(Edge.RIGHT, 400f, 400f, EdgePoint(370f, 400f), null, s)
        val far = GooGeometry.membrane(Edge.RIGHT, 400f, 400f, EdgePoint(150f, 400f), null, s)
        val baseNear = near.curves.last().end.y - near.start.y
        val baseFar = far.curves.last().end.y - far.start.y
        assertTrue(baseFar < baseNear)
        assertTrue(far.stretch > near.stretch)
        assertTrue(far.blobR < near.blobR)
        assertTrue("no arrow while the direction isn't known", near.arrow.isEmpty())
    }

    @Test fun arrowPointsTheClassifiedWayAndIsMirroredOnTheLeft() {
        val up = GooGeometry.arrow(Edge.RIGHT, EdgePoint(200f, 400f), 20f, Direction.DIAGONAL_UP, s)
        assertTrue(up[0].x < 200f && up[0].y < 400f)
        val left = GooGeometry.arrow(Edge.LEFT, EdgePoint(200f, 400f), 20f, Direction.STRAIGHT, s)
        assertTrue(left[0].x > 200f); assertEquals(400f, left[0].y, 0.01f)
        val down = GooGeometry.arrow(Edge.LEFT, EdgePoint(200f, 400f), 20f, Direction.DIAGONAL_DOWN, s)
        assertTrue(down[0].x > 200f && down[0].y > 400f)
    }

    @Test fun aFingerOnTheEdgeStillShowsADropInside() {
        val m = GooGeometry.membrane(Edge.LEFT, 400f, 400f, EdgePoint(-10f, 400f), null, s)
        assertTrue(m.finger.x > 0f)
    }

    @Test fun releaseSnapsBackToTheEdgeAndHoldLandsOnSize() {
        val end = GooGeometry.release(Edge.RIGHT, 400f, 500f, EdgePoint(200f, 300f), 1f)
        assertEquals(400f, end.x, 0.01f); assertEquals(500f, end.y, 0.01f)
        assertEquals(EdgePoint(200f, 300f), GooGeometry.release(Edge.RIGHT, 400f, 500f, EdgePoint(200f, 300f), 0f))
        assertEquals(s.holdR, GooGeometry.holdRadius(1f, s), 0.01f)
        assertEquals(0f, GooGeometry.holdRadius(0f, s), 0.01f)
        assertTrue("it overshoots a little on the way (elastic)", (1..99).any { GooGeometry.easeOutBack(it / 100f) > 1f })
    }
}
