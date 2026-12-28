package app.ultimate.room

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Two or more phones that watch the same person from different sides, as the outside cameras of a VR set do. Each phone finds the
 * joints in its own picture and shares only those. Pure, so it is tested with made-up cameras and people.
 *
 * A camera's axes: x right, y down, z away from it. Level axes, once gravity has taken out the tilt: x right, y up, z ahead.
 * The room has the level axes of the first phone, with the first phone at the origin. Metres.
 */
data class V3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)
    fun unit() = length.let { if (it < 1e-9) V3(0.0, 0.0, 1.0) else this * (1 / it) }
    companion object { val ZERO = V3(0.0, 0.0, 0.0) }
}

/** One joint in one picture: the way to it ([a] right and [b] down for each metre ahead), how surely it is seen, and where it is from the hips as the model guesses it, in the camera's axes. */
data class EyeJoint(val a: Double, val b: Double, val seen: Double, val body: V3)

/** What one phone saw at one moment. [up] is the way up in the camera's axes. */
class EyeLook(val at: Long, val up: V3, val joints: List<EyeJoint>) {
    private val ahead = V3(0.0, 0.0, 1.0).let { (it - up * (it dot up)).unit() }
    private val right = (up * -1.0).cross(ahead)
    /** From the camera's axes to level ones. */
    fun level(p: V3) = V3(p dot right, p dot up, p dot ahead)
    /** The way to joint [i], level. */
    fun way(i: Int) = joints[i].let { level(V3(it.a, it.b, 1.0)).unit() }

    /** How far the hips are from this camera: the one place where the guessed body lines up with the picture. Null when too little is seen. */
    val hips: V3? by lazy {
        // For each joint (X + t) = a (Z + t.z) and (Y + t) = b (Z + t.z), solved together by least squares.
        val m = Array(3) { DoubleArray(4) }; var n = 0
        for (j in joints) { if (j.seen < SEEN) continue; n++; val w = j.seen
            for ((row, v) in listOf(doubleArrayOf(1.0, 0.0, -j.a) to (j.a * j.body.z - j.body.x), doubleArrayOf(0.0, 1.0, -j.b) to (j.b * j.body.z - j.body.y))) for (r in 0..2) { for (c in 0..2) m[r][c] += w * row[r] * row[c]; m[r][3] += w * row[r] * v } }
        if (n < 6) null else solve(m)?.let { V3(it[0], it[1], it[2]) }?.takeIf { it.z in 0.4..12.0 }?.let(::level)
    }
    /** Joint [i] from this camera alone, level: good sideways, a guess in depth. */
    fun alone(i: Int): V3? = hips?.let { it + level(joints[i].body) }

    companion object { const val SEEN = 0.55 }
}

/** Where a phone stands in the room: which way it looks and where it is. Its tilt is known from gravity at every moment. */
data class EyePlace(val turn: Double, val at: V3) {
    private val c = cos(turn); private val s = sin(turn)
    fun way(p: V3) = V3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z)
    fun toRoom(p: V3) = way(p) + at
    companion object { val FIRST = EyePlace(0.0, V3.ZERO) }
}

/** The answer to "where do the two phones stand": [miss] is how far apart the two views of a joint are, in degrees; [offset] what to add to the second phone's clock. */
data class EyeFit(val place: EyePlace, val offset: Long, val miss: Double, val pairs: Int) { val good get() = pairs >= 40 && miss < 1.6 }

object RoomFit {
    /**
     * Where the second phone stands, from the same walk seen by both. First the walk itself: the hips' path in one is the hips' path in
     * the other, turned and moved. Then every joint: the two ways to it have to meet. Null when you haven't moved about enough.
     */
    fun solve(one: List<EyeLook>, two: List<EyeLook>): EyeFit? {
        // The phones' clocks can be a little apart. The true shift is where the two walks agree best.
        val rough = (-400L..400L step 80).mapNotNull { rough(pairs(one, two, it), it) }.minByOrNull { it.miss } ?: return null
        val close = (rough.offset - 60..rough.offset + 60 step 20).mapNotNull { rough(pairs(one, two, it), it) }.minByOrNull { it.miss } ?: rough
        return listOf(-40L, -20L, 0L, 20L, 40L).map { fine(pairs(one, two, close.offset + it), close.copy(offset = close.offset + it)) }.minByOrNull { it.miss }
    }

