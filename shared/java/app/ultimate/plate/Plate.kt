package app.ultimate.plate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One tone in a sound: how high, and how strong next to the strongest (0..1). */
data class Tone(val hz: Float, val level: Float)
/** What is heard at one moment. [loud] is 0 in a quiet room and 1 for a loud sound; with 0 nothing moves. */
data class Heard(val tones: List<Tone>, val loud: Float) { companion object { val Quiet = Heard(emptyList(), 0f) } }

/** Finds the strongest tones in what the microphone hears. Keeps nothing but the last [SIZE] samples. Pure, on the phone and the watch. */
class ToneEar(private val rate: Int) {
    private val ring = FloatArray(SIZE); private val re = FloatArray(SIZE); private val im = FloatArray(SIZE)
    private val window = FloatArray(SIZE) { 0.5f - 0.5f * cos(2 * PI * it / SIZE).toFloat() }; private val mag = FloatArray(SIZE / 2)
    /** The room's own hiss, learned while it is quiet: falls at once, rises slowly. */ private var floor = 0.002f
    private var smooth = 0f

    fun hear(x: FloatArray, n: Int = x.size): Heard {
        if (n >= SIZE) System.arraycopy(x, n - SIZE, ring, 0, SIZE) else { System.arraycopy(ring, n, ring, 0, SIZE - n); System.arraycopy(x, 0, ring, SIZE - n, n) }
        var e = 0f; for (i in SIZE - minOf(n, SIZE) until SIZE) e += ring[i] * ring[i]; val rms = sqrt(e / minOf(n, SIZE).coerceAtLeast(1))
        floor = if (rms < floor) floor + (rms - floor) * 0.3f else floor * 1.002f; floor = floor.coerceIn(0.0002f, 0.02f)
        val db = 20 * ln((rms + 1e-7f) / (floor * 2.5f)) / ln(10f); val want = (db / 34f).coerceIn(0f, 1f); smooth += (want - smooth) * if (want > smooth) 0.6f else 0.25f
        if (smooth < 0.02f) return Heard.Quiet
        for (i in 0 until SIZE) { re[i] = ring[i] * window[i]; im[i] = 0f }; Fourier.run(re, im)
        val lo = (LOW * SIZE / rate).toInt().coerceAtLeast(2); val hi = (HIGH * SIZE / rate).toInt().coerceAtMost(SIZE / 2 - 2)
        for (i in lo - 1..hi + 1) mag[i] = hypot(re[i], im[i])
        val tops = ArrayList<Tone>(); var best = 0f
        for (i in lo..hi) if (mag[i] > mag[i - 1] && mag[i] >= mag[i + 1]) { best = maxOf(best, mag[i]); val a = ln(mag[i - 1] + 1e-9f); val b = ln(mag[i] + 1e-9f); val c = ln(mag[i + 1] + 1e-9f)
            val d = a - 2 * b + c; val off = if (abs(d) < 1e-9f) 0f else (0.5f * (a - c) / d).coerceIn(-0.5f, 0.5f); tops += Tone((i + off) * rate / SIZE, mag[i]) }
        if (best <= 0f) return Heard.Quiet
        return Heard(tops.filter { it.level > best * 0.18f }.sortedByDescending { it.level }.take(MOST).map { Tone(it.hz, it.level / best) }, smooth)
    }
    companion object { const val SIZE = 4096; const val LOW = 55f; const val HIGH = 5_000f; const val MOST = 4 }
}

internal object Fourier {
    fun run(re: FloatArray, im: FloatArray) { val n = re.size; var j = 0
        for (i in 1 until n) { var b = n shr 1; while (j and b != 0) { j = j xor b; b = b shr 1 }; j = j or b; if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val c = im[i]; im[i] = im[j]; im[j] = c } }
        var len = 2
        while (len <= n) { val t = -2 * PI / len; val h = len / 2
            for (k in 0 until h) { val wr = cos(t * k).toFloat(); val wi = sin(t * k).toFloat(); var i = k
                while (i < n) { val q = i + h; val xr = re[q] * wr - im[q] * wi; val xi = re[q] * wi + im[q] * wr; re[q] = re[i] - xr; im[q] = im[i] - xi; re[i] += xr; im[i] += xi; i += len } }
            len = len shl 1 } }
}

/**
 * A square plate with free edges, shaken at one point, after Chladni's rule: a shape with m and n crossings rings at a pitch that goes with
 * m² + n². Every tone wakes all shapes a little and the ones close to its pitch a lot, so the figure between two resonances is a true mix.
 * The usual simple formula for the shapes, not a solution for a real piece of metal.
 */
