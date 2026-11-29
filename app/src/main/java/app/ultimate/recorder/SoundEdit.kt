package app.ultimate.recorder

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Taking the long silences out of a recording: which stretches to keep, and where a moment of the original lands in the shortened one
 * (so bookmarks and the transcript follow). Works on loudness per [step] ms. Pure, so it is tested.
 */
object SilencePlan {
    /**
     * Stretches to keep, in ms: everything except silences of at least [minSilenceMs], each of which is shortened to [keepMs] (so
     * speech doesn't run together). A stretch is silent when every window in it is below [quiet].
     */
    fun keep(levels: FloatArray, step: Long = 100, quiet: Float = 120f, minSilenceMs: Long = 1_500, keepMs: Long = 400): List<LongRange> {
        val total = levels.size * step
        if (levels.isEmpty()) return emptyList()
        val out = mutableListOf<LongRange>()
        var cursor = 0L
        var i = 0
        while (i < levels.size) {
            if (levels[i] < quiet) {
                var j = i
                while (j < levels.size && levels[j] < quiet) j++
                val from = i * step; val to = j * step
                if (to - from >= minSilenceMs) {
                    // Keep a little of the pause on each side, take out the middle.
                    val half = keepMs / 2
                    val cutStart = if (from == 0L) 0L else from + half
                    val cutEnd = if (to == total) total else to - half
                    if (cutStart > cursor) out += cursor until cutStart
                    cursor = cutEnd
                }
                i = j
            } else i++
        }
        if (cursor < total) out += cursor until total
        return out.filter { it.last >= it.first }
    }

    /** How long the shortened recording is. */
    fun length(ranges: List<LongRange>) = ranges.sumOf { it.last + 1 - it.first }

    /** Where [ms] of the original is in the shortened recording, or null when it fell in a silence that was taken out. */
    fun map(ms: Long, ranges: List<LongRange>): Long? {
        var before = 0L
        for (r in ranges) {
            if (ms < r.first) return null
            if (ms <= r.last) return before + (ms - r.first)
            before += r.last + 1 - r.first
        }
        return null
    }

    /** Where a stretch [startMs]..[endMs] lands: its kept part, joined. Null when all of it was silence. */
    fun mapSpan(startMs: Long, endMs: Long, ranges: List<LongRange>): Pair<Long, Long>? {
        val inside = ranges.filter { it.last >= startMs && it.first < endMs }
        if (inside.isEmpty()) return null
        val a = map(maxOf(startMs, inside.first().first), ranges) ?: return null
        val b = map(minOf(endMs - 1, inside.last().last), ranges) ?: return null
        return a to b + 1
    }
}

/** A spectrogram: how loud each pitch is over time, from 16 kHz mono samples. Pure (a plain radix-2 FFT), so it is tested. */
object Spectro {
    /** Magnitudes in dB (about -100 to 0) per frame (rows) and frequency bin (columns, 0 to 8 kHz), [size] samples a frame, [hop] apart. */
    fun compute(pcm: ShortArray, size: Int = 512, hop: Int = 256): Array<FloatArray> {
        require(size and (size - 1) == 0) { "size must be a power of two" }
        if (pcm.size < size) return emptyArray()
        val window = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / (size - 1)) }
        val frames = (pcm.size - size) / hop + 1
        val re = DoubleArray(size); val im = DoubleArray(size)
        return Array(frames) { f ->
            for (k in 0 until size) { re[k] = pcm[f * hop + k] / 32768.0 * window[k]; im[k] = 0.0 }
            fft(re, im)
            FloatArray(size / 2) { b -> val m = sqrt(re[b] * re[b] + im[b] * im[b]) / (size / 4.0); (20 * log10(m.coerceAtLeast(1e-5))).toFloat() }
        }
    }

    /** The frequency of bin [bin] at 16 kHz with frames of [size]. */
    fun hz(bin: Int, size: Int = 512, rate: Int = 16_000) = bin * rate.toDouble() / size

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            for (i in 0 until n step len) for (k in 0 until len / 2) {
                val c = cos(ang * k); val s = sin(ang * k)
                val ur = re[i + k]; val ui = im[i + k]
                val vr = re[i + k + len / 2] * c - im[i + k + len / 2] * s; val vi = re[i + k + len / 2] * s + im[i + k + len / 2] * c
                re[i + k] = ur + vr; im[i + k] = ui + vi; re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
            }
            len = len shl 1
        }
    }
}
