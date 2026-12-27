package app.ultimate.whisper

import app.ultimate.mesh.PeerRange
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Short messages from phone to phone as sound, near the top of hearing (17 to 19.8 kHz), with no network. Pure.
 *
 * A frame is a chirp to find it by, then symbols of three tones at once. Each tone is one of sixteen and carries four bits, so a symbol is twelve
 * bits. Between symbols is a pause for the room's echoes to die away. A Reed-Solomon code repairs symbols lost to a knock or a voice, and a
 * checksum makes sure that what could not be repaired is dropped: a wrong message is never shown.
 *
 * Anyone's phone nearby could read it. What must stay private has to be sealed before it gets here.
 */
object WhisperCode {
    const val RATE = 48_000
    /** The longest message, in bytes. */ const val MOST = 96
    private const val TONE = 2_048; private const val PAUSE = 1_024; private const val STEP = TONE + PAUSE
    private const val GAP = 1_024; private const val CHIRP = 1_920
    private const val LOW = 17_109.375; private const val APART = 56.25 // the band ends at 19.75 kHz
    private const val HEAD = 6
    private fun hz(group: Int, v: Int) = LOW + (group * 16 + v) * APART

    /** Its own sound, so it is never taken for a distance chirp: up, then down. */
    internal val mark: FloatArray = FloatArray(CHIRP) { i -> val t = i.toDouble() / RATE; val half = CHIRP / 2.0 / RATE; val k = 2_600 / half
        val phase = if (t < half) 17_100 * t + k * t * t / 2 else { val u = t - half; 17_100 * half + k * half * half / 2 + 19_700 * u - k * u * u / 2 }; (sin(2 * PI * phase) * edge(i, CHIRP)).toFloat() }
    private fun edge(i: Int, n: Int): Double { val r = n / 12.0; return when { i < r -> 0.5 * (1 - cos(PI * i / r)); i > n - 1 - r -> 0.5 * (1 - cos(PI * (n - 1 - i) / r)); else -> 1.0 } }

    private fun parity(n: Int) = (n / 2).coerceIn(6, 24).let { it + it % 2 }
    private fun symbols(bytes: Int) = (bytes * 8 + 11) / 12
    /** How long a message of [n] bytes sounds. */
    fun seconds(n: Int) = (CHIRP + GAP + (symbols(HEAD) + symbols(n + 2 + parity(n + 2))) * STEP) / RATE.toDouble()

    /** [kind] is 0 to 15. */
    fun write(kind: Int, message: ByteArray, loud: Float = 0.5f): FloatArray {
        require(message.size in 1..MOST && kind in 0..15); val sum = crc(kind, message); val body = message + byteArrayOf((sum shr 8).toByte(), sum.toByte())
        val head = Solomon.write(byteArrayOf(message.size.toByte(), (kind * 16 + (kind xor 0xA)).toByte()), HEAD - 2)
        val all = nibbles(head) + nibbles(Solomon.write(body, parity(body.size))); val out = FloatArray(CHIRP + GAP + all.size / 3 * STEP)
        for (i in 0 until CHIRP) out[i] = mark[i] * loud
        for (s in 0 until all.size / 3) { val at = CHIRP + GAP + s * STEP; for (g in 0..2) { val w = 2 * PI * hz(g, all[s * 3 + g]) / RATE; for (i in 0 until TONE) out[at + i] += (sin(w * i + g * 2.1) * edge(i, TONE) * loud / 3).toFloat() } }
        return out
    }
    /** Padded to whole symbols. */
    private fun nibbles(b: ByteArray): IntArray { val n = b.flatMap { listOf((it.toInt() shr 4) and 15, it.toInt() and 15) }; return IntArray(symbols(b.size) * 3) { n.getOrElse(it) { 0 } } }

    class Heard(val kind: Int, val message: ByteArray, /** Where it began and ended in the recording. */ val from: Int, val to: Int, /** How many bytes had to be repaired. */ val fixed: Int)
    sealed interface Look { data object Nothing : Look; /** One has begun at [from], and its end isn't here yet. */ data class Wait(val from: Int) : Look; data class Got(val heard: Heard) : Look; /** One was there and couldn't be read. */ data class Lost(val from: Int, val to: Int) : Look }

