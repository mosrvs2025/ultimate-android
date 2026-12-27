package app.ultimate.room

import app.ultimate.find.FindWire
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where a thing is from where you stand: [right] degrees to the right of where the phone looks (negative is left), [away] metres over the floor, [up] metres above the phone. Pure, like all of this file. */
data class Aim(val right: Float, val away: Float, val up: Float) {
    val steps get() = (away / 0.7f).roundToInt().coerceAtLeast(1)
    val here get() = away < 0.75f
    val way get() = when { here -> FindWire.Way.Here; abs(right) <= 20 -> FindWire.Way.Ahead; abs(right) >= 135 -> FindWire.Way.Behind; right > 0 -> FindWire.Way.Right; else -> FindWire.Way.Left }

    fun words(): String = when {
        here -> "It's right here" + when { up < -0.75f -> ", down low"; up > 0.35f -> ", up high"; else -> "" }
        way == FindWire.Way.Ahead -> "Straight ahead"
        way == FindWire.Way.Behind -> "Behind you"
        else -> (if (abs(right) < 55) "A little to the " else "To your ") + if (right > 0) "right" else "left"
    }
    fun far(): String? = if (here) null else if (steps == 1) "One step" else "About $steps steps"
}

object Guide {
    /** From the camera's view matrix (as ARCore gives it, upright with the screen) to where [to] is. */
    fun aim(view: FloatArray, to: P3): Aim {
        val at = eye(view)
        // Which way you face, over the floor. Aimed steeply down or up, the top of the screen says it better than the lens.
        val lookY = -view[6]; var hx = -view[2]; var hz = -view[10]
        if (abs(lookY) > 0.8f) { val s = if (lookY < 0) 1f else -1f; hx = view[1] * s; hz = view[9] * s }
        val dx = to.x - at.x; val dz = to.z - at.z
        val ahead = dx * hx + dz * hz; val right = dx * -hz + dz * hx
        return Aim(Math.toDegrees(atan2(right, ahead).toDouble()).toFloat(), hypot(dx, dz), to.y - at.y)
    }
    /** Where the phone is, out of its view matrix. */
    fun eye(v: FloatArray) = P3(-(v[0] * v[12] + v[1] * v[13] + v[2] * v[14]), -(v[4] * v[12] + v[5] * v[13] + v[6] * v[14]), -(v[8] * v[12] + v[9] * v[13] + v[10] * v[14]))

    /** The spot to walk to next: about a metre along [way], or the thing itself once that is near. */
    fun next(way: List<P3>, at: P3, thing: P3): P3 = if (hypot(thing.x - at.x, thing.z - at.z) < 1.3f) thing
        else way.dropWhile { hypot(it.x - at.x, it.z - at.z) < 0.9f }.firstOrNull() ?: thing
}

/** A way round the furniture, over a floor plan made from the room's solid points. */
class Floor(points: List<P3>, private val floorY: Float) {
    private val solid = HashMap<Long, Int>()
    init { for (p in points) if (p.y - floorY in 0.15f..1.7f) solid.merge(key(cell(p.x), cell(p.z)), 1, Int::plus) }
    private fun cell(v: Float) = Math.floor((v / CELL).toDouble()).toInt()
    private fun key(x: Int, z: Int) = (x.toLong() shl 32) xor (z.toLong() and 0xffffffffL)
    private fun hard(x: Int, z: Int) = (solid[key(x, z)] ?: 0) >= 2
    /** A person is wider than a cell, so the cells beside something solid don't count as free either. */
    private fun free(x: Int, z: Int): Boolean { for (i in -1..1) for (j in -1..1) if (hard(x + i, z + j)) return false; return true }