    /** Looks at the same moment, thinned out so a long wait in one spot doesn't outweigh the walk. */
    fun pairs(one: List<EyeLook>, two: List<EyeLook>, offset: Long): List<Pair<EyeLook, EyeLook>> {
        if (two.size < 2) return emptyList(); val out = ArrayList<Pair<EyeLook, EyeLook>>(); var k = 0; var last = V3(99.0, 0.0, 0.0); var lastAt = 0L
        for (a in one) { val t = a.at - offset; while (k + 1 < two.size && two[k + 1].at <= t) k++; val b = two[k]; val c = two.getOrNull(k + 1) ?: continue
            if (b.at > t || c.at - b.at > 250 || a.joints.size != b.joints.size || b.joints.size != c.joints.size) continue
            val h = a.hips ?: continue; if ((h - last).length < 0.05 && a.at - lastAt < 700) continue; last = h; lastAt = a.at
            out += a to between(b, c, (t - b.at) / (c.at - b.at).toDouble().coerceAtLeast(1.0)) }
        return out
    }
    private fun between(b: EyeLook, c: EyeLook, f: Double) = EyeLook(b.at, (b.up * (1 - f) + c.up * f).unit(), b.joints.zip(c.joints) { p, q -> EyeJoint(p.a + (q.a - p.a) * f, p.b + (q.b - p.b) * f, minOf(p.seen, q.seen), p.body + (q.body - p.body) * f) })

    private fun rough(pairs: List<Pair<EyeLook, EyeLook>>, offset: Long): EyeFit? {
        var pts = pairs.mapNotNull { (a, b) -> (a.hips ?: return@mapNotNull null) to (b.hips ?: return@mapNotNull null) }; if (pts.size < 25) return null
        var fit: EyePlace? = null
        repeat(3) { val n = pts.size.toDouble(); val ma = pts.fold(V3.ZERO) { s, p -> s + p.first } * (1 / n); val mb = pts.fold(V3.ZERO) { s, p -> s + p.second } * (1 / n)
            var cc = 0.0; var ss = 0.0; var sx = 0.0; var sz = 0.0; var xz = 0.0
            for ((p, q) in pts) { val a = p - ma; val b = q - mb; cc += b.x * a.x + b.z * a.z; ss += b.z * a.x - b.x * a.z; sx += a.x * a.x; sz += a.z * a.z; xz += a.x * a.z }
            // Walking one straight line leaves two answers. It takes some width both ways.
            val narrow = ((sx + sz) / 2 - sqrt((sx - sz) * (sx - sz) / 4 + xz * xz)) / n; if (sqrt(narrow.coerceAtLeast(0.0)) < 0.18) return null
            val turned = EyePlace(kotlin.math.atan2(ss, cc), V3.ZERO); val f = turned.copy(at = ma - turned.way(mb)); fit = f
            val miss = pts.map { (p, q) -> (f.toRoom(q) - p).length }; val cut = miss.sorted()[(miss.size * 0.8).toInt()]; pts = pts.filterIndexed { i, _ -> miss[i] <= cut } }
        val f = fit!!; return EyeFit(f, offset, pts.map { (p, q) -> (f.toRoom(q) - p).length }.sorted().let { it[it.size / 2] }, pts.size)
    }

