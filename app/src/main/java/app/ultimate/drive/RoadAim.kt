package app.ultimate.drive

import kotlin.math.abs

/**
 * Which cars are in your lane. A phone never sits exactly straight in its holder, and roads bend, so the middle of the picture is not where you are going.
 * Three things say where you are: the lane lines when they can be seen, where those lines meet over time (straight ahead for this holder), and how the car
 * is turning right now.
 */
class RoadAim {
    /** Straight ahead, as a fraction across the picture. */
    var ahead = 0.5f; private set
    var looks = 0; private set
    private var lines: FloatArray? = null
    private var linesAt = Long.MIN_VALUE / 2

    /**
     * Lane lines as [RoadTrace.lanes] gives them: left and right x at the top, that row, left and right x at the bottom, that row (null when none).
     * [turning] is how fast the car turns (rad/s): the lines only teach where straight ahead is on a straight road.
     */
    fun lanes(atMs: Long, l: FloatArray?, turning: Float?) {
        if (l == null || l.size != 6) return
        lines = l; linesAt = atMs
        val meet = meet(l) ?: return
        if (turning == null || abs(turning) > 0.03f || meet !in 0.3f..0.7f) return
        looks++; ahead += (meet - ahead) * if (looks < 20) 0.15f else 0.03f
    }

    /** The holder was knocked: what was learned is about a picture that is gone. */
    fun reset() { ahead = 0.5f; looks = 0; lines = null; linesAt = Long.MIN_VALUE / 2 }

    /**
     * Whether [s] is in your lane. [bend] is how the path curves (1/m, positive to the right): turn rate over speed.
     */
    fun mine(atMs: Long, s: Seen, distanceM: Float, bend: Float = 0f): Boolean {
        val l = lines?.takeIf { atMs - linesAt <= FRESH_MS }
        // Lines on both sides of you at the car's own row settle it, as long as that row is where they were seen or only a little beyond.
        if (l != null) { val y = s.bottom; val span = l[5] - l[2]
            if (span > 0f && y in (l[2] - span * 0.35f)..(l[5] + span)) { val k = (y - l[2]) / span; val a = l[0] + (l[3] - l[0]) * k; val b = l[1] + (l[4] - l[1]) * k; if (b - a > s.width * 0.7f) return s.centerX in (a - s.width * 0.1f)..(b + s.width * 0.1f) } }
        val perM = s.width / s.kind.widthM; val off = (s.centerX - ahead) / perM - bend * distanceM * distanceM / 2f
        return abs(off) < HALF_M + SLACK / perM
    }

    companion object {
        const val FRESH_MS = 700L
        /** Half a lane less a hand's width: a car whose middle is further to the side than this is mostly in another lane. */
        const val HALF_M = 1.45f
        /** How far off the learned middle may be, as a fraction of the picture. */
        const val SLACK = 0.015f
        /** Where the two lines meet, across the picture. */
        fun meet(l: FloatArray): Float? { val top = l[1] - l[0]; val low = l[4] - l[3]; if (low - top < 0.05f) return null; val k = -top / (low - top); return l[0] + (l[3] - l[0]) * k }
        /** How the path bends, from the turn rate about the vertical (rad/s, positive to the left, as Android gives it) and the speed. */
        fun bend(yaw: Float?, mps: Float?): Float = if (yaw == null || mps == null || mps < 4f) 0f else (-yaw / mps).coerceIn(-0.05f, 0.05f)
    }
}

/** Keeps the boxes on the screen steady: they glide instead of jumping, and one missed look doesn't blink a car away. For the picture only, never for warnings. */
class BoxSteady {
    private class Held(var box: Seen, var atMs: Long, var looks: Int)
    private val held = ArrayList<Held>(); private var lead: Lead? = null; private var leadAt = 0L

    fun feed(v: RoadView): RoadView {
        val free = held.toMutableList(); var leadBox: Seen? = null
        for (s in v.seen) {
            val h = free.filter { it.box.kind == s.kind || (it.box.kind.vehicle && s.kind.vehicle) }.maxByOrNull { RoadFilter.iou(it.box, s) }?.takeIf { RoadFilter.iou(it.box, s) > 0.25f }
            val k = if (h == null) Held(s, v.atMs, 1).also(held::add) else h.also { free.remove(it); it.box = ease(it.box, s); it.atMs = v.atMs; it.looks++ }
            if (v.lead?.box == s) leadBox = k.box
        }
        held.removeAll { v.atMs - it.atMs > HOLD_MS || (it.atMs != v.atMs && it.looks < 3) }
        val l = v.lead
        if (l != null) { lead = l.copy(box = leadBox ?: l.box); leadAt = v.atMs }
        else lead = lead?.takeIf { p -> v.atMs - leadAt <= HOLD_MS && held.any { it.box == p.box } }
        return v.copy(seen = held.map { it.box }, lead = lead)
    }

    companion object {
        const val HOLD_MS = 600L
        private fun ease(a: Seen, b: Seen): Seen { fun m(x: Float, y: Float): Float { return x + (y - x) * 0.6f }
            return b.copy(left = m(a.left, b.left), top = m(a.top, b.top), right = m(a.right, b.right), bottom = m(a.bottom, b.bottom)) }
    }
}