class Plate(val n: Int = 96) {
    class Shape(val m: Int, val k: Int, val sign: Int) { val hz get() = BASE * (m * m + k * k) }
    private val waves = Array(MOST + 1) { m -> FloatArray(n) { cos(PI * m * it / (n - 1)).toFloat() } }
    /** Where it is shaken, 0..1 across and down. The middle gives the most even figures. */
    @Volatile var at: Pair<Float, Float> = 0.5f to 0.5f
    /** How far each place swings, 0..1. Sand leaves the high places and stays where this is 0. */
    var swing = FloatArray(n * n); private set
    private val re = FloatArray(n * n); private val im = FloatArray(n * n); private val sum = FloatArray(n * n)

    private fun push(s: Shape): Float { val (x, y) = at; fun c(m: Int, v: Float): Float { return cos(PI * m * v).toFloat() }; return c(s.m, x) * c(s.k, y) + s.sign * c(s.k, x) * c(s.m, y) }

    /** The pitches at which this plate, shaken there, makes a clear figure. */
    fun clear(): List<Float> = SHAPES.filter { abs(push(it)) > 0.35f }.map { it.hz }.distinct().sorted()

    fun shake(tones: List<Tone>, ease: Float = 1f) {
        val out = sum; out.fill(0f)
        for (t in tones) { re.fill(0f); im.fill(0f); val f = t.hz.coerceIn(BASE, HIGHEST)
            val w = SHAPES.mapNotNull { s -> val p = push(s); if (abs(p) < 0.02f) null else { val a = 1 - (s.hz / f).let { it * it }; val b = DAMP; val d = a * a + b * b; Triple(s, p * a / d, p * b / d) } }.sortedByDescending { hypot(it.second, it.third) }.take(10)
            if (w.isEmpty()) continue
            for ((s, a, b) in w) { val wm = waves[s.m]; val wk = waves[s.k]
                for (y in 0 until n) { val ym = wm[y] * s.sign; val yk = wk[y]; val o = y * n; for (x in 0 until n) { val v = wm[x] * yk + wk[x] * ym; re[o + x] += a * v; im[o + x] += b * v } } }
            var top = 1e-9f; for (i in re.indices) { val v = re[i] * re[i] + im[i] * im[i]; re[i] = v; if (v > top) top = v }
            val g = t.level * t.level / top; for (i in out.indices) out[i] += re[i] * g }
        var top = 1e-9f; for (v in out) if (v > top) top = v
        val old = swing; swing = FloatArray(n * n) { old[it] + (sqrt(out[it] / top) - old[it]) * ease }
    }
    fun swingAt(x: Float, y: Float): Float { val u = x.coerceIn(0f, 1f) * (n - 1); val v = y.coerceIn(0f, 1f) * (n - 1); val i = u.toInt().coerceAtMost(n - 2); val j = v.toInt().coerceAtMost(n - 2); val fu = u - i; val fv = v - j; val o = j * n + i; val s = swing
        return (s[o] * (1 - fu) + s[o + 1] * fu) * (1 - fv) + (s[o + n] * (1 - fu) + s[o + n + 1] * fu) * fv }

    companion object { const val BASE = 14f; private const val MOST = 18; private const val DAMP = 0.035f
        val SHAPES = buildList { for (m in 0..MOST) for (k in m..MOST) { if (m + k < 2) continue; add(Shape(m, k, 1)); if (m != k) add(Shape(m, k, -1)) } }
        val HIGHEST = BASE * 2 * MOST * MOST }
}

/** Grains that hop as hard as the plate under them swings, and so gather where it stands still. */
class Sand(val count: Int, seed: Int = 1) {
    val x = FloatArray(count); val y = FloatArray(count); /** How hard each was just thrown, 0..1. */ val hop = FloatArray(count)
    private var r = seed * 7919 + 1
    private fun rnd(): Float { r = r xor (r shl 13); r = r xor (r ushr 17); r = r xor (r shl 5); return (r and 0xFFFFFF) / 16777216f }
    init { scatter() }
    fun scatter() { for (i in 0 until count) { x[i] = rnd(); y[i] = rnd(); hop[i] = 0f } }
    fun step(p: Plate, loud: Float, dt: Float) {
        if (loud <= 0f) { hop.fill(0f); return }
        val k = (0.35f + 0.65f * loud) * (dt * 60f).coerceIn(0.2f, 3f); val e = 1.5f / p.n
        for (i in 0 until count) { val a = p.swingAt(x[i], y[i])
            // The weaker the throw, the seldomer a grain leaves the ground. So sand lies in ridges with a width, not in hairlines.
            val leave = a / REST; if (leave < 1f && rnd() > leave * leave) { hop[i] = 0f; continue }; hop[i] = if (leave < 1f) 0f else a * loud
            // Thrown any which way, and a little downhill, as a slope under a bouncing grain sends it.
            val gx = p.swingAt(x[i] + e, y[i]) - p.swingAt(x[i] - e, y[i]); val gy = p.swingAt(x[i], y[i] + e) - p.swingAt(x[i], y[i] - e)
            x[i] = back(x[i] + ((rnd() - 0.5f) * 0.034f * (0.12f + a) - gx * 0.006f) * k); y[i] = back(y[i] + ((rnd() - 0.5f) * 0.034f * (0.12f + a) - gy * 0.006f) * k) }
    }
    private companion object { const val REST = 0.14f }
    private fun back(v: Float) = (if (v < 0f) -v else if (v > 1f) 2f - v else v).coerceIn(0f, 1f)
}

