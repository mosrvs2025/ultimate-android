package app.ultimate.audio.model

import kotlin.math.abs
import kotlin.math.log10

/**
 * A quick listen to a recording, to pick the smallest setting that still sounds right: is it mostly talking, are both channels the
 * same sound (stereo that is really mono), and how much of it is long pauses. It hears a few short stretches spread through the file
 * ([Meter] is fed them), so it costs seconds, not a full decode. Pure maths on PCM, so it is tested.
 */
object SoundCheck {
    const val WINDOW_MS = 20
    /** Stretches heard, and how long each. */
    const val SAMPLES = 6
    const val SAMPLE_MS = 20_000L
    /** The channels count as the same sound when what differs between them is this far below what they share. */
    const val SAME_DB = -35.0
    /** Share of quiet moments (windows under half their second's average) above which it sounds like talking. */
    const val SPEECH_LOW_ENERGY = 0.32

    data class Result(
        val speech: Boolean,
        /** Two channels carrying the same sound: mono loses nothing. False for a mono source. */
        val sameChannels: Boolean,
        val stereo: Boolean,
        /** Share of the time [SilenceShortener] would take out (pauses over its minimum, less what it keeps). */
        val pauseShare: Double,
        /** Where quiet starts for this recording, in dBFS (a little above its own noise floor). */
        val quietDb: Float,
        val lowEnergyShare: Double,
        val heardMs: Long,
    )

    /** Where the stretches to hear start, spread evenly through [durationMs]. */
    fun sampleStarts(durationMs: Long, samples: Int = SAMPLES, lengthMs: Long = SAMPLE_MS): List<Long> {
        if (durationMs <= samples * lengthMs) return listOf(0L)
        val step = (durationMs - lengthMs) / (samples - 1)
        return (0 until samples).map { it * step }
    }

    /** Collects 20 ms readings from interleaved 16-bit PCM. Feed each stretch, calling [gap] between stretches. */
    class Meter(private val rate: Int, private val channels: Int) {
        private val window = (rate * WINDOW_MS / 1000).coerceAtLeast(1)
        internal val db = ArrayList<Float>()
        /** Marks where a new stretch began in [db], so a second's average doesn't straddle two parts of the file. */
        internal val starts = arrayListOf(0)
        private var sum = 0.0; private var n = 0
        var mid = 0.0; private set
        var side = 0.0; private set

        fun feed(pcm: ShortArray, count: Int) {
            var i = 0
            while (i + channels <= count) {
                val l = pcm[i].toDouble()
                val r = if (channels >= 2) pcm[i + 1].toDouble() else l
                val m = (l + r) / 2; val s = (l - r) / 2
                mid += m * m; side += s * s
                sum += m * m; n++
                if (n == window) { db += toDb(sum / n); sum = 0.0; n = 0 }
                i += channels
            }
        }

        fun gap() { sum = 0.0; n = 0; if (starts.last() != db.size) starts += db.size }

        fun result(): Result {
            val readings = db.toFloatArray()
            val quiet = quietDb(readings)
            val stereo = channels >= 2
            val same = stereo && mid > 0 && 10 * log10((side + 1e-9) / mid) < SAME_DB
            val low = lowEnergyShare(readings, starts)
            val pauses = pauseShare(readings, starts, quiet)
            return Result(low >= SPEECH_LOW_ENERGY, same, stereo, pauses, quiet, low, readings.size.toLong() * WINDOW_MS)
        }
    }

    fun toDb(meanSquare: Double): Float = (10 * log10(meanSquare.coerceAtLeast(1e-3) / (32768.0 * 32768.0))).toFloat()

    /** A little above the noise floor (the quietest tenth), never louder than -30 dB or quieter than -55 dB. */
    fun quietDb(db: FloatArray): Float {
        if (db.isEmpty()) return -45f
        val sorted = db.sorted()
        return (sorted[(sorted.size * 0.1).toInt().coerceIn(0, sorted.size - 1)] + 9f).coerceIn(-55f, -30f)
    }

    /**
     * The share of 20 ms windows quieter than half the average energy of their second. Talking keeps dropping between syllables and
     * words; music and steady sound mostly don't.
     */
    fun lowEnergyShare(db: FloatArray, starts: List<Int> = listOf(0)): Double {
        val per = 1000 / WINDOW_MS
        var low = 0; var total = 0
        val bounds = starts + db.size
        for (k in 0 until bounds.size - 1) {
            var a = bounds[k]
            while (a + per <= bounds[k + 1]) {
                val energy = (a until a + per).map { Math.pow(10.0, db[it] / 10.0) }
                val mean = energy.average()
                low += energy.count { it < 0.5 * mean }; total += per
                a += per
            }
        }
        return if (total == 0) 0.0 else low.toDouble() / total
    }

    /** The share [SilenceShortener] would remove: in each quiet run of at least its minimum, all but what it keeps. */
    fun pauseShare(db: FloatArray, starts: List<Int>, quietDb: Float, minRunMs: Long = SilenceShortener.MIN_RUN_MS, keepMs: Long = SilenceShortener.KEEP_MS): Double {
        if (db.isEmpty()) return 0.0
        var removed = 0L
        val bounds = starts + db.size
        for (k in 0 until bounds.size - 1) {
            var run = 0L
            fun close() { if (run >= minRunMs) removed += run - keepMs; run = 0 }
            for (i in bounds[k] until bounds[k + 1]) if (db[i] < quietDb) run += WINDOW_MS else close()
            close()
        }
        return removed.toDouble() / (db.size.toLong() * WINDOW_MS)
    }

