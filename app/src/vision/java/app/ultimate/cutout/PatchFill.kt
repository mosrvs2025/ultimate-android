package app.ultimate.cutout

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Paints over [hole] so that what was there is gone. Colors are 0xRRGGBB. What is outside the hole must come back as it was. */
internal interface Filler { /** How much of what is around a thing it wants to see, as a multiple of the thing. */ val view: Float get() = 1.8f;
    /** The picture has to be exactly this many pixels on both sides; 0 when anything up to [most] will do. */
    val side: Int; val most: Int
    fun fill(rgb: IntArray, hole: BooleanArray, w: Int, h: Int): IntArray
}

/**
 * The eraser that is always there: it covers the hole with pieces from elsewhere in the same picture, first roughly on a tiny copy
 * and then finer and finer (PatchMatch by Barnes and others, 2009, with voting by Wexler and others, 2007). Good at grass, walls,
 * sky and asphalt. It can't know what a thing looked like behind something else.
 */
internal object PatchFill : Filler {
    override val side = 0; override val most = 320
    private const val R = 3

    private class Level(val w: Int, val h: Int, val c: FloatArray, val hole: BooleanArray)

    override fun fill(rgb: IntArray, hole: BooleanArray, w: Int, h: Int): IntArray {
        if (hole.none { it }) return rgb.copyOf()
        val levels = ArrayList<Level>()
        levels += Level(w, h, FloatArray(w * h * 3) { i -> (rgb[i / 3] shr (16 - 8 * (i % 3)) and 255).toFloat() }, hole.copyOf())
        while (min(levels.last().w, levels.last().h) >= 32 && (max(levels.last().w, levels.last().h) > 48 || thick(levels.last()) > 6)) levels += half(levels.last())
        // The smallest needs something whole to copy from.
        while (levels.size > 1 && sources(levels.last()).isEmpty()) levels.removeAt(levels.size - 1)
        val dice = Random(7); smooth(levels.last()); if (sources(levels.last()).isEmpty()) return out(levels.first().also { smooth(it) }, rgb, hole)
        var near: IntArray? = null; var before: Level? = null
        for (i in levels.indices.reversed()) { val l = levels[i]; val b = before
            if (b != null) for (y in 0 until l.h) for (x in 0 until l.w) { val p = y * l.w + x; if (l.hole[p]) { val q = min(y / 2, b.h - 1) * b.w + min(x / 2, b.w - 1); for (k in 0..2) l.c[p * 3 + k] = b.c[q * 3 + k] } }
            near = match(l, near, b, if (i == 0) 2 else 4, dice); before = l }
        return out(levels.first(), rgb, hole)
    }

    private fun out(l: Level, rgb: IntArray, hole: BooleanArray) = IntArray(rgb.size) { p -> if (!hole[p]) rgb[p] else (0..2).fold(0) { a, k -> (a shl 8) or (l.c[p * 3 + k] + 0.5f).toInt().coerceIn(0, 255) } }

    /** How many steps it is from the edge to the middle of the hole, about. */
    private fun thick(l: Level): Int { var now = l.hole; var n = 0
        while (n < 7 && now.any { it }) { val was = now; now = BooleanArray(was.size) { p -> val x = p % l.w; val y = p / l.w; was[p] && x > 0 && y > 0 && x < l.w - 1 && y < l.h - 1 && was[p - 1] && was[p + 1] && was[p - l.w] && was[p + l.w] }; n++ }
        return n }

    private fun half(l: Level): Level { val w = l.w / 2; val h = l.h / 2; val c = FloatArray(w * h * 3); val hole = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { var n = 0; val p = y * w + x
            for (dy in 0..1) for (dx in 0..1) { val q = (y * 2 + dy) * l.w + x * 2 + dx; if (!l.hole[q]) { n++; for (k in 0..2) c[p * 3 + k] += l.c[q * 3 + k] } }
            if (n == 0) hole[p] = true else { if (n < 3) hole[p] = true; for (k in 0..2) c[p * 3 + k] /= n } }
        return Level(w, h, c, hole) }

    /** A soft start: from the edge inwards, each the average of what is known around it. */
    private fun smooth(l: Level) { val todo = l.hole.copyOf(); var left = todo.count { it }
        while (left > 0) { val ring = ArrayList<Int>()
            for (p in todo.indices) if (todo[p]) { val x = p % l.w; val y = p / l.w; if ((x > 0 && !todo[p - 1]) || (x < l.w - 1 && !todo[p + 1]) || (y > 0 && !todo[p - l.w]) || (y < l.h - 1 && !todo[p + l.w])) ring += p }
            if (ring.isEmpty()) return
            for (p in ring) { val x = p % l.w; val y = p / l.w; var n = 0; val s = FloatArray(3)
                for (dy in -1..1) for (dx in -1..1) { val a = x + dx; val b = y + dy; if (a in 0 until l.w && b in 0 until l.h) { val q = b * l.w + a; if (!todo[q]) { n++; for (k in 0..2) s[k] += l.c[q * 3 + k] } } }
                for (k in 0..2) l.c[p * 3 + k] = s[k] / max(1, n) }
            for (p in ring) todo[p] = false; left -= ring.size } }

