package app.ultimate.edge

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One cubic curve of an outline: two control points and where it ends (it starts where the last one ended). */
data class Cubic(val c1: EdgePoint, val c2: EdgePoint, val end: EdgePoint)

/**
 * The goo's outline for one frame: start at [start], follow [curves], and close back along the screen edge. [arrow] is the
 * chevron that floats ahead of the blob (a closed polygon), [finger] and [blobR] the round end under the thumb.
 */
data class Membrane(val start: EdgePoint, val curves: List<Cubic>, val arrow: List<EdgePoint>, val finger: EdgePoint, val blobR: Float, val stretch: Float)

/**
 * The sums behind the gooey edge drawing, shared by the live overlay ([GooView]) and the settings preview, and unit-tested.
 * All sizes are in pixels; [GooSizes] scales the dp defaults by the screen density.
 *
 * Shape: a wide soft bulge hugging the edge, two curves that neck in as it stretches (like pulled honey), and a round blob
 * under the thumb. The bulge narrows and the neck thins the further it is pulled, so a long pull looks stretched.
 */
object GooGeometry {
    private const val K = 0.5523f // control-point length for a quarter circle drawn with a cubic

    data class GooSizes(val baseHalf: Float, val minBaseHalf: Float, val blobR: Float, val maxStretch: Float, val arrowLen: Float, val arrowGap: Float, val holdR: Float) {
        companion object {
            fun of(density: Float) = GooSizes(92f * density, 36f * density, 25f * density, 320f * density, 19f * density, 9f * density, 32f * density)
        }
    }

    /** The unit vector a [direction] points, seen from [edge] (right edge swipes go left, so x is negative). */
    fun dirVector(edge: Edge, direction: Direction): EdgePoint {
        val sx = if (edge == Edge.RIGHT) -1f else 1f
        val d = 0.7071f
        return when (direction) {
            Direction.STRAIGHT -> EdgePoint(sx, 0f)
            Direction.DIAGONAL_UP -> EdgePoint(sx * d, -d)
            Direction.DIAGONAL_DOWN -> EdgePoint(sx * d, d)
        }
    }

    /** The x of the screen edge the goo grows from. */
    fun edgeX(edge: Edge, screenW: Float): Float = if (edge == Edge.RIGHT) screenW else 0f

    /**
     * The outline for a finger at [finger] that went down at [startY] on [edge] of a screen [screenW] wide. [direction] aims the
     * arrow (null hides it, while the drag is still too short to say).
     */
    fun membrane(edge: Edge, screenW: Float, startY: Float, finger: EdgePoint, direction: Direction?, s: GooSizes): Membrane {
        val ex = edgeX(edge, screenW)
        val inX = if (edge == Edge.RIGHT) -1f else 1f
        // Keep the blob on the screen side of the edge, a little way in, so a finger right on the edge still shows a drop.
        val fx = if (edge == Edge.RIGHT) min(finger.x, ex - s.blobR * 0.6f) else max(finger.x, ex + s.blobR * 0.6f)
        val f = EdgePoint(fx, finger.y)
        // The base slides a quarter of the way after the thumb, so a diagonal pull leans instead of shearing.
        val by = startY + (f.y - startY) * 0.25f
        val len = hypot(f.x - ex, f.y - by)
        val t = (len / s.maxStretch).coerceIn(0f, 1f)
        val half = max(s.minBaseHalf, s.baseHalf * (1f - 0.55f * t))
        val r = s.blobR * (1f - 0.25f * t)
        val ux = (f.x - ex) / max(len, 1f); val uy = (f.y - by) / max(len, 1f)
        val nx = -uy; val ny = ux // perpendicular, pointing "up" for the right edge
        // Make n point towards the top base corner, whichever edge.
        val sign = if (ny <= 0f) 1f else -1f
        val px = nx * sign; val py = ny * sign
        val b1 = EdgePoint(ex, by - half); val b2 = EdgePoint(ex, by + half)
        val t1 = EdgePoint(f.x + px * r, f.y + py * r); val t2 = EdgePoint(f.x - px * r, f.y - py * r)
        val front = EdgePoint(f.x + ux * r, f.y + uy * r)
        val neck = r * (1.45f - 0.6f * t)
        val mid = EdgePoint(ex + (f.x - ex) * 0.55f, by + (f.y - by) * 0.55f)
        val hug = len * 0.32f
        val curves = listOf(
            Cubic(EdgePoint(ex + inX * hug, b1.y), EdgePoint(mid.x + px * neck, mid.y + py * neck), t1),
            Cubic(EdgePoint(t1.x + ux * r * K, t1.y + uy * r * K), EdgePoint(front.x + px * r * K, front.y + py * r * K), front),
            Cubic(EdgePoint(front.x - px * r * K, front.y - py * r * K), EdgePoint(t2.x + ux * r * K, t2.y + uy * r * K), t2),
            Cubic(EdgePoint(mid.x - px * neck, mid.y - py * neck), EdgePoint(ex + inX * hug, b2.y), b2),
        )
        return Membrane(b1, curves, if (direction == null) emptyList() else arrow(edge, f, r, direction, s), f, r, t)
    }

    /** The chevron ahead of the blob, pointing [direction]: tip, one wing, the notch, the other wing. */
    fun arrow(edge: Edge, finger: EdgePoint, blobR: Float, direction: Direction, s: GooSizes): List<EdgePoint> {
        val d = dirVector(edge, direction)
        val px = -d.y; val py = d.x
        val tipD = blobR + s.arrowGap + s.arrowLen
        val tip = EdgePoint(finger.x + d.x * tipD, finger.y + d.y * tipD)
        val back = EdgePoint(tip.x - d.x * s.arrowLen, tip.y - d.y * s.arrowLen)
        val w = s.arrowLen * 0.75f
        val notch = EdgePoint(tip.x - d.x * s.arrowLen * 0.55f, tip.y - d.y * s.arrowLen * 0.55f)
        return listOf(tip, EdgePoint(back.x + px * w, back.y + py * w), notch, EdgePoint(back.x - px * w, back.y - py * w))
    }

    /** Where the blob is during the snap-back after letting go: [p] from 0 (where the finger lifted) to 1 (back in the edge). */
    fun release(edge: Edge, screenW: Float, startY: Float, lifted: EdgePoint, p: Float): EdgePoint {
        val e = easeOutBack(p.coerceIn(0f, 1f))
        val ex = edgeX(edge, screenW)
        return EdgePoint(lifted.x + (ex - lifted.x) * e, lifted.y + (startY - lifted.y) * e)
    }

    /** The hold circle's radius while it forms: [p] 0..1, with a small overshoot so it lands with a bounce. */
    fun holdRadius(p: Float, s: GooSizes): Float = s.holdR * easeOutBack(p.coerceIn(0f, 1f))

    /** Ease out with a slight overshoot (the elastic "snap"), clamped to finish exactly at 1. */
    fun easeOutBack(p: Float): Float {
        if (p >= 1f) return 1f
        if (p <= 0f) return 0f
        val c1 = 1.4f; val c3 = c1 + 1f
        val q = p - 1f
        return 1f + c3 * q * q * q + c1 * q * q
    }

    /** Distance between two points (used by tests and the view). */
    fun dist(a: EdgePoint, b: EdgePoint): Float = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))
}
