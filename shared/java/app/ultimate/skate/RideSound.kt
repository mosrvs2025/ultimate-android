package app.ultimate.skate

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/** Wheels on concrete, steel on steel, and what goes with it. Made up as it goes; nothing is recorded. Pure but for its caller. */
class RideMix(private val rate: Int = 48_000) {
    @Volatile var speed = 0f; @Volatile var rolling = false; @Volatile var grinding = false
    private class Hit(val hz: Float, val slide: Float, val noise: Float, val fade: Float, val loud: Float, val wait: Int) { var t = 0; var a = 0f }
    private val new = java.util.concurrent.ConcurrentLinkedQueue<Hit>(); private val hits = ArrayList<Hit>(); private var seed = 22_222; private var low = 0f; private var mid = 0f; private var roll = 0f; private var steel = 0f; private var ring = 0f; private var bump = 0f; private var gap = 0f
    fun beat(b: Beat) { fun add(hz: Float, slide: Float, noise: Float, fade: Float, loud: Float, wait: Float = 0f) { new += Hit(hz, slide, noise, fade, loud, (wait * rate).toInt()) }
        when (b) {
            Beat.Pop -> { add(210f, -0.5f, 0.7f, 26f, 0.5f) }; Beat.Land -> { add(120f, -0.3f, 0.8f, 22f, 0.6f); add(170f, -0.3f, 0.6f, 30f, 0.35f, 0.035f) }
            Beat.Push -> add(90f, 0f, 1f, 14f, 0.22f); Beat.Grind -> add(1_450f, 0f, 0.35f, 16f, 0.25f)
            Beat.Star -> { add(1_318f, 0f, 0f, 14f, 0.16f); add(1_976f, 0f, 0f, 11f, 0.16f, 0.05f) }
            Beat.Bail -> { add(95f, -0.5f, 0.9f, 9f, 0.7f); add(140f, -0.4f, 0.8f, 14f, 0.4f, 0.16f); add(110f, -0.4f, 0.8f, 16f, 0.3f, 0.34f) }
            Beat.Bank -> { add(659f, 0f, 0f, 9f, 0.16f); add(880f, 0f, 0f, 8f, 0.16f, 0.07f); add(1_319f, 0f, 0f, 6f, 0.18f, 0.14f) }
            Beat.Over -> { add(880f, 0f, 0f, 5f, 0.18f); add(659f, 0f, 0f, 5f, 0.18f, 0.16f); add(523f, 0f, 0f, 3f, 0.2f, 0.32f) } } }
    /** One channel, [out] filled. */
    fun fill(out: ShortArray) { while (true) hits += new.poll() ?: break
        val v = if (rolling && !grinding) (speed / 12f).coerceIn(0f, 1f) else 0f; val s = if (grinding) 1f else 0f
        for (i in out.indices) { seed = seed * 1_103_515_245 + 12_345; val n = (seed shr 16) / 32_768f
            roll += (v - roll) * 0.0006f; steel += (s - steel) * 0.0012f; low += (n - low) * (0.02f + 0.05f * roll); mid += (n - mid) * 0.35f
            // The gaps between the slabs, faster as he is.
            gap += (0.6f + 4.2f * roll) / rate; if (gap > 1f) { gap -= 1f; bump = roll }; bump *= 0.9985f
            ring += 2 * PI.toFloat() * 1_730f / rate; if (ring > 6.2832f) ring -= 6.2832f
            var o = low * roll * 1.5f + low * bump * 1.6f + (n - mid) * steel * 0.11f + sin(ring + mid * 2) * mid * steel * 0.13f
            for (h in hits) { val t = h.t++ - h.wait; if (t < 0) continue; val e = exp(-h.fade * t / rate); h.a += 2 * PI.toFloat() * h.hz * (1 + h.slide * (1 - e)) / rate; o += (sin(h.a) * (1 - h.noise * 0.6f) + low * h.noise * 3f) * e * h.loud * (t / 60f).coerceAtMost(1f) }
            out[i] = (tanh(o * 0.9f) * 30_000).toInt().toShort() }
        hits.removeAll { (it.t - it.wait) * it.fade > rate * 7 } }
    val silent get() = hits.isEmpty() && new.isEmpty() && !rolling && !grinding && roll < 0.01f && steel < 0.01f
}

class RideOut { val mix = RideMix(); @Volatile private var alive: Thread? = null
    @Synchronized fun start() { if (alive != null) return; alive = thread(name = "skate") { runCatching { run() } } }
    private fun run() { val me = Thread.currentThread(); val format = AudioFormat.Builder().setSampleRate(48_000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).setAudioFormat(format).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(48_000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 1_920)).setTransferMode(AudioTrack.MODE_STREAM).build()
        try { val b = ShortArray(240); t.play(); while (alive === me) { mix.fill(b); if (t.write(b, 0, b.size) < 0) break } } finally { runCatching { t.stop() }; t.release() } }
    @Synchronized fun stop() { alive = null }
}
