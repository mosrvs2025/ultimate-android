package app.ultimate.drive

import android.graphics.Bitmap
import kotlin.math.roundToInt

/** Reads text in a picture, on the phone. Made by SignReaders in Ultimate+; other editions have none. */
interface SignEyes : AutoCloseable {
    /** The words in [b], in fractions of it. */
    fun read(b: Bitmap): List<RoadWord>
}

/** Which part of the camera's picture to read, and how to put what was read back into the whole. */
data class SignLook(val road: Boolean, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun whole(w: RoadWord) = w.copy(left = left + w.left * (right - left), right = left + w.right * (right - left), top = top + w.top * (bottom - top), bottom = top + w.bottom * (bottom - top), road = road)

    companion object {
        /** Signs stand beside and above the road: everything from the sky's lower part to a little below the horizon. */
        fun signs(portrait: Boolean, hood: Float) = if (portrait) SignLook(false, 0f, 0.27f, 1f, minOf(0.60f, hood)) else SignLook(false, 0f, 0.08f, 1f, minOf(0.72f, hood))
        /** Words on the tarmac: the strip between the horizon and your bonnet, in the middle. */
        fun road(portrait: Boolean, hood: Float): SignLook { val top = if (portrait) 0.5f else 0.48f; return SignLook(true, 0.1f, top, 0.9f, maxOf(hood, top + 0.1f)) }
        /** Painted words are long and lie flat, so they look squashed: they are pulled this much taller before reading. */
        const val TALLER = 2.5f
    }
}

/** The arithmetic round the two models, on its own so it can be tested. */
object SignMath {
    data class Spot(val left: Int, val top: Int, val right: Int, val bottom: Int, val score: Float)

    /** A size the finder takes: both sides a multiple of 32, about as wide as [width]. */
    fun size(w: Int, h: Int, width: Int): Pair<Int, Int> {
        fun r(v: Float) = ((v / 32f).roundToInt() * 32).coerceAtLeast(32)
        return r(width.toFloat()) to r(h * width.toFloat() / w) }

    /** Patches of the finder's map that are text: joined-up points over [on], grown a little (it marks only the core of the letters). */
    fun spots(map: FloatArray, w: Int, h: Int, on: Float = 0.3f, sure: Float = 0.5f): List<Spot> {
        val seen = BooleanArray(w * h); val stack = IntArray(w * h); val out = ArrayList<Spot>()
        for (i in map.indices) {
            if (seen[i] || map[i] < on) continue
            var n = 0; stack[n++] = i; seen[i] = true; var x0 = w; var x1 = 0; var y0 = h; var y1 = 0; var sum = 0f; var count = 0
            while (n > 0) { val k = stack[--n]; val x = k % w; val y = k / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; sum += map[k]; count++
                fun go(j: Int) { if (!seen[j] && map[j] >= on) { seen[j] = true; stack[n++] = j } }
                if (x > 0) go(k - 1); if (x < w - 1) go(k + 1); if (y > 0) go(k - w); if (y < h - 1) go(k + w) }
            val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
            if (bw < 4 || bh < 3 || count < 14 || sum / count < sure) continue
            val grow = (bw.toFloat() * bh * 1.6f / (2f * (bw + bh))).roundToInt().coerceAtLeast(1)
            out += Spot((x0 - grow).coerceAtLeast(0), (y0 - grow).coerceAtLeast(0), (x1 + 1 + grow).coerceAtMost(w), (y1 + 1 + grow).coerceAtMost(h), sum / count)
        }
        return out
    }

    /** The reader's steps into text: the best letter at each step, repeats and gaps left out. [letters] starts at step value 1. */
    fun text(p: FloatArray, steps: Int, kinds: Int, letters: List<String>): Pair<String, Float> {
        val s = StringBuilder(); var last = 0; var sum = 0f; var n = 0
        for (t in 0 until steps) { var best = 0; var v = -1f; for (k in 0 until kinds) { val q = p[t * kinds + k]; if (q > v) { v = q; best = k } }
            if (best != 0 && best != last) { s.append(letters.getOrElse(best - 1) { "" }); sum += v; n++ }; last = best }
        return s.toString() to if (n == 0) 0f else sum / n
    }
}
