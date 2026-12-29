package app.ultimate.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import app.ultimate.alfie.ModelFile
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Spleeter by Deezer (MIT, code and models as its paper in JOSS says), packed for ONNX by the sherpa-onnx project. */
internal object VoiceFile : ModelFile("https://huggingface.co/csukuangfj/sherpa-onnx-spleeter-2stems-fp16/resolve/93ba771920ade509f8cbd6825b1a90856c797e08/vocals.fp16.onnx",
    "vocals.fp16.onnx", 19_681_017L, "24cef84aedcd1fe87c0b743ef3370ad34dc1fabf6c9014d6128a75a538c7b668", "karaoke-voice", 2_700_000_000L) { override val title get() = "Karaoke"; override val why = "So your phone can take a voice out of a song" }
internal object MusicFile : ModelFile("https://huggingface.co/csukuangfj/sherpa-onnx-spleeter-2stems-fp16/resolve/93ba771920ade509f8cbd6825b1a90856c797e08/accompaniment.fp16.onnx",
    "accompaniment.fp16.onnx", 19_681_024L, "d14cea55793cc531a5875f5f4da08207d1c5ab9292e8e0099a104eecb014fcc0", "karaoke-music", 2_700_000_000L) { override val title get() = "Karaoke"; override val why = "So your phone can take a voice out of a song" }

/** How loud the voice and the music are guessed to be, for 512 moments of 1024 pitches on two channels: `[channel][moment][pitch]`, flat. */
internal interface Parts : AutoCloseable { fun of(loud: FloatArray): Pair<FloatArray, FloatArray>; override fun close() = Unit }

internal class SpleeterParts(voice: File, music: File) : Parts { private val env = OrtEnvironment.getEnvironment()
    private val s = listOf(voice, music).map { f -> OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().div(2).coerceIn(1, 4)); env.createSession(f.absolutePath, o) } }
    override fun of(loud: FloatArray): Pair<FloatArray, FloatArray> = OnnxTensor.createTensor(env, FloatBuffer.wrap(loud), longArrayOf(2, 1, Splitter.T.toLong(), Splitter.B.toLong())).use { x -> s.map { m -> m.run(mapOf(m.inputNames.first() to x)).use { r -> FloatArray(loud.size).also { (r[0] as OnnxTensor).floatBuffer.get(it) } } }.let { it[0] to it[1] } }
    override fun close() = s.forEach { runCatching { it.close() } } }

/**
 * Takes the voice out of a song at 44.1 kHz in two channels. The music is never touched by the model: it is the song minus the voice,
 * so with both turned up you hear exactly the original.
 */
