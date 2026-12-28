package app.ultimate.audio.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Takes the noise out of one moment of speech: 257 pitches in, as pairs of numbers, and the same without what isn't a voice out. It remembers the moments before, so one per channel. */
interface HushNet : AutoCloseable { fun step(from: FloatArray, to: FloatArray) }

/**
 * Takes wind, hum and rattle out of speech, piece by piece, at any rate and with as many samples out as in. The [HushNet] hears up to 8 kHz; what is
 * higher is turned down as much as it turned down the hiss just below, so a voice keeps its brightness and a pause is still a pause. Pure.
 */
class Hush(private val rate: Int, private val channels: Int, net: () -> HushNet) : AutoCloseable {
    private val lanes = List(channels) { Lane(rate, net()) }
    /** [n] shorts, channels in turn. What comes back may be fewer at first and more later; [finish] gives the rest. */
    fun process(pcm: ShortArray, n: Int = pcm.size): ShortArray { val f = n / channels; lanes.forEachIndexed { c, l -> val x = FloatArray(f) { pcm[it * channels + c] / 32768f }; l.push(x) }; return take() }
    fun finish(): ShortArray { lanes.forEach { it.end() }; return take() }
    private fun take(): ShortArray { val n = lanes.minOf { it.ready }; if (n == 0) return ShortArray(0); val out = ShortArray(n * channels)
        lanes.forEachIndexed { c, l -> val x = l.take(n); for (i in 0 until n) out[i * channels + c] = (x[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort() }; return out }
    override fun close() = lanes.forEach { it.net.close() }

    private class Lane(rate: Int, val net: HushNet) {
        private val top = min(7_600.0, 0.475 * rate); private val down = Sinc(rate, AT, top); private val lowIn = Sinc(AT, rate, top); private val lowOut = Sinc(AT, rate, top); private val spec = Spec()
        private val raw = Line(); private val was = Line(); private val now = Line(); private val gain = Line(); private val done = Line(); private var count = 0L
        private val wait = FloatArray(512); private var got = 0; private val from = FloatArray(514); private val to = FloatArray(514); private val sum = FloatArray(512); private var last = 1f; private var first = true
        private val step = AT.toDouble() / rate; private var out = 0L
        val ready get() = done.size

        fun push(x: FloatArray) { raw.add(x); count += x.size; hear(down.push(x)); mix(false) }
        fun end() { val low = down.finish((count * AT + down.from - 1) / down.from); hear(low)
            // Silence after the end, until the last real moment has come through.
            hear(FloatArray(1_024)); lowIn.finish(count).let(was::add); lowOut.finish(count).let(now::add); mix(true) }

        private fun hear(x: FloatArray) { val clean = Line()
            if (x.isEmpty()) return; was.add(lowIn.push(x)); var i = 0
            while (i < x.size) { val k = min(256 - got, x.size - i); System.arraycopy(x, i, wait, 256 + got, k); got += k; i += k; if (got == 256) { got = 0; moment(clean); System.arraycopy(wait, 256, wait, 0, 256) } }
            now.add(lowOut.push(clean.all())) }
        private fun moment(clean: Line) {
            spec.ahead(wait, from); net.step(from, to); spec.back(to, sum); var a = 1e-9f; var b = 1e-9f
            for (k in 128..240) { a += from[2 * k] * from[2 * k] + from[2 * k + 1] * from[2 * k + 1]; b += to[2 * k] * to[2 * k] + to[2 * k + 1] * to[2 * k + 1] }
            val g = sqrt(b / a).coerceIn(0f, 1f)
            // The very first half came from before the beginning.
            if (first) first = false else { clean.add(sum, 256); gain.add(FloatArray(256) { last + (g - last) * it / 256f }) }
            last = g; System.arraycopy(sum, 256, sum, 0, 256); sum.fill(0f, 256, 512)
        }
        private fun mix(all: Boolean) { var n = minOf(raw.size, was.size, now.size)
            val far = gain.end; n = min(n.toLong(), if (far == 0L) 0L else ((far - 1) / step).toLong() + 1 - out).toInt().coerceAtLeast(0); if (all) n = min(n.toLong(), count - out).toInt(); if (n == 0) return
            val x = raw.take(n); val l = was.take(n); val c = now.take(n); val y = FloatArray(n) { val g = gain.at(((out + it) * step).toLong()); g * (x[it] - l[it]) + c[it] }
            out += n; gain.drop((out * step).toLong()); done.add(y) }
        fun take(n: Int) = done.take(n)
    }

    /** Numbers in a row, taken from the front. */
    private class Line { private var a = FloatArray(1 shl 12); private var s = 0; private var e = 0; private var gone = 0L
        val size get() = e - s; /** How many ever came in. */ val end get() = gone + size
        fun add(x: FloatArray, n: Int = x.size) { if (e + n > a.size) { val need = size + n; val b = if (need > a.size / 2) FloatArray(maxOf(need * 2, a.size)) else a; System.arraycopy(a, s, b, 0, size); e -= s; s = 0; a = b }; System.arraycopy(x, 0, a, e, n); e += n }
        fun take(n: Int) = a.copyOfRange(s, s + n).also { s += n; gone += n }
        fun all() = take(size)
        fun at(i: Long) = a[(s + (i - gone)).toInt().coerceIn(s, e - 1)]
        /** Everything before number [i] can go. */ fun drop(i: Long) { val n = (i - gone).coerceIn(0, (size - 1).coerceAtLeast(0).toLong()).toInt(); s += n; gone += n }
    }

    /** From one rate to another, keeping only what is below [top], with every sample exactly at its own time. */
    private class Sinc(rateIn: Int, rateOut: Int, top: Double) {
        private val g = gcd(rateIn, rateOut); val from = rateIn / g; private val to = rateOut / g; private val half = kotlin.math.ceil(16 * rateIn / (2 * top)).toInt()
        private val table = Array(to) { p -> val at = p.toDouble() / to; val t = DoubleArray(2 * half + 1) { i -> val d = i - half - at; val w = d / (half + 1); val x = 2 * top / rateIn * d
            (if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)) * (0.5 + 0.5 * cos(PI * w.coerceIn(-1.0, 1.0))) }; val s = t.sum(); FloatArray(t.size) { (t[it] / s).toFloat() } }
        private var buf = FloatArray(0); /** Which sample [buf] begins with. */ private var base = -half.toLong(); private var k = 0L
        init { buf = FloatArray(half) }
        fun push(x: FloatArray): FloatArray { buf += x; return go(Long.MAX_VALUE) }
        /** Silence behind the end, and exactly [total] samples altogether. */
        fun finish(total: Long): FloatArray { val need = ((total - 1) * from / to + half + 1 - (base + buf.size - 1)).coerceAtLeast(0); buf += FloatArray(need.toInt()); return go(total) }
        private fun go(total: Long): FloatArray { val has = base + buf.size; var n = 0; while (k + n < total && (k + n) * from / to + half < has) { val left = ((has - half) * to - 1) / from - (k + n) + 1; n += min(maxOf(1L, left - 1), total - k - n).toInt().coerceAtLeast(1) }
            while (n > 0 && (k + n - 1) * from / to + half >= has) n--
            val out = FloatArray(n) { i -> val p = (k + i) * from; val t = table[(p % to).toInt()]; var o = (p / to - half - base).toInt(); var s = 0f; for (v in t) s += v * buf[o++]; s }
            k += n; val keep = (k * from / to - half - base).toInt().coerceIn(0, buf.size); if (keep > 0) { buf = buf.copyOfRange(keep, buf.size); base += keep }; return out }
        private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }

    /** 512 samples to 257 pitches and back, both with the same gentle edges, so neighbours add up to what they were. */
    private class Spec { private val n = 512; private val win = FloatArray(n) { sqrt(0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }; private val c = FloatArray(n / 2) { cos(2 * PI * it / n).toFloat() }; private val s = FloatArray(n / 2) { sin(2 * PI * it / n).toFloat() }
        private val re = FloatArray(n); private val im = FloatArray(n)
        fun ahead(x: FloatArray, to: FloatArray) { for (i in 0 until n) { re[i] = x[i] * win[i]; im[i] = 0f }; turn(-1f); for (k in 0..n / 2) { to[2 * k] = re[k]; to[2 * k + 1] = im[k] } }
        /** Added onto what is in [sum]. */
        fun back(f: FloatArray, sum: FloatArray) { for (k in 0..n / 2) { re[k] = f[2 * k]; im[k] = if (k == 0 || k == n / 2) 0f else f[2 * k + 1] }; for (k in 1 until n / 2) { re[n - k] = re[k]; im[n - k] = -im[k] }; turn(1f); for (i in 0 until n) sum[i] += re[i] / n * win[i] }
        private fun turn(way: Float) { var j = 0; for (i in 1 until n) { var b = n shr 1; while (j and b != 0) { j = j xor b; b = b shr 1 }; j = j xor b; if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r; val q = im[i]; im[i] = im[j]; im[j] = q } }
            var len = 2; while (len <= n) { val h = len / 2; val d = n / len; var i = 0; while (i < n) { for (k in 0 until h) { val wr = c[k * d]; val wi = way * s[k * d]; val a = i + k; val b = a + h; val r = re[b] * wr - im[b] * wi; val q = re[b] * wi + im[b] * wr
                re[b] = re[a] - r; im[b] = im[a] - q; re[a] += r; im[a] += q }; i += len }; len *= 2 } }
    }
    companion object { const val AT = 16_000 }
}