    /** Turns and moves the second phone until the two ways to every joint meet. How far apart the phones are comes from the walk: rays alone can't tell. */
    private fun fine(pairs: List<Pair<EyeLook, EyeLook>>, start: EyeFit): EyeFit {
        val rays = ArrayList<Pair<V3, V3>>(); val step = (pairs.size / 160).coerceAtLeast(1)
        for ((k, p) in pairs.withIndex()) if (k % step == 0) for (i in p.first.joints.indices) if (p.first.joints[i].seen > EyeLook.SEEN && p.second.joints[i].seen > EyeLook.SEEN) rays += p.first.way(i) to p.second.way(i)
        if (rays.size < 60) return start.copy(miss = 99.0)
        val far = start.place.at.length.coerceAtLeast(0.3); var x = doubleArrayOf(start.place.turn, start.place.at.x, start.place.at.y, start.place.at.z)
        fun place(v: DoubleArray) = EyePlace(v[0], V3(v[1], v[2], v[3]))
        fun off(v: DoubleArray): DoubleArray { val p = place(v); return DoubleArray(rays.size) { apart(V3.ZERO, rays[it].first, p.at, p.way(rays[it].second)) } }
        fun held(v: DoubleArray) = (V3(v[1], v[2], v[3]).length - far) * 30
        var damp = 1e-3; var now = off(x)
        fun cost(r: DoubleArray, v: DoubleArray) = r.sumOf { val a = abs(it); if (a < SOFT) a * a / 2 else SOFT * (a - SOFT / 2) } + held(v).let { it * it / 2 }
        var best = cost(now, x)
        repeat(25) { val m = Array(4) { DoubleArray(5) }; val h = 1e-5; val grads = Array(4) { g -> val y = x.clone(); y[g] += h; off(y) }; val hg = DoubleArray(4) { g -> val y = x.clone(); y[g] += h; (held(y) - held(x)) / h }
            for (i in now.indices) { val w = if (abs(now[i]) < SOFT) 1.0 else SOFT / abs(now[i]); for (r in 0..3) { val dr = (grads[r][i] - now[i]) / h; for (c in 0..3) m[r][c] += w * dr * (grads[c][i] - now[i]) / h; m[r][4] -= w * dr * now[i] } }
            for (r in 0..3) { for (c in 0..3) m[r][c] += hg[r] * hg[c]; m[r][4] -= hg[r] * held(x); m[r][r] *= 1 + damp }
            val d = solve(m) ?: return@repeat; val y = DoubleArray(4) { x[it] + d[it] }; val r = off(y); val c = cost(r, y)
            if (c < best) { x = y; now = r; best = c; damp = (damp / 4).coerceAtLeast(1e-9) } else damp *= 6 }
        return start.copy(place = place(x), miss = now.map { abs(it) }.sorted().let { it[it.size / 2] } , pairs = pairs.size)
    }
    private const val SOFT = 1.2

    /** How far, in degrees as the first phone sees it, two ways miss each other. */
    private fun apart(p: V3, d: V3, q: V3, e: V3): Double { val m = meet(listOf(Triple(p, d, 1.0), Triple(q, e, 1.0))) ?: return 6.0
        val u = (m - p).unit(); val v = (m - q).unit(); if ((m - p) dot d < 0 || (m - q) dot e < 0) return 12.0
        return Math.toDegrees(acos((u dot d).coerceIn(-1.0, 1.0)) + acos((v dot e).coerceIn(-1.0, 1.0))) * (if ((q - p).cross(d) dot e >= 0) 1 else -1) }

    /** The point nearest to all ways, each from a place, along a direction, with a weight. Null when they run side by side. */
    fun meet(ways: List<Triple<V3, V3, Double>>): V3? { val m = Array(3) { DoubleArray(4) }
        for ((p, d, w) in ways) { val dv = doubleArrayOf(d.x, d.y, d.z); val pv = doubleArrayOf(p.x, p.y, p.z); for (r in 0..2) for (c in 0..2) { val k = w * ((if (r == c) 1.0 else 0.0) - dv[r] * dv[c]); m[r][c] += k; m[r][3] += k * pv[c] } }
        return solve(m, 1e-4)?.let { V3(it[0], it[1], it[2]) } }
}

/** One body in the room, from every phone that sees it now. */
class RoomBody(val at: Long, val joints: List<V3?>, /** How many joints two phones agreed on. */ val shared: Int, /** How far apart the views were, in degrees, in the middle. */ val miss: Double)

object RoomMeet {
    /** Joints two phones see are met in space. A joint only one sees comes from that one's guess, moved so its body fits the met one. */
    fun body(at: Long, looks: List<Pair<EyePlace, EyeLook>>): RoomBody? {
        val n = looks.minOfOrNull { it.second.joints.size } ?: return null; val met = arrayOfNulls<V3>(n); val miss = ArrayList<Double>()
        for (i in 0 until n) { val by = looks.filter { it.second.joints[i].seen > EyeLook.SEEN }; if (by.size < 2) continue
            val ways = by.map { (p, l) -> Triple(p.at, p.way(l.way(i)), l.joints[i].seen) }; val widest = ways.flatMap { a -> ways.map { b -> a.second dot b.second } }.min(); if (widest > cos(Math.toRadians(8.0))) continue
            val m = RoomFit.meet(ways) ?: continue; val off = ways.maxOf { (p, d, _) -> Math.toDegrees(acos(((m - p).unit() dot d).coerceIn(-1.0, 1.0))) }; miss += off; if (off < 4) met[i] = m }
        val shared = met.count { it != null }
        for (i in 0 until n) if (met[i] == null) { val (p, l) = looks.filter { it.second.joints[i].seen > EyeLook.SEEN }.maxByOrNull { it.second.joints[i].seen } ?: continue; val guess = l.alone(i)?.let(p::toRoom) ?: continue
            val shift = (0 until n).mapNotNull { k -> val m = met[k] ?: return@mapNotNull null; if (k >= i && shared == 0) null else l.alone(k)?.let { m - p.toRoom(it) } }
            met[i] = if (shared >= 4 && shift.size >= 4) guess + shift.fold(V3.ZERO) { a, b -> a + b } * (1.0 / shift.size) else guess }
        if (met.count { it != null } < 6) return null
        return RoomBody(at, met.toList(), shared, if (miss.isEmpty()) 0.0 else miss.sorted()[miss.size / 2])
    }
}

