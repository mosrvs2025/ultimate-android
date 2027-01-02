package app.ultimate.retouch

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableSharedFlow

/** The sums behind walking into a photo, apart from Android so they are tested. */
internal object WalkMath {
    private const val PATCH = 14
    private const val SIDE = 518
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val SPREAD = floatArrayOf(0.229f, 0.224f, 0.225f)

    /** The size the depth model is given: the long side near 518, both sides whole patches. */
    fun size(w: Int, h: Int): Pair<Int, Int> {
        val k = SIDE.toFloat() / max(w, h)
        fun side(v: Int) = max(1, (v * k / PATCH).roundToInt()) * PATCH
        return side(w) to side(h)
    }

    /** Pixels as the model wants them: all the reds, then greens, then blues. */
    fun input(rgb: IntArray): FloatArray {
        val n = rgb.size
        return FloatArray(n * 3) { i -> val c = i / n; ((rgb[i % n] shr (16 - 8 * c) and 255) / 255f - MEAN[c]) / SPREAD[c] }
    }

    /** What came out, as greys: white is nearest. A picture with no depth at all stays in the middle. */
    fun grey(d: FloatArray): IntArray {
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (v in d) if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
        val span = hi - lo
        return IntArray(d.size) { i ->
            val g = if (span > 1e-6f && d[i].isFinite()) ((d[i] - lo) / span * 255).roundToInt().coerceIn(0, 255) else 128
            -0x1000000 or (g shl 16) or (g shl 8) or g
        }
    }

    /** Where to look, from how far the phone has turned since you started (in radians). */
    fun look(roll: Float, pitch: Float): Pair<Float, Float> = (roll / 0.5f * 0.3f).coerceIn(-0.35f, 0.35f) to (-pitch / 0.5f * 0.2f).coerceIn(-0.22f, 0.22f)
}

/** What reaches the open photo from the watch. */
internal object WalkLinks {
    sealed interface Said {
        /** Each from -1 to 1. */ data class Look(val x: Float, val y: Float) : Said
        data object Save : Said
    }

    val said = MutableSharedFlow<Said>(extraBufferCapacity = 4)

    fun parse(message: String): Said? {
        if (message == "walk:save") return Said.Save
        val p = message.split(':')
        if (p.size != 3 || p[0] != "walk") return null
        val x = p[1].toIntOrNull() ?: return null; val y = p[2].toIntOrNull() ?: return null
        return Said.Look(x.coerceIn(-100, 100) / 100f, y.coerceIn(-100, 100) / 100f)
    }

    fun receive(message: String): Boolean {
        if (!message.startsWith("walk:")) return false
        parse(message)?.let { said.tryEmit(it) }
        return true
    }
}
