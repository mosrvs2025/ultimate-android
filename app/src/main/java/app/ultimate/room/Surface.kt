package app.ultimate.room

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The camera's colours laid over a depth picture: the same view, usually with more points. Colours are 0xRRGGBB, -1 where there is none. */
class Paint3(val w: Int, val h: Int, val rgb: IntArray)
/** Real surfaces with their real colours: corners, which way they face, and triangles. */
class Mesh(val xyz: FloatArray, val normal: FloatArray, val rgb: IntArray, val tris: IntArray) { val corners get() = xyz.size / 3; val faces get() = tris.size / 3 }

/**
 * What a room looks like, not only where something is: every cube near a surface knows how far it is from it, averaged over all the views, and its colour.
 * The surface is where that distance is nought, so it lies between the cubes and comes out smooth, while [RoomMap] keeps doing the measuring.
 */
class Surface(val cube: Float = 0.03f) {
    private class Block { val d = ShortArray(N3) { 32767 }; val w = FloatArray(N3); val c = IntArray(N3); val cw = FloatArray(N3) }
    private val blocks = HashMap<Long, Block>()
    /** How far either side of a surface is kept. Wider than the depth is noisy, or a wall comes out double. */ private val reach = max(cube * 3f, 0.11f)
    private val side = cube * N
    val size get() = blocks.size
    val full get() = blocks.size >= FULL
    /** Goes up when anything was added. */ @Volatile var version = 0; private set
    fun clear() { blocks.clear(); version++ }

    private fun block(x: Float, y: Float, z: Float) = key(floor(x / side).toInt(), floor(y / side).toInt(), floor(z / side).toInt())

