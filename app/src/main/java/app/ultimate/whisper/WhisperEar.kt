package app.ultimate.whisper

import app.ultimate.echo.Fft
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

/** Listens on and on: takes sound as it comes and gives back each message once. It looks for a beginning in short stretches, so it costs little. Pure. */
class WhisperEar {
    private var buf = FloatArray(0); private var looked = 0; private var from = -1
    /** What was heard but couldn't be read, since the start. */ var lost = 0; private set
    val hearing get() = from >= 0
    fun feed(x: FloatArray): List<WhisperCode.Heard> { buf += x; val out = ArrayList<WhisperCode.Heard>()
        while (true) {
            if (from < 0) { if (buf.size - looked < LOOK) break; val at = WhisperCode.find(buf.copyOfRange(looked, looked + LOOK))
                if (at == null) { drop(looked + LOOK - OVER); continue }
                // Near the end it may be cut off, and then its place is wrong: look again with all of it there.
                if (at > LOOK - 3 * OVER) { drop(looked + at - OVER); continue }; from = looked + at }
            when (val l = WhisperCode.readAt(buf, from)) { is WhisperCode.Look.Got -> { out += l.heard; val end = l.heard.to; from = -1; drop(end) }; is WhisperCode.Look.Lost -> { lost++; val on = from + OVER; from = -1; drop(on) }
                else -> { if (buf.size - from > LONGEST) { val on = from + OVER; from = -1; drop(on); continue }; if (from > 0) { val f = from; from = 0; buf = buf.copyOfRange(f, buf.size); looked = 0 }; break } } }
        return out }
    private fun drop(n: Int) { buf = buf.copyOfRange(n.coerceAtMost(buf.size), buf.size); looked = 0 }
    /** Forget what is half heard: used after it spoke itself. */
    fun clear() { buf = FloatArray(0); looked = 0; from = -1 }
    private companion object { const val LOOK = 16_384; const val OVER = 2_400; val LONGEST = ((WhisperCode.seconds(WhisperCode.MOST) + 0.3) * WhisperCode.RATE).toInt() }
}

/** How loud each pitch is, in decibels, [bins] of them up to 24 kHz. */
object Spectrum { const val SIZE = 8_192; val HZ = WhisperCode.RATE / SIZE.toDouble(); private val WIN = DoubleArray(SIZE) { 0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1)) }
    fun of(x: FloatArray, at: Int = 0): FloatArray { val a = DoubleArray(SIZE) { x.getOrElse(at + it) { 0f } * WIN[it] }; val b = DoubleArray(SIZE); Fft.transform(a, b, false); return FloatArray(SIZE / 2) { (20 * log10(sqrt(a[it] * a[it] + b[it] * b[it]) / (SIZE / 4) + 1e-7)).toFloat() } } }

/** A steady sound by its pitches: the whine of a charger, a screen or a fan. [hz] and how far each stands out, strongest first. */
data class Hum(val hz: List<Double>, val out: List<Double>)

/**
 * Tells steady high sounds apart, and says which of the ones you named it is. It only knows what you taught it: anything else is unknown, and two
 * that are too much alike are unknown as well. Pure.
 */
object Hums {
    const val LOW = 2_000.0; const val HIGH = 22_500.0
    /** The steady pitches in about [frames] looks, or null when nothing stands out. What comes and goes is a voice or a bird, and is left out. */
    fun of(frames: List<FloatArray>): Hum? { if (frames.size < 6) return null; val n = frames[0].size; val mid = FloatArray(n) { i -> val v = FloatArray(frames.size) { frames[it][i] }; v.sort(); v[v.size / 4] }
        val found = ArrayList<Pair<Double, Double>>(); var i = (LOW / Spectrum.HZ).toInt(); val end = (HIGH / Spectrum.HZ).toInt().coerceAtMost(n - 45)
        while (i < end) { if (mid[i] > mid[i - 1] && mid[i] >= mid[i + 1]) { val near = FloatArray(80) { mid[i - 40 + it] }.also { it.sort() }[40]; val up = mid[i] - near; if (up > 11 && mid[i] > -88) { val d = mid[i - 1] - 2 * mid[i] + mid[i + 1]; val f = if (d == 0f) 0f else 0.5f * (mid[i - 1] - mid[i + 1]) / d; found += (i + f) * Spectrum.HZ to up.toDouble(); i += 4 } }; i++ }
        val top = found.sortedByDescending { it.second }.take(8); return if (top.isEmpty()) null else Hum(top.map { it.first }, top.map { it.second }) }
    /** 0 to 1: how much of the two is the same pitches. Loudness counts little, since that changes with where you stand. */
    fun alike(a: Hum, b: Hum): Double { fun w(h: Hum): List<Double> { return h.out.map { sqrt(it) } }
        val wa = w(a); val wb = w(b); var both = 0.0; for (i in a.hz.indices) { val j = b.hz.indices.minByOrNull { abs(b.hz[it] - a.hz[i]) } ?: continue; val off = abs(b.hz[j] - a.hz[i]) / (12 + a.hz[i] * 0.002); if (off < 1) both += minOf(wa[i], wb[j]) * (1 - off * off) }; return 2 * both / (wa.sum() + wb.sum()) }
    fun which(h: Hum, known: Map<String, List<Hum>>): Pair<String, Double>? { val s = known.map { (n, l) -> n to (l.maxOfOrNull { alike(h, it) } ?: 0.0) }.sortedByDescending { it.second }; val best = s.firstOrNull() ?: return null; return best.takeIf { it.second > 0.62 && it.second - (s.getOrNull(1)?.second ?: 0.0) > 0.12 } }
    fun write(m: Map<String, List<Hum>>) = m.entries.joinToString("\n") { (n, l) -> n.replace('\t', ' ').replace('\n', ' ') + "\t" + l.joinToString("|") { h -> h.hz.indices.joinToString(",") { "%.1f:%.1f".format(java.util.Locale.ROOT, h.hz[it], h.out[it]) } } }
    fun read(t: String): Map<String, List<Hum>> = t.lines().mapNotNull { l -> val p = l.split('\t'); if (p.size != 2) null else runCatching { p[0] to p[1].split('|').map { h -> h.split(',').map { it.split(':') }.let { v -> Hum(v.map { it[0].toDouble() }, v.map { it[1].toDouble() }) } } }.getOrNull() }.toMap()
}
