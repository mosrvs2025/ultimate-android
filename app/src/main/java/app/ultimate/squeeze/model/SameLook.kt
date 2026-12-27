package app.ultimate.squeeze.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Finds the smallest bitrate at which a video still looks the same, by trying a few seconds of it. Pure: the encoding and the frames
 * come from [app.ultimate.squeeze.engine.SameLookTrial].
 */
object SameLook {
    /** Three pieces, so one calm or one busy moment doesn't decide for the whole video. */
    private const val PIECE_MS = 1_500L
    /** Frames compared in each trial. */
    const val FRAMES = 9
    /** Trials after the first, each halving what is left to search. */
    private const val STEPS = 3
    /** Never below this part of what Balanced spends. */
    const val FLOOR = 0.3
    /** A difference this small isn't seen, whatever Balanced gives. */
    const val UNSEEN = 0.022
    /** Otherwise it may lose this much more than Balanced does, which already looks like the original. */
    const val MORE = 1.3
    /** And never more than this on top, so a busy video that already loses a lot isn't made worse. */
    const val EXTRA = 0.012

    /** The pieces to try, as start and end in milliseconds. A short video is tried whole. */
    fun pieces(durationMs: Long): List<Pair<Long, Long>> {
        if (durationMs <= 0) return emptyList()
        if (durationMs < PIECE_MS * 4) return listOf(0L to durationMs)
        return listOf(0.15, 0.5, 0.82).map { at -> val s = (durationMs * at - PIECE_MS / 2).toLong().coerceIn(0, durationMs - PIECE_MS); s to s + PIECE_MS }
    }
    /** What to encode the comparison with, so close to the original that what is lost in it doesn't count. */
    fun reference(top: Int, source: Int): Int = max(top * 4L, source * 3L / 2).coerceIn(top.toLong(), 80_000_000L).toInt()

    /**
     * The bitrate to use, at most [top]. [loss] encodes the pieces at a bitrate and says how much was lost (0 is nothing), or null
     * when it couldn't; then [top] is used, which is what Balanced does.
     */
    suspend fun pick(top: Int, loss: suspend (Int) -> Double?): Int {
        val at = loss(top) ?: return top; val most = max(UNSEEN, min(at * MORE, at + EXTRA)); var good = top; var bad = top * FLOOR
        repeat(STEPS) { val mid = (good * bad).pow(0.5).roundToInt(); val l = loss(mid) ?: return good; if (l <= most) good = mid else bad = mid.toDouble() }
        return good
    }

    const val SIDE = 8
    /** Where to look in a frame of [w]×[h]: up to [most] blocks of 8×8, spread evenly over all of it. */
    fun spots(w: Int, h: Int, most: Int = 3_000): List<Pair<Int, Int>> {
        val cols = w / SIDE; val rows = h / SIDE; val all = cols.toLong() * rows; if (all <= 0) return emptyList(); val n = min(all, most.toLong()).toInt()
        // A step that shares nothing with the width, so the spots don't line up in stripes.
        return List(n) { i -> val k = i * all / n + if (n < all) (i * 7L) % (all / n).coerceAtLeast(1) else 0; ((k % cols) * SIDE).toInt() to ((k / cols) * SIDE).toInt() }
    }

    /** How different two pictures are, block by block: 0 is the same. 1 minus structural similarity (SSIM) of the brightness. [a] and [b] are 64 values a block. */
    fun lost(a: IntArray, b: IntArray): Double {
        require(a.size == b.size && a.size % 64 == 0); if (a.isEmpty()) return 0.0; var sum = 0.0; var o = 0
        while (o < a.size) {
            var ma = 0.0; var mb = 0.0; for (i in o until o + 64) { ma += a[i]; mb += b[i] }; ma /= 64; mb /= 64
            var va = 0.0; var vb = 0.0; var ab = 0.0; for (i in o until o + 64) { val x = a[i] - ma; val y = b[i] - mb; va += x * x; vb += y * y; ab += x * y }; va /= 64; vb /= 64; ab /= 64
            sum += (2 * ma * mb + 6.5025) * (2 * ab + 58.5225) / ((ma * ma + mb * mb + 6.5025) * (va + vb + 58.5225)); o += 64
        }
        return 1 - sum / (a.size / 64)
    }
    /** One number for a trial: the average, pulled toward the worst third, because that is what you notice. */
    fun together(l: List<Double>): Double = if (l.isEmpty()) 0.0 else (l.average() + l.sortedDescending().take((l.size + 2) / 3).average()) / 2
    /** Brightness of a pixel, 0 to 255. */
    fun luma(p: Int): Int = ((p shr 16 and 255) * 54 + (p shr 8 and 255) * 183 + (p and 255) * 19) shr 8
}
