package app.ultimate.capture

import java.util.ArrayDeque
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Mode { Screen, Camera }

/** What a screen recording hears. */
enum class Hear(val label: String) {
    Nothing("No sound"), Me("My voice"), Phone("The phone"), Both("Both");
    val mic get() = this == Me || this == Both
    val phone get() = this == Phone || this == Both
}

enum class Sharp(val label: String, val short: Int) { Full("Sharpest", 1440), Normal("Normal", 1080), Small("Small file", 720) }

/** How it records; the same choices are used from the page, the tiles and your voice. */
data class CaptureLook(
    val hear: Hear = Hear.Both, val sharp: Sharp = Sharp.Normal, val smooth: Boolean = false, val face: Boolean = false, val tidy: Boolean = true,
    val front: Boolean = false, val cameraSound: Boolean = true, val cameraSharp: Sharp = Sharp.Normal, val taps: Boolean = true, val pen: Boolean = true,
    /** How many seconds Rewind keeps. */ val back: Int = 30,
)

object CaptureMath {
    /** The video's size for a [w] x [h] screen: its short side at most [short], both sides even, which encoders need. */
    fun size(w: Int, h: Int, short: Int): Pair<Int, Int> {
        val k = min(1f, short.toFloat() / min(w, h))
        fun even(v: Float) = (v / 2f).roundToInt().coerceAtLeast(1) * 2
        return even(w * k) to even(h * k)
    }

    /**
     * Bits a second to aim for. A screen mostly stands still, so it needs far less than a camera: about what a recording is after it has been
     * made smaller. The newer format ([small]) needs around half of what the old one does, and twice the pictures don't need twice the bits.
     */
    fun bitrate(w: Int, h: Int, fps: Int, small: Boolean = true) = (w.toLong() * h * 30 * (if (fps > 30) 1.5 else 1.0) * (if (small) 0.024 else 0.042)).toLong().coerceIn(700_000L, 14_000_000L).toInt()
    /** The sound: a voice needs less than music. */
    fun soundRate(hear: Hear) = if (hear.phone) 96_000 else 64_000
    /** What a minute comes to, in bytes. */
    fun minute(w: Int, h: Int, fps: Int, hear: Hear) = (bitrate(w, h, fps).toLong() + if (hear == Hear.Nothing) 0 else soundRate(hear)) * 60 / 8

    fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
    fun size(bytes: Long) = when { bytes >= 1_000_000_000 -> "%.1f GB".format(java.util.Locale.ROOT, bytes / 1e9); bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"; else -> "${(bytes / 1000).coerceAtLeast(1)} KB" }

    /** How loud a chunk is, 0 to 1, stretched so normal speech is well visible. */
    fun loud(pcm: ShortArray, n: Int = pcm.size): Float {
        if (n <= 0) return 0f
        var sum = 0.0; for (i in 0 until n) { val v = pcm[i] / 32768.0; sum += v * v }
        return (sqrt(sum / n) * 5).toFloat().coerceIn(0f, 1f)
    }
}

/** Takes the pauses out of the times of a recording. Times in microseconds. */
class PauseClock {
    private val cuts = ArrayList<LongArray>()
    private var open = -1L
    val paused @Synchronized get() = open >= 0
    @Synchronized fun pause(at: Long) { if (open < 0) open = at }
    @Synchronized fun resume(at: Long) { if (open >= 0) { cuts += longArrayOf(open, maxOf(open, at)); open = -1 } }
    /** Where [t] lands in the recording, or null when it was paused then. */
    @Synchronized fun map(t: Long): Long? {
        if (open in 0..t) return null
        var gone = 0L
        for ((a, b) in cuts.map { it[0] to it[1] }) { if (t in a until b) return null; if (t >= b) gone += b - a }
        return t - gone
    }
}

/**
 * Keeps the newest [hold] microseconds back, so the end of a recording can still be cut: pulling down the shade to press Stop
 * is not what anyone wanted to film.
 */
class HoldBack<T>(private val hold: Long, private val at: (T) -> Long) {
    private val held = ArrayDeque<T>()
    private var newest = 0L
    fun add(x: T) { held.addLast(x); newest = maxOf(newest, at(x)) }
    /** Everything old enough to be written, in order. */
    fun ready(): List<T> { val out = ArrayList<T>(); while (held.isNotEmpty() && at(held.first()) < newest - hold) out += held.removeFirst(); return out }
    /** The rest. With [cut] the end is dropped, unless hardly anything would be left. */
    fun rest(cut: Boolean): List<T> { val out = if (cut && newest > hold * 2) emptyList() else held.toList(); held.clear(); return out }
}

/** A short queue of sound from one source. Sources run on their own clocks, so too much is dropped and too little is silence. */
class SoundQueue(private val most: Int) {
    private val buf = ShortArray(most); private var head = 0
    var size = 0; private set
    fun put(src: ShortArray, n: Int) { for (i in 0 until n) { if (size == most) { head = (head + 1) % most; size-- }; buf[(head + size) % most] = src[i]; size++ } }
    fun next(): Short { if (size == 0) return 0; val v = buf[head]; head = (head + 1) % most; size--; return v }
}

object Mixer {
    /** One stereo chunk of [frames] from a one-channel [mic] and a two-channel [phone]; loud together is clamped, never wrapped. */
    fun mix(mic: SoundQueue?, phone: SoundQueue?, frames: Int, out: ShortArray) {
        for (i in 0 until frames) {
            val m = mic?.next()?.toInt() ?: 0
            for (ch in 0..1) out[i * 2 + ch] = (m + (phone?.next()?.toInt() ?: 0)).coerceIn(-32768, 32767).toShort()
        }
    }
}
