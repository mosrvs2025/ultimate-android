package app.ultimate.strings

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

enum class Sound(val label: String) { Harp("Harp"), Guitar("Guitar"), Glass("Glass") }

/**
 * Makes the sound of plucked strings, from nothing: a short burst of noise runs round and round in a loop as long as one swing of the string
 * and loses its edge each time (Karplus and Strong's way). Glass is three pure tones that fade. Drums, keys, bells, wood and the singing line have sums of their own. Stereo, 16 bit. Pure apart from [PluckOut].
 */
class PluckBox(private val rate: Int) {
    private abstract inner class Voice(val id: Int, var want: Float, val power: Float, val pan: Float) { var age = 0; var level = 1f; var fade = 1f; var leaving = false; var hz = want
        abstract fun make(): Float
        fun next(): Float { hz += (want - hz) * 0.002f; age++; if (leaving) fade *= 0.997f; val v = make(); level = maxOf(level * 0.9997f, kotlin.math.abs(v)); return v * fade * (0.25f + 0.75f * power) }
        open val done get() = fade < 0.001f || level < 0.0015f || age > rate * 9 }

    private inner class Stringed(id: Int, hz: Float, power: Float, pan: Float, along: Float, val sound: Sound) : Voice(id, hz, power, pan) {
        val loop = FloatArray(1024); var w = 0; var before = 0f
        val dull = when (sound) { Sound.Guitar -> 0.32f; else -> 0.46f - 0.2f * power }; val rings = when (sound) { Sound.Guitar -> 2.6f; else -> 4.2f }
        init { if (sound != Sound.Glass) { val n = (rate / hz).toInt().coerceIn(8, 1000); var r = id * 7919 + (hz * 13).toInt() or 1; var soft = 0f; val k = 0.25f + 0.6f * power; val x = FloatArray(n)
            for (i in 0 until n) { r = r xor (r shl 13); r = r xor (r ushr 17); r = r xor (r shl 5); soft += ((r and 0xFFFF) / 32768f - 1f - soft) * k; x[i] = soft }
            // Struck in the middle a string sounds round, near its end it sounds thin: the place takes some overtones away.
            val hop = (n * along.coerceIn(0.08f, 0.5f)).toInt().coerceAtLeast(1); var top = 1e-6f; for (i in 0 until n) { loop[i] = x[i] - 0.8f * x[(i - hop + n) % n]; top = maxOf(top, kotlin.math.abs(loop[i])) }; var sum = 0f; for (i in 0 until n) sum += loop[i]; for (i in 0 until n) loop[i] = (loop[i] - sum / n) / top; w = n } }
        override fun make(): Float =
            if (sound == Sound.Glass) { val t = age / rate.toFloat(); val p = 2 * PI * hz * t; val a = (age / 90f).coerceAtMost(1f)
                a * (sin(p).toFloat() * exp(-t * 1.5f) + 0.45f * sin(p * 2.756).toFloat() * exp(-t * 3.4f) + 0.2f * power * sin(p * 5.404).toFloat() * exp(-t * 7f)) * 0.7f
            } else { val back = (rate / hz - dull).coerceIn(4f, 1000f); val i = back.toInt(); val f = back - i; val x = loop[(w - i) and 1023] * (1 - f) + loop[(w - i - 1) and 1023] * f
                val y = ((1 - dull) * x + dull * before) * 10f.pow(-3f / (hz * rings)); before = x; loop[w and 1023] = y; w++; y }
    }