    fun read(rec: FloatArray): Look {
        val from = find(rec) ?: return Look.Nothing; return readAt(rec, from)
    }
    /** Where a frame begins in [rec], if one does. */
    fun find(rec: FloatArray): Int? { if (rec.size < CHIRP * 3) return null; val d = PeerRange.detect(rec, mark) ?: return null; return if (d.snr < 9) null else d.position.toInt() }
    /** Reads the frame that begins at [from]. */
    fun readAt(rec: FloatArray, from: Int): Look {
        val start = from + CHIRP + GAP; val headEnd = start + symbols(HEAD) * STEP; if (headEnd > rec.size) return Look.Wait(from)
        val (h, _) = Solomon.read(bytes(rec, start, HEAD), HEAD - 2) ?: return Look.Lost(from, start); val n = h[0].toInt() and 255; val kind = (h[1].toInt() shr 4) and 15
        if (n !in 1..MOST || (h[1].toInt() and 15) != (kind xor 0xA)) return Look.Lost(from, start)
        val par = parity(n + 2); val end = headEnd + symbols(n + 2 + par) * STEP; if (end - PAUSE > rec.size) return Look.Wait(from)
        val (b, fixed) = Solomon.read(bytes(rec, headEnd, n + 2 + par), par) ?: return Look.Lost(from, end); val message = b.copyOf(n)
        return if (crc(kind, message) == ((b[n].toInt() and 255) shl 8 or (b[n + 1].toInt() and 255))) Look.Got(Heard(kind, message, from, end.coerceAtMost(rec.size), fixed)) else Look.Lost(from, end)
    }
    private fun bytes(rec: FloatArray, at: Int, n: Int): ByteArray { val v = IntArray(symbols(n) * 3) { k -> val s = at + k / 3 * STEP; val e = (0..15).map { power(rec, s, hz(k % 3, it)) }; e.indexOf(e.max()) }; return ByteArray(n) { (v[it * 2] * 16 + v[it * 2 + 1]).toByte() } }
    /** How loud one tone is, with the ends of the stretch turned down so a neighbour doesn't spill into it. */
    private fun power(rec: FloatArray, at: Int, f: Double): Double { val c = 2 * cos(2 * PI * f / RATE); var a = 0.0; var b = 0.0
        for (i in 0 until TONE) { val x = (rec.getOrElse(at + i) { 0f }) * WINDOW[i]; val t = x + c * a - b; b = a; a = t }; return a * a + b * b - c * a * b }
    private val WINDOW = DoubleArray(TONE) { 0.54 - 0.46 * cos(2 * PI * it / (TONE - 1)) }
    private fun crc(kind: Int, b: ByteArray): Int { var c = 0xFFFF; for (x in byteArrayOf(kind.toByte()) + b) { c = c xor ((x.toInt() and 255) shl 8); repeat(8) { c = if (c and 0x8000 != 0) (c shl 1) xor 0x1021 else c shl 1; c = c and 0xFFFF } }; return c }
}

/** Reed-Solomon over bytes: with [parity] extra bytes, any parity/2 wrong ones are put right. */
internal object Solomon {
    private val exp = IntArray(512); private val log = IntArray(256)
    init { var x = 1; for (i in 0 until 255) { exp[i] = x; log[x] = i; x = x shl 1; if (x and 256 != 0) x = x xor 0x11D }; for (i in 255 until 512) exp[i] = exp[i - 255] }
    private fun mul(a: Int, b: Int) = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]
    private fun inv(a: Int) = exp[255 - log[a]]
    fun write(data: ByteArray, parity: Int): ByteArray {
        var g = intArrayOf(1); for (i in 0 until parity) { val n = IntArray(g.size + 1); for (j in g.indices) { n[j] = n[j] xor g[j]; n[j + 1] = n[j + 1] xor mul(g[j], exp[i]) }; g = n }
        val r = IntArray(data.size + parity) { if (it < data.size) data[it].toInt() and 255 else 0 }; for (i in data.indices) { val c = r[i]; if (c != 0) for (j in 1 until g.size) r[i + j] = r[i + j] xor mul(g[j], c) }
        return ByteArray(r.size) { if (it < data.size) data[it] else r[it].toByte() }
    }
    /** The data and how many bytes were wrong, or null when there were too many. */
    fun read(code: ByteArray, parity: Int): Pair<ByteArray, Int>? {
        val r = IntArray(code.size) { code[it].toInt() and 255 }; fun signs() = IntArray(parity) { i -> var y = 0; for (v in r) y = mul(y, exp[i]) xor v; y }
        val s = signs(); if (s.all { it == 0 }) return code.copyOf(code.size - parity) to 0
        // Berlekamp-Massey: the shortest rule the signs follow. Lowest power first.
        var c = intArrayOf(1); var b = intArrayOf(1); var l = 0; var m = 1; var bb = 1
        for (n in 0 until parity) { var d = s[n]; for (i in 1..l) d = d xor mul(c.getOrElse(i) { 0 }, s[n - i]); if (d == 0) { m++; continue }
            val t = c; val k = mul(d, inv(bb)); val x = IntArray(maxOf(c.size, b.size + m)); for (i in c.indices) x[i] = c[i]; for (i in b.indices) x[i + m] = x[i + m] xor mul(k, b[i]); c = x; if (2 * l <= n) { l = n + 1 - l; b = t; bb = d; m = 1 } else m++ }
        if (l > parity / 2) return null
        val at = r.indices.filter { p -> val x = exp[(255 - (r.size - 1 - p) % 255) % 255]; var y = 0; for (i in l downTo 0) y = mul(y, x) xor c.getOrElse(i) { 0 }; y == 0 }; if (at.size != l) return null
        // Forney: how wrong each one is.
        val o = IntArray(parity) { i -> var v = 0; for (j in 0..minOf(i, l)) v = v xor mul(c.getOrElse(j) { 0 }, s[i - j]); v }
        for (p in at) { val e = r.size - 1 - p; val x = exp[(255 - e % 255) % 255]; var top = 0; for (i in parity - 1 downTo 0) top = mul(top, x) xor o[i]; var low = 0; var i = 1; while (i <= l) { var q = c.getOrElse(i) { 0 }; repeat(i - 1) { q = mul(q, x) }; low = low xor q; i += 2 }
            if (low == 0) return null; r[p] = r[p] xor mul(exp[e % 255], mul(top, inv(low))) }
        return if (signs().all { it == 0 }) ByteArray(r.size - parity) { r[it].toByte() } to at.size else null
    }
}