/** Notices that a phone was moved: the views stop meeting, and stay that way. One bad moment is nothing. */
class EyeDrift(fit: Double) {
    private val limit = maxOf(1.2, fit * 2.5); private var usual = 0.0; private var seen = 0
    fun update(b: RoomBody): Boolean { if (b.shared < 6 && b.miss == 0.0) return false; seen++; usual += (b.miss - usual) * 0.04; return seen > 40 && usual > limit }
}

/** A place in the air that does something when a hand rests in it. */
data class AirSpot(val id: String, val name: String, val at: V3, val action: String, val wide: Double = 0.16)

/** Hands that come to rest in a spot, once each time: the hand has to leave before it counts again. */
class SpotTouch(private val rest: Long = 450) {
    private var inside: String? = null; private var since = 0L; private var done = false
    /** How far along the resting is, 0 to 1, for the picture. */ var filling = 0f; private set
    val near get() = inside
    fun update(hands: List<V3>, spots: List<AirSpot>, now: Long): AirSpot? {
        // A little wider to leave than to enter, so a hand at the rim doesn't flicker.
        val s = spots.minByOrNull { s -> hands.minOfOrNull { (it - s.at).length } ?: 99.0 }?.takeIf { s -> hands.any { (it - s.at).length < s.wide * (if (s.id == inside) 1.35 else 1.0) } }
        if (s?.id != inside) { inside = s?.id; since = now; done = false }
        filling = if (s == null || done) 0f else ((now - since) / rest.toFloat()).coerceIn(0f, 1f)
        if (s == null || done || now - since < rest) return null
        done = true; return s
    }
}

/** Which phone you point at: along the line from your eyes over your hand, with the arm stretched out. */
class PointAt(private val hold: Long = 600) {
    private var on: String? = null; private var since = 0L
    /** The phone pointed at long enough, until you point elsewhere. */ var chosen: String? = null; private set
    fun update(eyes: V3?, shoulder: V3?, hand: V3?, phones: Map<String, V3>, now: Long): String? {
        val best = if (eyes == null || shoulder == null || hand == null || (hand - shoulder).length < 0.42 || (shoulder - hand).unit().y > 0.8) null else { val d = (hand - eyes).unit()
            phones.map { (id, p) -> id to Math.toDegrees(acos((d dot (p - eyes).unit()).coerceIn(-1.0, 1.0))) }.sortedBy { it.second }.let { l -> l.firstOrNull()?.takeIf { it.second < (if (it.first == on) 16 else 12) && (l.size < 2 || l[1].second - it.second > 4) }?.first } }
        if (best != on) { on = best; since = now }
        if (best != null && now - since >= hold && best != chosen) { chosen = best; return best }
        if (best == null && now - since > 4_000) chosen = null
        return null
    }
}

/** Solves a small set of equations, each row with its answer last. Null when there is no single answer. */
internal fun solve(m: Array<DoubleArray>, least: Double = 1e-10): DoubleArray? { val n = m.size; val a = Array(n) { m[it].clone() }
    for (c in 0 until n) { val p = (c until n).maxByOrNull { abs(a[it][c]) }!!; if (abs(a[p][c]) < least) return null; val t = a[c]; a[c] = a[p]; a[p] = t
        for (r in 0 until n) if (r != c) { val f = a[r][c] / a[c][c]; for (k in c..n) a[r][k] -= f * a[c][k] } }
    return DoubleArray(n) { a[it][n] / a[it][it] } }
