package app.ultimate.gif

import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.max

/** The 255 colours that stand in best for the ones it has [seen], and which of them stands in for any colour. */
class Palette private constructor(val colors: IntArray) { private val near = ByteArray(1 shl 16)
    init { for (k in near.indices) { val r = (k shr 11) * 255 / 31; val g = (k shr 5 and 63) * 255 / 63; val b = (k and 31) * 255 / 31; var best = 0; var far = Int.MAX_VALUE
            for (i in colors.indices) { val c = colors[i]; val x = r - (c shr 16 and 255); val y = g - (c shr 8 and 255); val z = b - (c and 255); val d = 3 * x * x + 6 * y * y + z * z; if (d < far) { far = d; best = i } }; near[k] = best.toByte() } }
    fun of(r: Int, g: Int, b: Int): Byte = near[(r * 31 + 127) / 255 shl 11 or ((g * 63 + 127) / 255 shl 5) or (b * 31 + 127) / 255]
    /** How far apart neighbouring colours are, so the mixing pattern is only as strong as it has to be. */
    val gap: Float = if (colors.size < 2) 0f else colors.map { c -> colors.minOf { o -> if (o == c) Int.MAX_VALUE else max(abs((c shr 16 and 255) - (o shr 16 and 255)), max(abs((c shr 8 and 255) - (o shr 8 and 255)), abs((c and 255) - (o and 255)))) } }.filter { it < 256 }.average().let { if (it.isNaN()) 0f else it.toFloat().coerceIn(0f, 32f) }

    class Maker { private val n = IntArray(1 shl 15); private val sum = Array(3) { LongArray(1 shl 15) }
        fun seen(px: IntArray) { for (c in px) { val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255; val k = r shr 3 shl 10 or (g shr 3 shl 5) or (b shr 3); n[k]++; sum[0][k] += r.toLong(); sum[1][k] += g.toLong(); sum[2][k] += b.toLong() } }
        /** Cuts the box of colours that is most spread out, again and again. */
        fun make(most: Int = 255): Palette { val used = n.indices.filter { n[it] > 0 }.toIntArray(); fun v(k: Int, c: Int) = sum[c][k].toDouble() / n[k]
            class Box(val a: Int, val e: Int) { var axis = 0; var worth = 0.0; var mean = 0
                init { var w = 0.0; val m = DoubleArray(3); val q = DoubleArray(3); for (i in a until e) { val k = used[i]; w += n[k]; for (c in 0..2) { val x = v(k, c); m[c] += x * n[k]; q[c] += x * x * n[k] } }; val s = DoubleArray(3) { c -> (q[c] - m[c] * m[c] / w).coerceAtLeast(0.0) * (if (c == 1) 2.0 else if (c == 0) 1.4 else 1.0) }; axis = s.indices.maxBy { s[it] }; worth = if (e - a < 2) 0.0 else s[axis]
                    mean = ((m[0] / w + 0.5).toInt() shl 16) or ((m[1] / w + 0.5).toInt() shl 8) or (m[2] / w + 0.5).toInt() } }
            if (used.isEmpty()) return Palette(intArrayOf(0)); val all = arrayListOf(Box(0, used.size))
            while (all.size < most) { val b = all.maxBy { it.worth }; if (b.worth <= 0.0) break; val part = used.copyOfRange(b.a, b.e).sortedBy { v(it, b.axis) }; part.forEachIndexed { i, k -> used[b.a + i] = k }; val mid = part.sumOf { v(it, b.axis) * n[it] } / part.sumOf { n[it].toDouble() }
                val at = (b.a + part.indexOfFirst { v(it, b.axis) > mid }.let { if (it <= 0) part.size / 2 else it }).coerceIn(b.a + 1, b.e - 1); all -= b; all += Box(b.a, at); all += Box(at, b.e) }
            return Palette(all.map { it.mean }.distinct().toIntArray()) } }
}

/**
 * Writes a moving GIF that plays for ever. What stands still isn't written again, and in-between colours are mixed with a pattern
 * that keeps its place, so still parts don't crawl.
 */
