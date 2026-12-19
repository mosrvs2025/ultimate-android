package app.ultimate.drive

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The front camera's seat belt look (an experiment). It looks for a strap: a band running diagonally from one shoulder to the
 * opposite hip. A belt's two edges make strong edges across that diagonal and few along it, on one diagonal only. Shirts with
 * stripes, checks or plain cloth don't do that, or do it on both diagonals alike.
 *
 * It only ever says a strap is seen, not seen, or that it can't tell. It never says the belt is buckled: a strap over the
 * shoulder that isn't clicked in looks the same.
 */
object BeltStrap {
    enum class Look { Seen, NotSeen, CantTell }

    /** A point in picture pixels. */
    data class Pt(val x: Float, val y: Float)

    data class Result(val look: Look, val a: Float = 0f, val b: Float = 0f, val why: String = "")

    /** How strongly the edges must run across a diagonal (0.5 is what random texture gives). */
    const val STRONG = 0.72f
    /** How much more one diagonal must have than the other. */
    const val APART = 0.2f

    /**
     * [luma] is a grey picture, [w] by [h], 0..255 per pixel. The four points are the shoulders and hips from a body tracker;
     * a hip is null when the camera can't see it (seated, a phone up on the dash), and is then guessed below its shoulder.
     */
    fun look(luma: IntArray, w: Int, h: Int, leftShoulder: Pt?, rightShoulder: Pt?, leftHip: Pt?, rightHip: Pt?): Result {
        if (leftShoulder == null || rightShoulder == null) return Result(Look.CantTell, why = "No shoulders in view")
        val span = hypot(leftShoulder.x - rightShoulder.x, leftShoulder.y - rightShoulder.y)
        if (span < w * 0.12f) return Result(Look.CantTell, why = "Too far from the camera")
        val drop = span * 1.4f
        val lh = leftHip ?: Pt(leftShoulder.x, leftShoulder.y + drop)
        val rh = rightHip ?: Pt(rightShoulder.x, rightShoulder.y + drop)
        var sum = 0L; var n = 0
        val x0 = max(0, min(leftShoulder.x, rightShoulder.x).toInt()); val x1 = min(w - 1, max(leftShoulder.x, rightShoulder.x).toInt())
        val y0 = max(0, min(leftShoulder.y, rightShoulder.y).toInt()); val y1 = min(h - 1, max(lh.y, rh.y).toInt())
        for (y in y0..y1 step 2) for (x in x0..x1 step 2) { sum += luma[y * w + x]; n++ }
        if (n < 50) return Result(Look.CantTell, why = "Chest not in view")
        if (sum / n < 35) return Result(Look.CantTell, why = "Too dark to see")
        val a = across(luma, w, h, leftShoulder, rh, span) ?: return Result(Look.CantTell, why = "Chest not in view")
        val b = across(luma, w, h, rightShoulder, lh, span) ?: return Result(Look.CantTell, why = "Chest not in view")
        if (a.second < 40f && b.second < 40f) return Result(Look.CantTell, a.first, b.first, "Too little detail to see")
        val hi = max(a.first, b.first); val lo = min(a.first, b.first)
        return if (hi >= STRONG && hi - lo >= APART) Result(Look.Seen, a.first, b.first) else Result(Look.NotSeen, a.first, b.first)
    }

    /**
     * Along the middle of the line from [from] to [to], in a corridor a quarter of the shoulders' width: the share of edge
     * strength that runs across the line (gradient along the line's normal), and the mean edge strength. Null when the corridor is off the picture.
     */
    internal fun across(luma: IntArray, w: Int, h: Int, from: Pt, to: Pt, span: Float): Pair<Float, Float>? {
        val dx = to.x - from.x; val dy = to.y - from.y
        val len = hypot(dx, dy); if (len < 4f) return null
        val ux = dx / len; val uy = dy / len
        val nx = -uy; val ny = ux
        val half = span * 0.12f
        var acrossE = 0.0; var alongE = 0.0; var mag = 0.0; var n = 0
        var t = len * 0.2f
        while (t <= len * 0.85f) {
            var s = -half
            while (s <= half) {
                val x = (from.x + ux * t + nx * s).toInt(); val y = (from.y + uy * t + ny * s).toInt()
                if (x in 1 until w - 1 && y in 1 until h - 1) {
                    val i = y * w + x
                    val gx = (luma[i - w + 1] + 2 * luma[i + 1] + luma[i + w + 1]) - (luma[i - w - 1] + 2 * luma[i - 1] + luma[i + w - 1])
                    val gy = (luma[i + w - 1] + 2 * luma[i + w] + luma[i + w + 1]) - (luma[i - w - 1] + 2 * luma[i - w] + luma[i - w + 1])
                    val pn = gx * nx + gy * ny; val pu = gx * ux + gy * uy
                    acrossE += (pn * pn).toDouble(); alongE += (pu * pu).toDouble(); mag += abs(gx) + abs(gy); n++
                }
                s += 1f
            }
            t += 1f
        }
        if (n < 30) return null
        val total = acrossE + alongE
        return (if (total <= 0.0) 0.5f else (acrossE / total).toFloat()) to (mag / n).toFloat()
    }

    /**
     * Steadies the answer over a few looks so one odd frame doesn't flip it: a strap counts as seen after two of the last three
     * looks saw it, and as not seen after three in a row didn't. Anything else is "can't tell yet".
     */
    class Steady {
        private val last = ArrayDeque<Look>()
        fun add(l: Look): Look {
            last.addLast(l); while (last.size > 3) last.removeFirst()
            val seen = last.count { it == Look.Seen }
            return when {
                seen >= 2 -> Look.Seen
                last.size == 3 && last.all { it == Look.NotSeen } -> Look.NotSeen
                else -> Look.CantTell
            }
        }
        fun clear() = last.clear()
    }
}