    /** A skin, a key, a bell or a piece of wood. */
    private inner class Struck(id: Int, hz: Float, power: Float, pan: Float, val shape: Shape) : Voice(id, hz, power, pan) { var phase = 0.0; var r = id * 7919 + 17; var dull = 0f
        override fun make(): Float { val t = age / rate.toFloat(); val on = (age / 40f).coerceAtMost(1f); fun s(k: Double) = sin(phase * k).toFloat()
            // A skin is tightest at the moment it's hit, so a drum starts high and drops.
            phase += 2 * PI * hz * (if (shape == Shape.Drum) 1 + 1.5 * exp(-t * 28f) else 1.0) / rate
            return on * when (shape) {
                Shape.Drum -> { r = r xor (r shl 13); r = r xor (r ushr 17); r = r xor (r shl 5); val n = (r and 0xFFFF) / 32768f - 1f; dull += (n - dull) * (if (hz > 150) 0.7f else 0.25f); val small = ((hz - 110f) / 120f).coerceIn(0f, 1f)
                    s(1.0) * exp(-t * (4.5f + hz / 28f)) * 1.15f + (0.3f * s(1.59) + 0.18f * s(2.14)) * exp(-t * (9f + hz / 20f)) + dull * (0.5f * exp(-t * 90f) + 0.55f * small * exp(-t * 17f)) }
                Shape.Keys -> sin(phase + 1.5 * power * exp(-t * 3.5f) * sin(phase)).toFloat() * exp(-t * (0.9f + hz / 700f)) * 0.72f + 0.12f * power * s(7.0) * exp(-t * 14f)
                Shape.Bell -> (0.62f * s(1.0) * exp(-t * 0.9f) + 0.3f * s(2.0) * exp(-t * 1.6f) + 0.26f * s(2.74) * exp(-t * 2.2f) + 0.2f * power * s(4.07) * exp(-t * 4f)) * 0.62f
                else -> s(1.0) * exp(-t * (3.4f + hz / 130f)) * 0.95f + 0.28f * s(3.98) * exp(-t * 17f) + 0.12f * power * s(9.2) * exp(-t * 40f) } } }

    /** A voice that holds its note for as long as a finger is on the line. */
    private inner class Singer(id: Int, hz: Float, pan: Float) : Voice(id, hz, 1f, pan) { var phase = 0.0; var loud = 0f; var want2 = 0f; var told = 0
        override fun make(): Float { if (age - told > rate / 3) want2 = 0f; loud += (want2 - loud) * (if (want2 > loud) 0.0009f else 0.00035f); val t = age / rate.toFloat(); phase += 2 * PI * hz * (1 + 0.0055 * sin(2 * PI * 5.3 * t) * (t * 2).coerceAtMost(1f)) / rate; if (phase > 2 * PI) phase -= 2 * PI
            var v = 0f; for (k in AH.indices) if (hz * (k + 1) < 9_000) v += AH[k] * sin(phase * (k + 1)).toFloat(); return v * loud * 0.42f }
        override val done get() = fade < 0.001f || want2 == 0f && loud < 0.0006f && age > 200 }
    private val voices = ArrayList<Voice>(); private val room = Room()
    /** What was played, going round and round. */ val loop = Looper(rate); private var clock = 0L; private var ease = 1f

    /** Plays [p] and lets the loop remember it. */
    @Synchronized fun play(p: Pluck, pan: Float, sound: Sound) { start(p, pan, sound); if (!p.soft) loop.hear(Looper.Hit(p, pan, sound), clock) }
    private fun start(p: Pluck, pan: Float, sound: Sound) { if (p.shape == Shape.Line) pluck(p.id, p.hz, p.power, p.along, pan, sound) else begin(Struck(p.id * 32 + p.part, p.hz, p.power, pan.coerceIn(0f, 1f), p.shape)) }
    private fun begin(v: Voice) { voices.filter { it.id == v.id && it !is Singer }.forEach { it.leaving = true }; while (voices.size >= 18) voices.removeAt(0); ease = minOf(ease, kotlin.math.sqrt(8f / maxOf(8, voices.size))); voices += v }
    /** A finger is on singing line [id]: call it again and again while it is, with a [level] of 0 when it leaves. */
    @Synchronized fun sing(id: Int, hz: Float, level: Float, pan: Float) { hold(id * 32, hz, level, pan); loop.hear(Looper.Hit(Pluck(id, hz, level, 0f, 0f, 0f, shape = Shape.Song), pan, Sound.Harp), clock) }
    private fun hold(key: Int, hz: Float, level: Float, pan: Float) { val v = voices.firstOrNull { it.id == key && it is Singer && !it.leaving } as? Singer ?: (if (level <= 0f) return else Singer(key, hz, pan.coerceIn(0f, 1f)).also { voices += it }); v.want = hz; v.want2 = level; v.told = v.age }
    /** The loop's button: play something, close it, stop it. */
    @Synchronized fun press() { loop.press(clock); if (loop.state == Looper.State.Off) voices.forEach { if (it is Singer) it.want2 = 0f } }