/**
 * A shaken dish of water. The length of the ripples is the real one for water at that pitch (it answers at half of it); how many ways they
 * cross is picked from the pitch, because in a real dish that depends on its rim and depth.
 */
object Water {
    fun ways(hz: Float) = WAYS[(log2(hz.coerceAtLeast(55f) / 55f) * 12).toInt() % WAYS.size]
    private val WAYS = intArrayOf(5, 8, 7, 10, 9, 12)
    /** Metres from crest to crest. */
    fun ripple(hz: Float): Float { val w = PI * hz; var k = 50.0; repeat(40) { val f = G * k + S * k * k * k - w * w; k = (k - f / (G + 3 * S * k * k)).coerceAtLeast(1.0) }; return (2 * PI / k).toFloat() }
    /** Height at every place of an [n] by [n] picture of a dish [DISH] metres wide, about -1..1. */
    fun fill(out: FloatArray, n: Int, tones: List<Tone>, t: Float) { out.fill(0f); if (tones.isEmpty()) return; var all = 0f
        for (tone in tones.take(3)) { val ways = ways(tone.hz); val k = (2 * PI / ripple(tone.hz)).toFloat() * DISH / 2; val beat = cos(t * (2.2f + tone.hz / 900f)); all += tone.level
            for (j in 0 until ways) { val a = PI.toFloat() * j / ways; val cx = cos(a) * k * 2 / (n - 1); val cy = sin(a) * k * 2 / (n - 1); val from = -(cos(a) + sin(a)) * k
                // Stepping round a circle instead of asking for a cosine at every place.
                val sr = cos(cx); val si = sin(cx)
                for (y in 0 until n) { val p = from + cy * y; var u = cos(p); var v = sin(p); val o = y * n; val g = tone.level * beat / ways; for (x in 0 until n) { out[o + x] += u * g; val q = u * sr - v * si; v = u * si + v * sr; u = q } } } }
        for (i in out.indices) out[i] = out[i] / all }
    const val DISH = 0.05f; private const val G = 9.81; private const val S = 7.3e-5
}

/** The colour a pitch gets: once round the colours from one octave to the next, so the same note always has the same one. */
object Hue { fun of(hz: Float) = (log2(hz.coerceAtLeast(20f) / 261.63f).let { it - kotlin.math.floor(it) } * 360f)
    private val names = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
    fun note(hz: Float): String { val m = Math.round(69 + 12 * log2(hz / 440f)); return names[((m % 12) + 12) % 12] + (m / 12 - 1) } }

/** From a slider to a pitch and back, even to the ear. */
object Slide { const val LOW = 60f; const val HIGH = 4_000f
    fun hz(v: Float) = LOW * (HIGH / LOW).pow(v.coerceIn(0f, 1f))
    fun at(hz: Float) = (ln(hz.coerceIn(LOW, HIGH) / LOW) / ln(HIGH / LOW))
}

/** A pure tone that glides to a new pitch and never clicks. */
class ToneMaker(private val rate: Int) { private var phase = 0.0; private var now = 0f; private var gain = 0f
    fun fill(b: ShortArray, hz: Float, on: Boolean) { if (now == 0f) now = hz; for (i in b.indices) { now += (hz - now) * 0.0012f; gain += ((if (on) 0.28f else 0f) - gain) * 0.0009f; phase += 2 * PI * now / rate; if (phase > 2 * PI) phase -= 2 * PI; b[i] = (sin(phase) * gain * 32767).toInt().toShort() } }
    val silent get() = gain < 0.0005f }

/** How a glowing line fades with how far the plate swings there. */
fun glow(swing: Float, sharp: Float = 90f) = exp(-swing * swing * sharp)