    /** Adds one picture that [ScanIntegrator] found good enough. */
    fun add(f: DepthFrame, paint: Paint3?, maxRange: Float = 4f, bodyRadius: Float = 0.45f) { val p = f.pose; val w = f.w; val h = f.h
        val depth = FloatArray(w * h); val sure = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; val raw = (f.mm[i].toInt() and 0xFFFF) / 1000f; val conf = if (f.conf == null) 200 else f.conf[i].toInt() and 0xFF
            var d = raw; var s = (conf / 200f).coerceIn(0.25f, 1f)
            if (raw < 0.3f || raw > maxRange || conf < 50 || edge(f.mm, w, h, x, y, raw)) { d = (f.fill?.get(i)?.toInt() ?: 0).and(0xFFFF) / 1000f; s = 0.12f; if (d < 0.4f || d > min(maxRange, 3.5f) || edge(f.fill!!, w, h, x, y, d)) continue }
            // Your own legs, as in the measuring map.
            val nx = (x + 0.5f - f.cx) * d / f.fx; val ny = (f.cy - y - 0.5f) * d / f.fy
            val wx = p[0] * nx + p[4] * ny - p[8] * d; val wy = p[1] * nx + p[5] * ny - p[9] * d; val wz = p[2] * nx + p[6] * ny - p[10] * d
            if (wx * wx + wz * wz < bodyRadius * bodyRadius && wy < -0.35f && wy > -1.9f) continue
            depth[i] = d; sure[i] = s / (0.4f + d * d * 0.35f) }
        // The blocks a surface runs through in this picture.
        val near = HashSet<Long>()
        for (y in 0 until h step 2) for (x in 0 until w step 2) { val d = depth[y * w + x]; if (d == 0f) continue; var t = d - reach; while (t <= d + reach) { val nx = (x + 0.5f - f.cx) * t / f.fx; val ny = (f.cy - y - 0.5f) * t / f.fy
            near += block(p[0] * nx + p[4] * ny - p[8] * t + p[12], p[1] * nx + p[5] * ny - p[9] * t + p[13], p[2] * nx + p[6] * ny - p[10] * t + p[14]); t += side * 0.5f } }
        for (k in near) if (k in blocks || blocks.size < FULL) blocks.getOrPut(k) { Block() }
        val half = side / 2
        for ((k, b) in blocks) { val bx = ux(k) * side; val by = uy(k) * side; val bz = uz(k) * side
            // Where its middle lies in the picture: most blocks are behind you or out of sight.
            val mx = bx + half - p[12]; val my = by + half - p[13]; val mz = bz + half - p[14]; val far = -(p[8] * mx + p[9] * my + p[10] * mz); if (far < -half * 1.8f || far > maxRange + side) continue
            if (k !in near && far > 0.2f) { val sx = ((p[0] * mx + p[1] * my + p[2] * mz) / far * f.fx + f.cx); val sy = f.cy - (p[4] * mx + p[5] * my + p[6] * mz) / far * f.fy; val m = side * f.fx / far; if (sx < -m || sx > w + m || sy < -m || sy > h + m) continue }
            for (i in 0 until N3) { val vx = bx + ((i and 7) + 0.5f) * cube - p[12]; val vy = by + ((i shr 3 and 7) + 0.5f) * cube - p[13]; val vz = bz + ((i shr 6) + 0.5f) * cube - p[14]
                val z = -(p[8] * vx + p[9] * vy + p[10] * vz); if (z < 0.25f) continue
                val u = (p[0] * vx + p[1] * vy + p[2] * vz) / z * f.fx + f.cx; val v = f.cy - (p[4] * vx + p[5] * vy + p[6] * vz) / z * f.fy; val xi = floor(u).toInt(); val yi = floor(v).toInt(); if (xi !in 0 until w || yi !in 0 until h) continue
                val j = yi * w + xi; val d = depth[j]; if (d == 0f) continue; val off = d - z; if (off < -reach) continue
                val s = sure[j] * (if (off < 0) 1f + off / reach * 0.7f else if (off > reach) 0.4f else 1f); val now = min(1f, off / reach); val old = b.w[i]; val all = old + s
                b.d[i] = ((b.d[i] * old + now * 32767f * s) / all).toInt().toShort(); b.w[i] = min(all, MOST)
                if (paint != null && abs(off) < cube * 1.6f) { val cx = (u * paint.w / w).toInt().coerceIn(0, paint.w - 1); val cy = (v * paint.h / h).toInt().coerceIn(0, paint.h - 1); val c = paint.rgb[cy * paint.w + cx]
                    // Colours seen from close by are sharper, and count for much more.
                    if (c >= 0) { val cs = sure[j] * sure[j] * (1f - abs(off) / (cube * 1.8f)); val had = b.cw[i]; val sum = had + cs; val q = b.c[i]; fun mix(sh: Int) = (((q shr sh and 255) * had + (c shr sh and 255) * cs) / sum + 0.5f).toInt().coerceIn(0, 255)
                        b.c[i] = mix(16) shl 16 or (mix(8) shl 8) or mix(0); b.cw[i] = min(sum, MOST_INK) } } } }
        version++ }

    private fun edge(a: ShortArray, w: Int, h: Int, x: Int, y: Int, d: Float): Boolean { val lim = max(0.12f, 0.08f * d); fun off(i: Int): Boolean { val n = (a[i].toInt() and 0xFFFF) / 1000f; return n > 0f && abs(n - d) > lim }
        return x + 1 < w && off(y * w + x + 1) || y + 1 < h && off((y + 1) * w + x) || x > 0 && off(y * w + x - 1) || y > 0 && off((y - 1) * w + x) }

    /** Brings another scan of the same room into this one, lined up by [a]. */
    fun absorb(o: Surface, a: Alignment) { val near = HashSet<Long>(); val got = FloatArray(6)
        for ((k, b) in o.blocks) { if (b.w.all { it == 0f }) continue; for (x in 0..2) for (y in 0..2) for (z in 0..2) { val q = a.apply(P3((ux(k) + x / 2f) * o.side, (uy(k) + y / 2f) * o.side, (uz(k) + z / 2f) * o.side)); near += block(q.x, q.y, q.z) } }
        for (k in near) { var b = blocks[k]; for (i in 0 until N3) { val q = a.invert(P3(ux(k) * side + ((i and 7) + 0.5f) * cube, uy(k) * side + ((i shr 3 and 7) + 0.5f) * cube, uz(k) * side + ((i shr 6) + 0.5f) * cube)); if (!o.at(q, got)) continue
            val t = b ?: Block().also { b = it; blocks[k] = it }; val w = t.w[i]; val s = got[1] * 0.9f; t.d[i] = ((t.d[i] * w + got[0] * 32767f * s) / (w + s)).toInt().toShort(); t.w[i] = min(w + s, MOST)
            if (got[5] > 0f) { val h = t.cw[i]; val sum = h + got[5]; val c = t.c[i]; fun mix(sh: Int, v: Float) = (((c shr sh and 255) * h + v * got[5]) / sum + 0.5f).toInt().coerceIn(0, 255)
                t.c[i] = mix(16, got[2]) shl 16 or (mix(8, got[3]) shl 8) or mix(0, got[4]); t.cw[i] = min(sum, MOST_INK) } } }
        version++ }
    /** Distance, weight, red, green, blue and colour weight at a spot, between the eight cubes round it. */
    private fun at(p: P3, out: FloatArray): Boolean { val gx = p.x / cube - 0.5f; val gy = p.y / cube - 0.5f; val gz = p.z / cube - 0.5f; val x = floor(gx).toInt(); val y = floor(gy).toInt(); val z = floor(gz).toInt(); val fx = gx - x; val fy = gy - y; val fz = gz - z; out.fill(0f); var share = 0f; var light = 1e9f; var ink = 0f
        for (c in 0..7) { val cx = x + (c and 1); val cy = y + (c shr 1 and 1); val cz = z + (c shr 2); val b = blocks[key(cx shr 3, cy shr 3, cz shr 3)] ?: return false; val i = (cz and 7 shl 6) or (cy and 7 shl 3) or (cx and 7); if (b.w[i] <= 0f) return false
            val s = (if (c and 1 == 1) fx else 1 - fx) * (if (c shr 1 and 1 == 1) fy else 1 - fy) * (if (c shr 2 == 1) fz else 1 - fz); share += s; out[0] += s * b.d[i] / 32767f; light = min(light, b.w[i]); if (b.cw[i] > 0f) { out[2] += s * (b.c[i] shr 16 and 255); out[3] += s * (b.c[i] shr 8 and 255); out[4] += s * (b.c[i] and 255); ink += s; out[5] = max(out[5], b.cw[i]) } }
        out[1] = light; if (ink > 0f) for (k in 2..4) out[k] /= ink; return share > 0f }

    /** The surface as triangles. Loose crumbs of fewer than [crumb] corners are left out. [sure]: how much has to have been seen. */
    fun mesh(sure: Float = 0.5f, crumb: Int = 150): Mesh { val xyz = Floats(); val ink = Ints(); val nrm = Floats(); val tris = Ints(); val at = HashMap<Long, IntArray>(blocks.size * 2)
        val d = FloatArray(8); val nb = arrayOfNulls<Block>(8)
        for ((k, _) in blocks) { val bx = ux(k); val by = uy(k); val bz = uz(k); for (c in 0..7) nb[c] = blocks[key(bx + (c and 1), by + (c shr 1 and 1), bz + (c shr 2))]; var ids: IntArray? = null
            for (i in 0 until N3) { val x = i and 7; val y = i shr 3 and 7; val z = i shr 6; var signs = 0; var ok = true; var r = 0f; var g = 0f; var bl = 0f; var cs = 0f
                for (c in 0..7) { val cx = x + (c and 1); val cy = y + (c shr 1 and 1); val cz = z + (c shr 2); val b = nb[(cx shr 3) or (cy shr 3 shl 1) or (cz shr 3 shl 2)]; if (b == null) { ok = false; break }; val j = (cz and 7 shl 6) or (cy and 7 shl 3) or (cx and 7); if (b.w[j] < sure) { ok = false; break }
                    d[c] = b.d[j] / 32767f; if (d[c] < 0) signs = signs or (1 shl c) }
                if (!ok || signs == 0 || signs == 255) continue
                for (c in 0..7) { val cx = x + (c and 1); val cy = y + (c shr 1 and 1); val cz = z + (c shr 2); val b = nb[(cx shr 3) or (cy shr 3 shl 1) or (cz shr 3 shl 2)]!!; val j = (cz and 7 shl 6) or (cy and 7 shl 3) or (cx and 7); if (b.cw[j] > 0f) { val s = (1.05f - min(1f, abs(d[c]))) * min(1f, b.cw[j] * 4); val q = b.c[j]; r += s * (q shr 16 and 255); g += s * (q shr 8 and 255); bl += s * (q and 255); cs += s } }
                var px = 0f; var py = 0f; var pz = 0f; var n = 0
                for (e in EDGES) { val a = e shr 4; val b = e and 15; if ((signs shr a and 1) == (signs shr b and 1)) continue; val t = d[a] / (d[a] - d[b]); px += (a and 1) + t * ((b and 1) - (a and 1)); py += (a shr 1 and 1) + t * ((b shr 1 and 1) - (a shr 1 and 1)); pz += (a shr 2) + t * ((b shr 2) - (a shr 2)); n++ }
                val l = ids ?: IntArray(N3) { -1 }.also { ids = it; at[k] = it }; l[i] = xyz.n / 3
                xyz.add((bx * 8 + x + 0.5f + px / n) * cube); xyz.add((by * 8 + y + 0.5f + py / n) * cube); xyz.add((bz * 8 + z + 0.5f + pz / n) * cube); nrm.add(d[1] + d[3] + d[5] + d[7] - d[0] - d[2] - d[4] - d[6]); nrm.add(d[2] + d[3] + d[6] + d[7] - d[0] - d[1] - d[4] - d[5]); nrm.add(d[4] + d[5] + d[6] + d[7] - d[0] - d[1] - d[2] - d[3])
                ink.add(if (cs > 0f) (r / cs).toInt() shl 16 or ((g / cs).toInt() shl 8) or (bl / cs).toInt() else -1) } }
        fun corner(x: Int, y: Int, z: Int) = at[key(x shr 3, y shr 3, z shr 3)]?.get((z and 7 shl 6) or (y and 7 shl 3) or (x and 7)) ?: -1
        // Four neighbouring corners round every edge the surface crosses make two triangles.
        for ((k, b) in blocks) { val bx = ux(k) * 8; val by = uy(k) * 8; val bz = uz(k) * 8; if (at[k] == null && at[key(ux(k) - 1, uy(k), uz(k))] == null && at[key(ux(k), uy(k) - 1, uz(k))] == null && at[key(ux(k), uy(k), uz(k) - 1)] == null) continue
            for (i in 0 until N3) { if (b.w[i] < sure) continue; val x = bx + (i and 7); val y = by + (i shr 3 and 7); val z = bz + (i shr 6); val inside = b.d[i] < 0
                for (a in 0..2) { val nx = x + (if (a == 0) 1 else 0); val ny = y + (if (a == 1) 1 else 0); val nz = z + (if (a == 2) 1 else 0); val o = blocks[key(nx shr 3, ny shr 3, nz shr 3)] ?: continue; val j = (nz and 7 shl 6) or (ny and 7 shl 3) or (nx and 7); if (o.w[j] < sure || (o.d[j] < 0) == inside) continue
                    val q0 = corner(x, y, z); val q1 = when (a) { 0 -> corner(x, y - 1, z); 1 -> corner(x, y, z - 1); else -> corner(x - 1, y, z) }; val q2 = when (a) { 0 -> corner(x, y - 1, z - 1); 1 -> corner(x - 1, y, z - 1); else -> corner(x - 1, y - 1, z) }; val q3 = when (a) { 0 -> corner(x, y, z - 1); 1 -> corner(x - 1, y, z); else -> corner(x, y - 1, z) }
                    if (q0 < 0 || q1 < 0 || q2 < 0 || q3 < 0) continue
                    if (!inside) { tris.add(q0); tris.add(q2); tris.add(q1); tris.add(q0); tris.add(q3); tris.add(q2) } else { tris.add(q0); tris.add(q1); tris.add(q2); tris.add(q0); tris.add(q2); tris.add(q3) } } } }
        return tidy(xyz.done(), nrm.done(), ink.done(), tris.done(), crumb) }

    /** Leaves out crumbs, evens out the last of the noise without shrinking anything, and gives corners nobody saw in colour that of their neighbours. */
    private fun tidy(xyz: FloatArray, nrm: FloatArray, ink: IntArray, tris: IntArray, crumb: Int): Mesh { val n = xyz.size / 3; val up = IntArray(n) { it }; fun root(a: Int): Int { var x = a; while (up[x] != x) { up[x] = up[up[x]]; x = up[x] }; return x }
        for (t in tris.indices step 3) { val a = root(tris[t]); val b = root(tris[t + 1]); if (a != b) up[a] = b; val c = root(tris[t + 2]); val e = root(tris[t]); if (c != e) up[c] = e }
        val many = IntArray(n); for (i in 0 until n) many[root(i)]++
        val sum = FloatArray(n * 3); val cnt = IntArray(n); for (pass in 0 until 4) { sum.fill(0f); cnt.fill(0); for (t in tris.indices) { val a = tris[t]; val b = tris[if (t % 3 == 2) t - 2 else t + 1]; for (q in 0..2) { sum[a * 3 + q] += xyz[b * 3 + q]; sum[b * 3 + q] += xyz[a * 3 + q] }; cnt[a]++; cnt[b]++ }
            val s = if (pass % 2 == 0) 0.55f else -0.57f; for (i in 0 until n) if (cnt[i] > 0) for (q in 0..2) xyz[i * 3 + q] += s * (sum[i * 3 + q] / cnt[i] - xyz[i * 3 + q]) }
        for (pass in 0 until 6) { var left = 0; for (t in tris.indices) { val a = tris[t]; val b = tris[if (t % 3 == 2) t - 2 else t + 1]; if (ink[a] < 0 && ink[b] >= 0) ink[a] = ink[b] else if (ink[b] < 0 && ink[a] >= 0) ink[b] = ink[a] else if (ink[a] < 0) left++ }; if (left == 0) break }
        val to = IntArray(n) { -1 }; var m = 0; for (t in tris) if (to[t] < 0 && many[root(t)] >= crumb) to[t] = m++
        val x2 = FloatArray(m * 3); val n2 = FloatArray(m * 3); val c2 = IntArray(m); for (i in 0 until n) { val j = to[i]; if (j < 0) continue; for (q in 0..2) { x2[j * 3 + q] = xyz[i * 3 + q] }; val l = sqrt(nrm[i * 3] * nrm[i * 3] + nrm[i * 3 + 1] * nrm[i * 3 + 1] + nrm[i * 3 + 2] * nrm[i * 3 + 2]).coerceAtLeast(1e-6f); for (q in 0..2) n2[j * 3 + q] = nrm[i * 3 + q] / l; c2[j] = if (ink[i] < 0) 0x8A93A6 else ink[i] }
        val t2 = Ints()
        // Where little was seen the last noise can fold a triangle over; it is turned to face the way its surface does, or it would be a pinhole.
        for (t in tris.indices step 3) { val i = to[tris[t]]; val j = to[tris[t + 1]]; val k = to[tris[t + 2]]; if (i < 0) continue; fun e(p: Int, q: Int) = x2[p * 3 + q] - x2[i * 3 + q]
            fun n(q: Int) = n2[i * 3 + q] + n2[j * 3 + q] + n2[k * 3 + q]
            val face = (e(j, 1) * e(k, 2) - e(j, 2) * e(k, 1)) * n(0) + (e(j, 2) * e(k, 0) - e(j, 0) * e(k, 2)) * n(1) + (e(j, 0) * e(k, 1) - e(j, 1) * e(k, 0)) * n(2); t2.add(i); t2.add(if (face < 0) k else j); t2.add(if (face < 0) j else k) }
        return Mesh(x2, n2, c2, t2.done()) }

    fun write(out: OutputStream) = DataOutputStream(out).run { writeInt(MAGIC); writeFloat(cube); val l = blocks.filter { (_, b) -> b.w.any { it > 0.3f } }; writeInt(l.size); val row = ByteArray(N3 * 6)
        for ((k, b) in l) { writeLong(k); for (i in 0 until N3) { val seen = b.w[i] > 0.3f; row[i] = if (seen) (b.d[i] / 258).toByte() else 127; row[N3 + i] = if (seen) (b.w[i] * 4).toInt().coerceIn(1, 255).toByte() else 0; val ink = seen && b.cw[i] > 0f; row[2 * N3 + i] = if (ink) (b.c[i] shr 16).toByte() else 0; row[3 * N3 + i] = if (ink) (b.c[i] shr 8).toByte() else 0; row[4 * N3 + i] = if (ink) b.c[i].toByte() else 0; row[5 * N3 + i] = if (ink) (b.cw[i] * 16).toInt().coerceIn(1, 255).toByte() else 0 }; write(row) }; flush() }

    companion object { private const val N = 8; private const val N3 = 512; private const val MOST = 40f; /** About 250 square metres of walls, floor and furniture; more would not fit in memory. */ const val FULL = 9_000; private const val MOST_INK = 6f; private const val MAGIC = 0x55535246; private const val OFF = 1 shl 20; private const val MASK = (1L shl 21) - 1
        private fun key(x: Int, y: Int, z: Int) = ((x + OFF).toLong() shl 42) or ((y + OFF).toLong() shl 21) or (z + OFF).toLong()
        private fun ux(k: Long) = (k shr 42 and MASK).toInt() - OFF; private fun uy(k: Long) = (k shr 21 and MASK).toInt() - OFF; private fun uz(k: Long) = (k and MASK).toInt() - OFF
        private val EDGES = intArrayOf(0x01, 0x23, 0x45, 0x67, 0x02, 0x13, 0x46, 0x57, 0x04, 0x15, 0x26, 0x37)
        fun read(input: InputStream): Surface? { val i = DataInputStream(input); if (i.readInt() != MAGIC) return null; val s = Surface(i.readFloat().takeIf { it in 0.01f..0.3f } ?: return null); val n = i.readInt(); if (n !in 0..200_000) return null; val row = ByteArray(N3 * 6)
            repeat(n) { val k = i.readLong(); i.readFully(row); val b = Block(); for (q in 0 until N3) { fun at(p: Int) = row[p * N3 + q].toInt() and 255
                b.d[q] = (row[q] * 258).toShort(); b.w[q] = at(1) / 4f; b.c[q] = at(2) shl 16 or (at(3) shl 8) or at(4); b.cw[q] = at(5) / 16f }; s.blocks[k] = b }; return s } }
}
private class Floats { var a = FloatArray(4096); var n = 0; fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }; fun done() = a.copyOf(n) }
private class Ints { var a = IntArray(4096); var n = 0; fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }; fun done() = a.copyOf(n) }