    @Synchronized fun pluck(id: Int, hz: Float, power: Float, along: Float, pan: Float, sound: Sound) { begin(Stringed(id * 32, hz, power, pan.coerceIn(0f, 1f), minOf(along, 1 - along), sound)) }
    /** The string got longer or shorter while it rings. */
    @Synchronized fun bend(id: Int, hz: Float) { voices.forEach { if (it.id == id * 32 && !it.leaving && it is Stringed) it.want = hz } }
    @Synchronized fun hush() { loop.stop(); voices.forEach { it.leaving = true } }
    val silent @Synchronized get() = voices.isEmpty() && room.still && loop.state != Looper.State.Round

    /** Fills [b] with left and right in turn. */
    @Synchronized fun fill(b: ShortArray) { for (h in loop.due(clock, clock + b.size / 2)) if (h.p.shape == Shape.Song) hold(h.p.id * 32 + 31, h.p.hz, h.p.power * 0.8f, h.pan) else start(h.p, h.pan, h.sound); clock += b.size / 2
        for (i in 0 until b.size / 2) { var l = 0f; var r = 0f; ease += (kotlin.math.sqrt(5f / maxOf(5, voices.size)) - ease) * 0.004f; for (v in voices) { val s = v.next(); l += s * (1 - 0.7f * v.pan); r += s * (0.3f + 0.7f * v.pan) }
            l *= ease; r *= ease; room.put((l + r) * 0.5f); b[i * 2] = (tanh((l * 0.5f + room.l * 0.3f)) * 32_000).toInt().toShort(); b[i * 2 + 1] = (tanh((r * 0.5f + room.r * 0.3f)) * 32_000).toInt().toShort() }
        voices.removeAll { it.done } }
    private companion object { val AH = floatArrayOf(1f, 0.62f, 0.5f, 0.24f, 0.1f, 0.06f, 0.05f) }

    /** A little room around the strings: echoes of different lengths, each fed back into the next. */
    private inner class Room { private val len = intArrayOf(1_423, 1_777, 2_137, 2_521).map { it * rate / 48_000 }; private val lines = len.map { FloatArray(it) }; private val at = IntArray(4); private val low = FloatArray(4); var l = 0f; var r = 0f; private var loud = 0f
        val still get() = loud < 0.0006f
        fun put(x: Float) { val v = FloatArray(4) { lines[it][at[it]] }; val half = (v[0] + v[1] + v[2] + v[3]) * 0.5f
            for (i in 0..3) { low[i] += (v[i] - half - low[i]) * 0.55f; lines[i][at[i]] = x * 0.5f + low[i] * 0.82f; at[i] = (at[i] + 1) % len[i] }; l = v[0] + v[2]; r = v[1] + v[3]; loud = maxOf(loud * 0.9998f, kotlin.math.abs(l) + kotlin.math.abs(r)) } }
}

/** Plays a [PluckBox] while something rings and lets the sound chip rest when nothing does. */
class PluckOut { val box = PluckBox(RATE); private val gate = Object(); @Volatile private var open = false; @Volatile private var alive: Thread? = null
    @Synchronized fun start() { if (open) return; open = true; alive = thread(name = "strings") { runCatching { run() } } }
    private fun run() { val format = AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(format).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), 3_840)).setTransferMode(AudioTrack.MODE_STREAM).build()
        try { val b = ShortArray(480); var rest = 0; t.play()
            while (open) { box.fill(b); if (t.write(b, 0, b.size) < 0) break; rest = if (box.silent) rest + 1 else 0
                if (rest > 400) { t.pause(); t.flush(); synchronized(gate) { while (open && box.silent) gate.wait() }; rest = 0; if (open) t.play() } }
        } finally { runCatching { t.stop() }; t.release() } }
    fun pluck(p: Pluck, wide: Float, sound: Sound) { box.play(p, p.x / wide, sound); wake() }
    fun sing(id: Int, hz: Float, level: Float, pan: Float) { box.sing(id, hz, level, pan); wake() }
    /** The loop may have something to play now. */ fun wakeUp() = wake()
    private fun wake() = synchronized(gate) { gate.notifyAll() }
    @Synchronized fun stop() { open = false; synchronized(gate) { gate.notifyAll() }; alive = null }
    companion object { const val RATE = 48_000 } }