    /** For every pixel: whether a whole patch around it is free of the hole. */
    private fun whole(l: Level): BooleanArray { val sum = IntArray((l.w + 1) * (l.h + 1))
        for (y in 0 until l.h) for (x in 0 until l.w) sum[(y + 1) * (l.w + 1) + x + 1] = (if (l.hole[y * l.w + x]) 1 else 0) + sum[y * (l.w + 1) + x + 1] + sum[(y + 1) * (l.w + 1) + x] - sum[y * (l.w + 1) + x]
        fun at(x: Int, y: Int) = sum[y * (l.w + 1) + x]
        return BooleanArray(l.w * l.h) { p -> val x = p % l.w; val y = p / l.w; x >= R && y >= R && x < l.w - R && y < l.h - R && at(x + R + 1, y + R + 1) - at(x - R, y + R + 1) - at(x + R + 1, y - R) + at(x - R, y - R) == 0 } }
    private fun sources(l: Level): IntArray { val ok = whole(l); return ok.indices.filter { ok[it] }.toIntArray() }

    private fun match(l: Level, was: IntArray?, small: Level?, rounds: Int, dice: Random): IntArray {
        val ok = whole(l); val from = ok.indices.filter { ok[it] }.toIntArray(); val near = IntArray(l.w * l.h) { -1 }; val far = FloatArray(l.w * l.h)
        if (from.isEmpty()) return near
        // Every patch that touches the hole.
        val touch = BooleanArray(l.w * l.h); for (p in l.hole.indices) if (l.hole[p]) { val x = p % l.w; val y = p / l.w; for (b in max(0, y - R)..min(l.h - 1, y + R)) for (a in max(0, x - R)..min(l.w - 1, x + R)) touch[b * l.w + a] = true }
        val todo = touch.indices.filter { touch[it] }.toIntArray()
        fun gap(p: Int, q: Int, best: Float): Float { val px = p % l.w; val py = p / l.w; var d = 0f; var n = 0
            for (dy in -R..R) { val y = py + dy; if (y < 0 || y >= l.h) continue
                for (dx in -R..R) { val x = px + dx; if (x < 0 || x >= l.w) continue; val a = (y * l.w + x) * 3; val b = (q + dy * l.w + dx) * 3; val r = l.c[a] - l.c[b]; val g = l.c[a + 1] - l.c[b + 1]; val u = l.c[a + 2] - l.c[b + 2]; d += r * r + g * g + u * u; n++ }
                if (d > best * 49f) return Float.MAX_VALUE }
            return d / n }
        for (p in todo) { var q = -1
            if (was != null && small != null) { val x = p % l.w; val y = p / l.w; val s = min(y / 2, small.h - 1) * small.w + min(x / 2, small.w - 1); if (was[s] >= 0) { val a = (was[s] % small.w) * 2 + x % 2; val b = (was[s] / small.w) * 2 + y % 2; if (a < l.w && b < l.h && ok[b * l.w + a]) q = b * l.w + a } }
            near[p] = if (q >= 0) q else from[dice.nextInt(from.size)] }
        repeat(rounds) { for (p in todo) far[p] = gap(p, near[p], Float.MAX_VALUE / 100)
            repeat(4) { turn -> val back = turn % 2 == 1; val step = if (back) 1 else -1
                for (n in todo.indices) { val p = todo[if (back) todo.size - 1 - n else n]; val x = p % l.w; val y = p / l.w
                    fun tryIt(q: Int) { if (q >= 0 && q < ok.size && ok[q] && q != near[p]) { val d = gap(p, q, far[p]); if (d < far[p]) { far[p] = d; near[p] = q } } }
                    if (x + step in 0 until l.w && near[p + step] >= 0) tryIt(near[p + step] - step)
                    if (y + step in 0 until l.h && near[p + step * l.w] >= 0) tryIt(near[p + step * l.w] - step * l.w)
                    var reach = max(l.w, l.h)
                    while (reach > 0) { val a = near[p] % l.w + dice.nextInt(-reach, reach + 1); val b = near[p] / l.w + dice.nextInt(-reach, reach + 1); if (a in 0 until l.w && b in 0 until l.h) tryIt(b * l.w + a); reach /= 2 } } }
            // Each pixel of the hole is what the patches over it say, the better ones louder.
            val sum = FloatArray(l.c.size); val loud = FloatArray(l.w * l.h); val typical = todo.map { far[it] }.sorted()[todo.size * 3 / 4].coerceAtLeast(1f)
            for (p in todo) { val v = exp(-far[p] / (2 * 0.3f * typical)).coerceAtLeast(1e-6f); val px = p % l.w; val py = p / l.w
                for (dy in -R..R) for (dx in -R..R) { val x = px + dx; val y = py + dy; if (x < 0 || y < 0 || x >= l.w || y >= l.h) continue; val t = y * l.w + x; if (!l.hole[t]) continue; val s = (near[p] + dy * l.w + dx) * 3; for (k in 0..2) sum[t * 3 + k] += l.c[s + k] * v; loud[t] += v } }
            for (p in l.hole.indices) if (l.hole[p] && loud[p] > 0) for (k in 0..2) l.c[p * 3 + k] = sum[p * 3 + k] / loud[p] }
        return near
    }
}