internal object Splitter { const val RATE = 44_100; const val N = 4096; const val H = 1024; const val B = 1024; const val T = 512
    private val win = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }

    /** [read] gives frames from a place (silence outside the song); [put] gets the voice in order, two channels woven together. False from [on] stops it. */
    fun voice(frames: Long, parts: Parts, read: (from: Long, n: Int, into: ShortArray) -> Unit, put: (ShortArray, Int) -> Unit, on: (Float) -> Boolean): Boolean {
        val all = ((frames + N) / H + 1).toInt(); val fft = Fft(N); val spec = Array(2) { FloatArray(T * (N + 2)) }; val loud = FloatArray(2 * T * B); val span = (T - 1) * H + N
        // What comes out, starting at song frame [at] - it still grows on the right while pieces are added.
        val sum = Array(2) { FloatArray(span + N) }; val raw = ShortArray(span * 2); val out = ShortArray(T * H * 2); val re = FloatArray(N); val im = FloatArray(N); var done = 0L
        var m0 = 0; while (m0 < all) { val at = m0.toLong() * H - N; load(read, at, span, raw, frames); loud.fill(0f)
            for (c in 0..1) for (m in 0 until min(T, all - m0)) { for (i in 0 until N) { re[i] = raw[(m * H + i) * 2 + c] / 32768f * win[i]; im[i] = 0f }; fft.turn(re, im, false); val o = m * (N + 2)
                for (k in 0..N / 2) { spec[c][o + 2 * k] = re[k]; spec[c][o + 2 * k + 1] = im[k]; if (k < B) loud[(c * T + m) * B + k] = sqrt(re[k] * re[k] + im[k] * im[k]) } }
            val (v, a) = parts.of(loud); if (!on(min(1f, (m0 + T).toFloat() / all))) return false
            for (c in 0..1) for (m in 0 until min(T, all - m0)) { val o = m * (N + 2); val q = (c * T + m) * B; var high = 0f; fun share(k: Int): Float { val x = v[q + k] * v[q + k]; val y = a[q + k] * a[q + k]; return (x + 5e-11f) / (x + y + 1e-10f) }
                // The model hears up to 11 kHz. Above that a voice goes on as much as it did just below.
                for (k in B - 64 until B) high += share(k) / 64
                for (k in 0..N / 2) { val g = if (k < B) share(k) else high; re[k] = spec[c][o + 2 * k] * g; im[k] = if (k == 0 || k == N / 2) 0f else spec[c][o + 2 * k + 1] * g; if (k in 1 until N / 2) { re[N - k] = re[k]; im[N - k] = -im[k] } }
                fft.turn(re, im, true); for (i in 0 until N) sum[c][m * H + i] += re[i] * win[i] / 1.5f }
            // Everything before the next piece's first moment is finished.
            val last = m0 + T >= all; val ready = if (last) span else T * H; var n = 0
            for (i in 0 until ready) { val f = at + i; if (f < 0 || f >= frames || f != done) continue; for (c in 0..1) out[n++] = (sum[c][i] * 32768f).toInt().coerceIn(-32768, 32767).toShort(); done++; if (n == out.size) { put(out, n); n = 0 } }
            if (n > 0) put(out, n)
            for (c in 0..1) { System.arraycopy(sum[c], T * H, sum[c], 0, span + N - T * H); sum[c].fill(0f, span + N - T * H, span + N) }
            m0 += T }
        return done == frames }

    private fun load(read: (Long, Int, ShortArray) -> Unit, at: Long, n: Int, into: ShortArray, frames: Long) { if (at >= 0) read(at, n, into) else { val skip = (-at).toInt().coerceAtMost(n); into.fill(0, 0, skip * 2); if (n > skip) { val t = ShortArray((n - skip) * 2); read(0, n - skip, t); System.arraycopy(t, 0, into, skip * 2, t.size) } }; for (i in max(0L, frames - at).coerceAtMost(n.toLong()).toInt() until n) { into[2 * i] = 0; into[2 * i + 1] = 0 } }
}

/** In place, any power of two; the way back is divided by the length. */
internal class Fft(private val n: Int) { private val c = FloatArray(n / 2) { cos(2 * PI * it / n).toFloat() }; private val s = FloatArray(n / 2) { sin(2 * PI * it / n).toFloat() }
    fun turn(re: FloatArray, im: FloatArray, back: Boolean) { val way = if (back) 1f else -1f; var j = 0
        for (i in 1 until n) { var b = n shr 1; while (j and b != 0) { j = j xor b; b = b shr 1 }; j = j xor b; if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r; val q = im[i]; im[i] = im[j]; im[j] = q } }
        var len = 2; while (len <= n) { val h = len / 2; val d = n / len; var i = 0; while (i < n) { for (k in 0 until h) { val wr = c[k * d]; val wi = way * s[k * d]; val a = i + k; val b = a + h; val r = re[b] * wr - im[b] * wi; val q = re[b] * wi + im[b] * wr; re[b] = re[a] - r; im[b] = im[a] - q; re[a] += r; im[a] += q }; i += len }; len *= 2 }
        if (back) for (i in 0 until n) { re[i] /= n; im[i] /= n } } }

/** Where the slider is: 0 is only the music, a half the song as it was, 1 only the voice. */
internal object Fader { fun voice(x: Float) = (2 * x).coerceIn(0f, 1f); fun music(x: Float) = (2 - 2 * x).coerceIn(0f, 1f)
    fun mix(song: ShortArray, voice: ShortArray, n: Int, x: Float, out: ShortArray) { val v = voice(x); val m = music(x); for (i in 0 until n) out[i] = (m * song[i] + (v - m) * voice[i]).let { Math.round(it) }.coerceIn(-32768, 32767).toShort() }
    fun word(x: Float) = when { x < 0.02f -> "Only the music"; x < 0.48f -> "The voice in the back"; x <= 0.52f -> "The song as it was"; x < 0.98f -> "The music in the back"; else -> "Only the voice" } }
