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
 * and loses its edge each time (Karplus and Strong's way). Glass is three pure tones that fade. Stereo, 16 bit. Pure apart from [PluckOut].
 */
class PluckBox(private val rate: Int) {
    private inner class Voice(val id: Int, var want: Float, val power: Float, val pan: Float, along: Float, val sound: Sound) {
        val loop = FloatArray(1024); var w = 0; var before = 0f; var age = 0; var level = 1f; var fade = 1f; var leaving = false; var hz = want
        val dull = when (sound) { Sound.Guitar -> 0.32f; else -> 0.46f - 0.2f * power }; val rings = when (sound) { Sound.Guitar -> 2.6f; else -> 4.2f }
        init { if (sound != Sound.Glass) { val n = (rate / hz).toInt().coerceIn(8, 1000); var r = id * 7919 + (hz * 13).toInt() or 1; var soft = 0f; val k = 0.25f + 0.6f * power; val x = FloatArray(n)
            for (i in 0 until n) { r = r xor (r shl 13); r = r xor (r ushr 17); r = r xor (r shl 5); soft += ((r and 0xFFFF) / 32768f - 1f - soft) * k; x[i] = soft }
            // Struck in the middle a string sounds round, near its end it sounds thin: the place takes some overtones away.
            val hop = (n * along.coerceIn(0.08f, 0.5f)).toInt().coerceAtLeast(1); var top = 1e-6f; for (i in 0 until n) { loop[i] = x[i] - 0.8f * x[(i - hop + n) % n]; top = maxOf(top, kotlin.math.abs(loop[i])) }; var sum = 0f; for (i in 0 until n) sum += loop[i]; for (i in 0 until n) loop[i] = (loop[i] - sum / n) / top; w = n } }
        fun next(): Float { hz += (want - hz) * 0.002f; age++; if (leaving) fade *= 0.997f
            val v = if (sound == Sound.Glass) { val t = age / rate.toFloat(); val p = 2 * PI * hz * t; val a = (age / 90f).coerceAtMost(1f)
                a * (sin(p).toFloat() * exp(-t * 1.5f) + 0.45f * sin(p * 2.756).toFloat() * exp(-t * 3.4f) + 0.2f * power * sin(p * 5.404).toFloat() * exp(-t * 7f)) * 0.7f
            } else { val back = (rate / hz - dull).coerceIn(4f, 1000f); val i = back.toInt(); val f = back - i; val x = loop[(w - i) and 1023] * (1 - f) + loop[(w - i - 1) and 1023] * f
                val y = ((1 - dull) * x + dull * before) * 10f.pow(-3f / (hz * rings)); before = x; loop[w and 1023] = y; w++; y }
            level = maxOf(level * 0.9997f, kotlin.math.abs(v)); return v * fade * (0.25f + 0.75f * power) }
        val done get() = fade < 0.001f || level < 0.0015f || age > rate * 9
    }
    private val voices = ArrayList<Voice>(); private val room = Room()

    @Synchronized fun pluck(id: Int, hz: Float, power: Float, along: Float, pan: Float, sound: Sound) { voices.filter { it.id == id }.forEach { it.leaving = true }; while (voices.size >= 12) voices.removeAt(0); voices += Voice(id, hz, power, pan.coerceIn(0f, 1f), minOf(along, 1 - along), sound) }
    /** The string got longer or shorter while it rings. */
    @Synchronized fun bend(id: Int, hz: Float) { voices.forEach { if (it.id == id && !it.leaving) it.want = hz } }
    @Synchronized fun hush() { voices.forEach { it.leaving = true } }
    val silent @Synchronized get() = voices.isEmpty() && room.still

    /** Fills [b] with left and right in turn. */
    @Synchronized fun fill(b: ShortArray) { for (i in 0 until b.size / 2) { var l = 0f; var r = 0f; for (v in voices) { val s = v.next(); l += s * (1 - 0.7f * v.pan); r += s * (0.3f + 0.7f * v.pan) }
            room.put((l + r) * 0.5f); b[i * 2] = (tanh((l * 0.5f + room.l * 0.3f)) * 32_000).toInt().toShort(); b[i * 2 + 1] = (tanh((r * 0.5f + room.r * 0.3f)) * 32_000).toInt().toShort() }
        voices.removeAll { it.done } }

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
    fun pluck(p: Pluck, wide: Float, sound: Sound) { box.pluck(p.id, p.hz, p.power, p.along, p.x / wide, sound); synchronized(gate) { gate.notifyAll() } }
    @Synchronized fun stop() { open = false; synchronized(gate) { gate.notifyAll() }; alive = null }
    companion object { const val RATE = 48_000 } }