    /**
     * The smallest setting that still sounds right for what was heard. Talking: Opus at 24 kbps (32 for real stereo), or MP3 level 7
     * where the phone can't make Opus. Music: MP3 level 2 (about 190 kbps, plays everywhere). Mono whenever both channels are the
     * same sound. The rest of [current] (trim, speed, tone, splitting) is kept.
     */
    fun suggest(r: Result, current: AudioSettings, opus: Boolean): AudioSettings {
        val mono = !r.stereo || r.sameChannels || (r.speech && current.mono)
        return when {
            r.speech && opus -> current.copy(format = OutFormat.Opus, kbps = if (mono) 24 else 32, mono = mono, vbr = -1)
            r.speech -> current.copy(format = OutFormat.Mp3, vbr = 7, mono = mono)
            else -> current.copy(format = OutFormat.Mp3, vbr = 2, mono = mono)
        }
    }

    /** One line saying what was heard, for the card. */
    fun describe(r: Result): String = listOfNotNull(
        if (r.speech) "Mostly talking" else "Music or steady sound",
        when { !r.stereo -> "mono"; r.sameChannels -> "the same sound in both channels"; else -> "real stereo" },
        if (r.pauseShare >= 0.02) "about ${Math.round(r.pauseShare * 100)}% long pauses" else null,
    ).joinToString(" · ")
}

/**
 * Shortens long pauses as the sound streams through: a quiet stretch of at least [MIN_RUN_MS] keeps [KEEP_MS] (half from its start,
 * half from its end, so words are never clipped and the rhythm stays natural) and the rest is left out. Shorter pauses are untouched.
 * Memory stays small however long the pause. Interleaved 16-bit PCM in, the same out.
 */
class SilenceShortener(rate: Int, private val channels: Int, private val quietDb: Float, minRunMs: Long = MIN_RUN_MS, keepMs: Long = KEEP_MS) {
    companion object {
        const val MIN_RUN_MS = 1500L
        const val KEEP_MS = 700L
        const val BLOCK_MS = 10
    }

    private val blockFrames = (rate * BLOCK_MS / 1000).coerceAtLeast(1)
    private val blockLen = blockFrames * channels
    private val minRun = (minRunMs / BLOCK_MS).toInt()
    private val head = (keepMs / 2 / BLOCK_MS).toInt()
    private val tail = (keepMs / BLOCK_MS).toInt() - head
    private val carry = ShortArray(blockLen); private var carried = 0
    private val held = ArrayDeque<ShortArray>()
    private var silent = 0
    /** Blocks left out so far, and pauses shortened. */
    var removedBlocks = 0L; private set
    var pauses = 0; private set
    private var counted = false
    val removedMs: Long get() = removedBlocks * BLOCK_MS

    fun process(pcm: ShortArray, count: Int): Pair<ShortArray, Int> {
        val out = ShortArrayBuilder(count + blockLen)
        var i = 0
        while (i < count) {
            val take = minOf(blockLen - carried, count - i)
            System.arraycopy(pcm, i, carry, carried, take); carried += take; i += take
            if (carried == blockLen) { block(carry.copyOf(), out); carried = 0 }
        }
        return out.result()
    }

    /** Whatever is still held: the end of a pause at the very end, and a part block. */
    fun finish(): Pair<ShortArray, Int> {
        val out = ShortArrayBuilder(held.size * blockLen + carried)
        held.forEach { out.add(it, it.size) }; held.clear()
        out.add(carry, carried); carried = 0
        return out.result()
    }

    private fun block(b: ShortArray, out: ShortArrayBuilder) {
        var sq = 0.0
        for (k in b.indices) { val v = b[k].toDouble(); sq += v * v }
        val quiet = SoundCheck.toDb(sq / b.size) < quietDb
        if (!quiet) {
            held.forEach { out.add(it, it.size) }; held.clear()
            silent = 0; counted = false
            out.add(b, b.size)
            return
        }
        silent++
        if (silent <= head) { out.add(b, b.size); return }
        held.addLast(b)
        // Long enough to shorten: from now on keep only the last [tail] blocks of it.
        if (silent >= minRun) {
            if (!counted) { pauses++; counted = true }
            while (held.size > tail) { held.removeFirst(); removedBlocks++ }
        }
    }

    private class ShortArrayBuilder(capacity: Int) {
        private var a = ShortArray(capacity.coerceAtLeast(16)); private var n = 0
        fun add(src: ShortArray, len: Int) {
            if (n + len > a.size) a = a.copyOf(maxOf(a.size * 2, n + len))
            System.arraycopy(src, 0, a, n, len); n += len
        }
        fun result() = a to n
    }
}

/** How loud a level is after a gain: where the quiet threshold sits once normalizing has raised or lowered the sound. */
fun quietAfterGain(quietDb: Float, gain: Float): Float = quietDb + (20 * log10(abs(gain).coerceAtLeast(1e-4f).toDouble())).toFloat()