    /**
     * From [from] to as near [to] as the furniture lets you, as spots on the floor. Empty when there is no way that isn't blocked: the scan may
     * have missed a gap, so then nothing is claimed about the way and only the direction is given.
     */
    fun way(from: P3, to: P3): List<P3> {
        val sx = cell(from.x); val sz = cell(from.z); val gx = cell(to.x); val gz = cell(to.z)
        fun left(x: Int, z: Int) = hypot((x - gx).toFloat(), (z - gz).toFloat())
        val cost = HashMap<Long, Float>(); val back = HashMap<Long, Long>(); val done = HashSet<Long>()
        val q = PriorityQueue<Triple<Float, Int, Int>>(compareBy { it.first })
        cost[key(sx, sz)] = 0f; q += Triple(left(sx, sz), sx, sz)
        var end: Pair<Int, Int>? = null; var tried = 0
        while (q.isNotEmpty() && tried++ < 20_000) {
            val (_, x, z) = q.poll()!!; val k = key(x, z); if (!done.add(k)) continue
            if (left(x, z) * CELL <= REACH) { end = x to z; break }
            for (i in -1..1) for (j in -1..1) { if (i == 0 && j == 0) continue
                val nx = x + i; val nz = z + j
                // Right where you stand counts as free: you are there, whatever the scan thinks.
                if (hypot((nx - sx).toFloat(), (nz - sz).toFloat()) > 3 && !free(nx, nz)) continue
                if (abs(nx - sx) > SPAN || abs(nz - sz) > SPAN) continue
                val c = cost.getValue(k) + if (i != 0 && j != 0) 1.414f else 1f; val nk = key(nx, nz)
                if (c < (cost[nk] ?: Float.MAX_VALUE)) { cost[nk] = c; back[nk] = k; q += Triple(c + left(nx, nz), nx, nz) }
            }
        }
        var e = end?.let { key(it.first, it.second) } ?: return emptyList()
        val out = ArrayList<P3>(); while (true) { out += P3(((e shr 32).toInt() + 0.5f) * CELL, floorY, (e.toInt() + 0.5f) * CELL); e = back[e] ?: break }
        return out.reversed()
    }
    companion object { const val CELL = 0.15f; private const val SPAN = 130; /** How near counts as there: things stand on and in furniture. */ private const val REACH = 0.95f }
}

/** A short "ping" that comes from where the thing is: later and softer in the far ear, duller from behind, and with the echo of the room's own walls when they are known. */
object Ping {
    const val RATE = 44_100
    /** How long until the next one: hurried when you are close. */
    fun every(away: Float): Long = (180 + 320 * (away.coerceIn(0.3f, 4.5f) - 0.3f)).toLong()

    /** One bounce: where it seems to come from and how much farther it went. */
    data class Bounce(val right: Float, val extra: Float, val away: Float)
    /** The first bounce off each wall: the thing, mirrored in it. All in the room's own coordinates; [face] is the way you look, in degrees like [Aim]. */
    fun bounces(at: P3, thing: P3, s: RoomStats, right: (P3) -> Float): List<Bounce> {
        val a = Math.toRadians(s.headingDeg.toDouble()); val c = cos(a).toFloat(); val n = sin(a).toFloat(); val direct = hypot(thing.x - at.x, thing.z - at.z)
        val u = thing.x * c + thing.z * n; val v = -thing.x * n + thing.z * c
        return s.walls.take(6).map { w -> val mu = if (w.axis == 0) 2 * w.pos - u else u; val mv = if (w.axis == 0) v else 2 * w.pos - v
            val m = P3(mu * c - mv * n, thing.y, mu * n + mv * c); val far = hypot(m.x - at.x, m.z - at.z); Bounce(right(m), (far - direct).coerceAtLeast(0f), far) }.filter { it.extra in 0.3f..14f }
    }

    /** Left and right samples in turn. Higher when the thing is higher than the phone. */
    fun render(aim: Aim, echoes: List<Bounce> = emptyList(), volume: Float = 0.6f): ShortArray {
        val n = RATE * 26 / 100; val l = FloatArray(n); val r = FloatArray(n)
        val hz = 760f * Math.pow(2.0, (aim.up.coerceIn(-1.5f, 1.5f) / 3f).toDouble()).toFloat()
        fun add(right: Float, delay: Float, gain: Float) {
            val s = sin(Math.toRadians(right.toDouble())).toFloat(); val behind = abs(right) > 100
            for (ear in 0..1) {
                val side = if (ear == 0) -s else s                                    // +1 is the ear facing it
                val late = ((delay + (1 - side) * 0.00033f) * RATE).toInt()           // about two thirds of a millisecond across a head
                val g = gain * (0.30f + 0.70f * (0.5f + side / 2)); val out = if (ear == 0) l else r; var low = 0f; val soft = if (behind) 0.18f else if (side < -0.3f) 0.45f else 1f
                for (i in 0 until n - late) { val t = i.toFloat() / RATE; if (t > 0.16f) break
                    val env = (1 - exp(-t * 900)) * exp(-t * 26); val x = env * (sin(2 * PI * hz * t).toFloat() + 0.35f * sin(2 * PI * hz * 2.76 * t).toFloat() * exp(-t * 40))
                    low += soft * (x - low); out[i + late] += g * low }
            }
        }
        add(aim.right, 0f, 1f)
        for (e in echoes) add(e.right, e.extra / 343f, 0.42f * (aim.away + 1) / (e.away + 1))
        return ShortArray(n * 2) { i -> ((if (i % 2 == 0) l[i / 2] else r[i / 2]) * volume * 22_000).coerceIn(-32_000f, 32_000f).toInt().toShort() }
    }
    /** How loud one ear is, for the tests. */
    internal fun loud(s: ShortArray, ear: Int): Float { var t = 0.0; for (i in ear until s.size step 2) t += s[i].toDouble() * s[i]; return sqrt(t / (s.size / 2)).toFloat() }
}