class GifWriter(private val out: OutputStream, private val w: Int, private val h: Int, private val pal: Palette) : AutoCloseable {
    private val shown = ByteArray(w * h) { CLEAR.toByte() }; private val from = IntArray(w * h); private var first = true
    init { require(w in 1..65535 && h in 1..65535); out.write("GIF89a".toByteArray()); two(w); two(h); out.write(0xF7); out.write(CLEAR); out.write(0)
        for (i in 0 until 256) { val c = pal.colors.getOrElse(i) { 0 }; out.write(c shr 16 and 255); out.write(c shr 8 and 255); out.write(c and 255) }
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11)); out.write("NETSCAPE2.0".toByteArray()); out.write(byteArrayOf(3, 1, 0, 0, 0)) }
    private fun two(v: Int) { out.write(v and 255); out.write(v shr 8 and 255) }

    /** [hundredths] is how long it stays, in 1/100 s; most viewers can't go below 2. */
    fun add(px: IntArray, hundredths: Int) { require(px.size == w * h); val now = ByteArray(w * h); var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; val c = px[i]; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            // Noise the eye doesn't see is not a change.
            if (!first) { val o = from[i]; if (abs(r - (o shr 16 and 255)) <= 5 && abs(g - (o shr 8 and 255)) <= 4 && abs(b - (o and 255)) <= 6) { now[i] = CLEAR.toByte(); continue } }
            val d = (MIX[(y and 7) * 8 + (x and 7)] * pal.gap).toInt(); val p = pal.of((r + d).coerceIn(0, 255), (g + d).coerceIn(0, 255), (b + d).coerceIn(0, 255)); from[i] = c
            if (!first && p == shown[i]) now[i] = CLEAR.toByte() else { now[i] = p; shown[i] = p; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y } }
        if (x1 < 0) { x0 = 0; y0 = 0; x1 = 0; y1 = 0 }
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x05)); two(hundredths.coerceIn(2, 65535)); out.write(CLEAR); out.write(0); out.write(0x2C); two(x0); two(y0); two(x1 - x0 + 1); two(y1 - y0 + 1); out.write(0); lzw(now, x0, y0, x1, y1); first = false }

    private fun lzw(p: ByteArray, x0: Int, y0: Int, x1: Int, y1: Int) { out.write(8); val block = ByteArray(255); var n = 0; var acc = 0; var bits = 0; var size = 9; var next = 258; val table = HashMapInt()
        fun put(b: Int) { block[n++] = b.toByte(); if (n == 255) { out.write(255); out.write(block); n = 0 } }
        fun code(c: Int) { acc = acc or (c shl bits); bits += size; while (bits >= 8) { put(acc and 255); acc = acc ushr 8; bits -= 8 } }
        code(256); var had = -1
        for (y in y0..y1) for (x in x0..x1) { val k = p[y * w + x].toInt() and 255; if (had < 0) { had = k; continue }; val key = had shl 8 or k; val c = table[key]
            if (c >= 0) had = c else { code(had); had = k; if (next < 4096) { table[key] = next; if (next == 1 shl size) size++; next++ } else { code(256); table.clear(); size = 9; next = 258 } } }
        code(had); if (next == 1 shl size && size < 12) size++; code(257); if (bits > 0) put(acc and 255); if (n > 0) { out.write(n); out.write(block, 0, n) }; out.write(0) }

    override fun close() { out.write(0x3B); out.close() }

    private class HashMapInt { private val k = IntArray(1 shl 13) { -1 }; private val v = IntArray(1 shl 13); private fun at(key: Int): Int { var i = (key * -1640531527) ushr 19; while (k[i] != -1 && k[i] != key) i = (i + 1) and 8191; return i }
        operator fun get(key: Int) = at(key).let { if (k[it] == key) v[it] else -1 }; operator fun set(key: Int, x: Int) { val i = at(key); k[i] = key; v[i] = x }; fun clear() = k.fill(-1) }

    companion object { const val CLEAR = 255
        private val MIX = FloatArray(64) { i -> var x = i % 8; var y = i / 8; var v = 0; for (b in 0..2) { v = v shl 2 or ((x xor y and 1) shl 1 or (y and 1)); x = x shr 1; y = y shr 1 }; (v + 0.5f) / 64 - 0.5f } }
}

/** Which moments of a film become pictures. */
data class Cut(val startMs: Long, val lengthMs: Long, val speed: Float = 1f, val back: Boolean = false, val fps: Int = 12) {
    /** Pictures on the way there. A long one gets fewer a second, never a different speed. */ private val n = max(1, Math.round(lengthMs / 1000.0 / speed * fps).toInt()).coerceAtMost(MOST)
    /** Moments in the film, in playing order. */
    val moments: List<Long> get() { val on = List(n) { startMs + lengthMs * it / n }; return if (back && n > 2) on + on.subList(1, n - 1).asReversed() else on }
    /** How long picture [i] stays, so that no time gets lost to rounding. */ fun stay(i: Int): Int { val all = lengthMs / 10.0 / speed; return ((i + 1) * all / n).toInt() - (i * all / n).toInt() }
    companion object { const val MOST = 180; const val LONGEST = 12_000L; val SPEEDS = listOf(0.5f, 1f, 1.5f, 2f)
        /** No side longer than [side], and never larger than it is. */ fun size(w: Int, h: Int, side: Int): Pair<Int, Int> { val s = (side.toFloat() / max(w, h)).coerceAtMost(1f); return max(1, Math.round(w * s)) to max(1, Math.round(h * s)) } } }
