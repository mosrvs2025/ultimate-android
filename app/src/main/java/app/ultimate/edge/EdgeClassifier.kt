package app.ultimate.edge

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Which side of the screen a swipe starts on. */
enum class Edge(val label: String) { LEFT("Left"), RIGHT("Right") }

/** The third of an edge a swipe starts in. */
enum class Zone(val label: String) { TOP("Top"), MIDDLE("Middle"), BOTTOM("Bottom") }

/** Which way the thumb went, seen from the edge: straight in, or slanted up or down. */
enum class Direction(val label: String) { STRAIGHT("Straight"), DIAGONAL_UP("Diagonal up"), DIAGONAL_DOWN("Diagonal down") }

/** A quick swipe, or a swipe that stops and holds before letting go. */
enum class Variant(val label: String) { SHORT("Swipe"), HOLD("Swipe & hold") }

/** A point in screen pixels. Plain numbers, so the sums are tested without a phone. */
data class EdgePoint(val x: Float, val y: Float)

/** One finished gesture: what the edge, zone, direction and variant were. Each one is a slot an action is put in. */
data class EdgeGesture(val edge: Edge, val zone: Zone, val direction: Direction, val variant: Variant) {
    fun describe(): String = "${edge.label} · ${zone.label.lowercase()} · ${direction.label.lowercase()} · ${if (variant == Variant.HOLD) "hold" else "short"}"
}

/**
 * Where the zones of an edge begin and end, as fractions of the screen's height. The handle covers [start] to [end], split at
 * [topEnd] and [bottomStart]: top is start..topEnd, middle topEnd..bottomStart, bottom bottomStart..end.
 */
data class ZoneSplit(val start: Float = 0.15f, val topEnd: Float = 0.38f, val bottomStart: Float = 0.62f, val end: Float = 0.85f) {
    /** The zone a finger that went down at [fraction] of the height is in, or null when it is outside the handle. */
    fun zoneAt(fraction: Float): Zone? = when {
        fraction < start || fraction > end -> null
        fraction < topEnd -> Zone.TOP
        fraction < bottomStart -> Zone.MIDDLE
        else -> Zone.BOTTOM
    }

    val length get() = end - start
    val centre get() = (start + end) / 2f

    /** The handle as long and as high up as asked, its three zones in the same proportions. Kept on the screen. */
    fun placed(length: Float, centre: Float): ZoneSplit {
        val l = length.coerceIn(0.2f, 1f); val s = (centre - l / 2f).coerceIn(0f, 1f - l); val now = sane(); val k = l / now.length
        return ZoneSplit(s, s + (now.topEnd - now.start) * k, s + (now.bottomStart - now.start) * k, s + l).sane()
    }

    /** The same split, kept in order and inside the screen whatever was typed or dragged. */
    fun sane(): ZoneSplit {
        val s = start.coerceIn(0f, 0.8f); val e = end.coerceIn(0.2f, 1f).coerceAtLeast(s + 0.2f)
        val t = topEnd.coerceIn(s + 0.05f, e - 0.10f); val b = bottomStart.coerceAtLeast(t + 0.05f).coerceAtMost(e - 0.05f)
        return ZoneSplit(s, t, b, e)
    }
}

/**
 * Turns a drag from an edge into a gesture. No Android types and no clocks: the caller says how far the finger went and whether
 * it held, so every rule here is unit-tested.
 *
 * - The finger must go inward at least [thresholdPx] divided by the sensitivity (more sensitive = shorter swipe).
 * - The angle from "straight in": under 30° is straight, 30° to 75° is a diagonal (up or down), steeper is a vertical drag
 *   (scrolling along the edge), which is not ours and is ignored.
 */
object EdgeClassifier {
    const val STRAIGHT_MAX_DEG = 30.0
    const val DIAGONAL_MAX_DEG = 75.0

    /** How far in a swipe has to go, after sensitivity (0.6 = needs a longer swipe, 1.6 = a shorter one). */
    fun threshold(thresholdPx: Float, sensitivity: Float): Float = thresholdPx / sensitivity.coerceIn(0.6f, 1.6f)

    /** Pixels the finger moved away from the edge (positive is inward) and up/down (negative is up). */
    fun inward(edge: Edge, start: EdgePoint, now: EdgePoint): Float = if (edge == Edge.RIGHT) start.x - now.x else now.x - start.x

    /** The direction the drag points now, for the arrow while the finger is still down; null while it is too short or vertical. */
    fun liveDirection(edge: Edge, start: EdgePoint, now: EdgePoint, minPx: Float): Direction? {
        val dx = inward(edge, start, now); val dy = now.y - start.y
        if (hypot(dx, dy) < minPx || dx <= 0f) return null
        val deg = Math.toDegrees(atan2(abs(dy).toDouble(), dx.toDouble()))
        return when {
            deg < STRAIGHT_MAX_DEG -> Direction.STRAIGHT
            deg <= DIAGONAL_MAX_DEG -> if (dy < 0) Direction.DIAGONAL_UP else Direction.DIAGONAL_DOWN
            else -> null
        }
    }

    /** True once the drag has gone far enough inward to count as a swipe. */
    fun passed(edge: Edge, start: EdgePoint, now: EdgePoint, thresholdPx: Float, sensitivity: Float): Boolean =
        inward(edge, start, now) >= threshold(thresholdPx, sensitivity)

    /**
     * The gesture for a drag that began at [start] and ended at [end] on a screen [screenH] tall, or null when it doesn't count
     * (too short, vertical, outward, or started outside the handle).
     */
    fun classify(
        edge: Edge, start: EdgePoint, end: EdgePoint, screenH: Float, held: Boolean,
        thresholdPx: Float, sensitivity: Float = 1f, split: ZoneSplit = ZoneSplit(),
    ): EdgeGesture? {
        if (screenH <= 0f) return null
        val zone = split.sane().zoneAt(start.y / screenH) ?: return null
        if (!passed(edge, start, end, thresholdPx, sensitivity)) return null
        val dir = liveDirection(edge, start, end, 0f) ?: return null
        return EdgeGesture(edge, zone, dir, if (held) Variant.HOLD else Variant.SHORT)
    }

    /** Whether a finger that has stopped is still "holding": it moved less than [slopPx] since the last time it rested. */
    fun stillHolding(rest: EdgePoint, now: EdgePoint, slopPx: Float): Boolean = hypot(now.x - rest.x, now.y - rest.y) <= slopPx
}
