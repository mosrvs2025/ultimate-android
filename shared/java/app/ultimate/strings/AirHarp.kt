package app.ultimate.strings

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.pow

/** A place in the picture. Down goes from 0 to 1; across uses the same measure, so a length is a length whichever way it points. */
data class Spot(val x: Float, val y: Float) { fun to(o: Spot) = hypot(x - o.x, y - o.y); fun mix(o: Spot, f: Float) = Spot(x + (o.x - x) * f, y + (o.y - y) * f) }

/** Which notes a string may have. */
enum class Notes(val label: String, private val allowed: Set<Int>?) {
    Fits("Always fits", setOf(0, 2, 4, 7, 9)), Major("Major", setOf(0, 2, 4, 5, 7, 9, 11)), Every("Every note", (0..11).toSet()), Free("Glide", null);
    fun near(hz: Float): Float { val set = allowed ?: return hz; val m = 69 + 12 * log2(hz / 440f); val mid = Math.round(m)
        val n = (mid - 6..mid + 6).filter { ((it % 12) + 12) % 12 in set }.minBy { abs(it - m) }; return 440f * 2f.pow((n - 69) / 12f) }
}

/** One string, from [a] to [b]. */
class AirString(val id: Int, a: Spot, b: Spot, hz: Float) { var a = a; internal set; var b = b; internal set; var hz = hz; internal set
    /** Still between two fingers that make it. */ var making = false; internal set
    val length get() = a.to(b) }

/** A string was struck: how hard (0..1), where along it (0..1), and from which side. A [soft] one only lets you hear a new note. */
data class Pluck(val id: Int, val hz: Float, val power: Float, val along: Float, val side: Float, val x: Float, val soft: Boolean = false)

/**
 * Strings in the air. Pinch with both hands and pull apart to make one, cross it with a fast finger to play it, pinch an end to move it,
 * push the ends together to take it away. As with a real string, half the length is an octave higher.
 *
 * Takes hands as 21 points each (MediaPipe's order), already mirrored the way you see yourself. Pure.
 */
class AirHarp(notes: Notes = Notes.Fits) {
    var notes = notes; set(v) { field = v; strings.forEach { it.hz = pitch(it.length) } }
    private val all = ArrayList<AirString>(); val strings: List<AirString> get() = all
    private var next = 1; private val struck = HashMap<Int, Long>()

    private class Hand(var at: Long) { var points = emptyList<Spot>(); var tips = emptyList<Spot>(); var palm = Spot(0f, 0f); var pinch = Spot(0f, 0f); var closed = false; var closedAt = 0L; var calm = false
        var string: AirString? = null; var endA = false; var freeAt = 0L }
    private val hands = ArrayList<Hand>()
    /** Where a pinch is seen now, for a mark on the screen, and whether it holds something. */
    val pinches: List<Pair<Spot, Boolean>> get() = hands.filter { it.closed && it.calm }.map { it.pinch to (it.string != null) }
    val full get() = all.size >= MOST

    fun feed(seen: List<List<Spot>>, at: Long): List<Pluck> { val out = ArrayList<Pluck>(); val left = seen.filter { it.size >= 21 }.toMutableList()
        // The tracker doesn't say which hand is which from one picture to the next: the nearest one is the same one.
        val pairs = hands.flatMap { h -> left.map { Triple(h, it, h.palm.to(it[9])) } }.sortedBy { it.third }; val known = HashSet<Hand>()
        for ((h, p, d) in pairs) if (h !in known && left.any { it === p } && d < JUMP) { known += h; left.removeAll { it === p }; move(h, p, at, out) }
        hands.toList().filter { it !in known && at - it.at > LOST }.forEach { letGo(it, out); hands -= it }
        for (p in left) if (hands.size < 2) { val h = Hand(at); hands += h; h.palm = p[9]; h.pinch = p[4].mix(p[8], 0.5f); h.points = p; h.tips = TIPS.map { p[it] } }
        val (x, y) = (hands.getOrNull(0) ?: return out) to (hands.getOrNull(1) ?: return out)
        if (x.ready(at) && y.ready(at) && x.string == null && y.string == null && !full && x.pinch.to(y.pinch) < REACH) {
            val s = AirString(next++, x.pinch, y.pinch, pitch(x.pinch.to(y.pinch))); s.making = true; all += s; x.string = s; x.endA = true; y.string = s; y.endA = false }
        return out }

    private fun Hand.ready(at: Long) = closed && calm && at - closedAt >= STEADY && at - this.at < LOST

    private fun move(h: Hand, p: List<Spot>, at: Long, out: MutableList<Pluck>) {
        val dt = ((at - h.at) / 1000f).coerceAtLeast(0.001f); val size = maxOf(p[0].to(p[9]), p[5].to(p[17]) * 1.3f, 0.02f); val gap = p[4].to(p[8]) / size; val to = p[4].mix(p[8], 0.5f)
        val speed = h.pinch.to(to) / dt
        // A fist brings thumb and finger together as well, but there the fingertip is nearer to the wrist than its own middle joint.
        val curled = p[8].to(p[0]) < p[6].to(p[0]) * 0.92f
        if (h.closed) { if (gap > OPEN || h.string == null && curled) { h.closed = false; h.calm = false; if (h.string != null) { letGo(h, out); h.freeAt = at } } }
        else if (gap < SHUT && !curled) { h.closed = true; h.closedAt = at; h.calm = false }
        // A hand that flicks curls up for a moment too. A pinch that means something comes to rest first.
        if (h.closed && !h.calm) { if (speed > CALM) h.closedAt = at else if (at - h.closedAt >= STEADY) h.calm = true }
        val was = h.tips; val gone = at - h.at; h.pinch = if (h.string == null) to else h.pinch.mix(to, (0.35f + speed * 0.6f).coerceAtMost(1f)); h.palm = p[9]; h.points = p; h.tips = TIPS.map { p[it] }; h.at = at
        if (h.ready(at) && h.string == null) all.filter { s -> hands.none { it.string === s && (it.endA == (h.pinch.to(s.a) < h.pinch.to(s.b))) } }.minByOrNull { minOf(h.pinch.to(it.a), h.pinch.to(it.b)) }
            ?.takeIf { minOf(h.pinch.to(it.a), h.pinch.to(it.b)) < NEAR }?.let { h.string = it; h.endA = h.pinch.to(it.a) < h.pinch.to(it.b) }
        val s = h.string
        if (s != null) { if (h.endA) s.a = h.pinch else s.b = h.pinch; val hz = pitch(s.length); val step = abs(log2(hz / s.hz)) > 0.04f && notes != Notes.Free; s.hz = hz
            if (step && !s.making && at - (struck[s.id] ?: 0) > 700) { struck[s.id] = at; out += Pluck(s.id, hz, 0.22f, 0.5f, 1f, middle(s), soft = true) }; return }
        if (gone > BLINK || at - h.freeAt < 200) return
        for (i in was.indices) cross(was[i], h.tips[i], gone, at, out) }

    /** A finger went from [from] to [to] in [ms]: every string in between sounds. For a finger on the screen as well. */
    fun touch(from: Spot, to: Spot, ms: Long, at: Long): List<Pluck> = ArrayList<Pluck>().also { cross(from, to, ms, at, it, 0f) }

    private fun cross(from: Spot, to: Spot, ms: Long, at: Long, out: MutableList<Pluck>, slowest: Float = SLOW) { val speed = from.to(to) / (ms.coerceAtLeast(1) / 1000f); if (speed < slowest) return
        for (s in all) { if (s.making || at - (struck[s.id] ?: 0) < AGAIN) continue; val u = meet(from, to, s.a, s.b) ?: continue; struck[s.id] = at
            val side = if ((s.b.x - s.a.x) * (to.y - from.y) - (s.b.y - s.a.y) * (to.x - from.x) >= 0) 1f else -1f
            out += Pluck(s.id, s.hz, (0.3f + (speed - slowest) / 9f).coerceIn(0.3f, 1f), u, side, s.a.mix(s.b, u).x) } }

    private fun letGo(h: Hand, out: MutableList<Pluck>) { val s = h.string ?: return; h.string = null; if (hands.any { it.string === s && it !== h } && !s.making) return
        if (s.length < SHORT) { all -= s; hands.forEach { if (it.string === s) it.string = null }; return }
        if (s.making) { s.making = false; hands.forEach { if (it.string === s) it.string = null }; struck[s.id] = h.at; out += Pluck(s.id, s.hz, 0.45f, 0.5f, 1f, middle(s), soft = true) } }

    fun undo() { all.removeLastOrNull()?.let { s -> hands.forEach { if (it.string === s) it.string = null } } }
    fun clear() { all.clear(); hands.forEach { it.string = null } }
    /** No hands any more, the strings stay. */
    fun away() { hands.toList().forEach { letGo(it, ArrayList()) }; hands.clear() }
    /** Five strings like a small harp, so that one free hand is enough. [wide] is the picture's width for a height of 1. */
    fun ready(wide: Float) { clear(); val longest = (wide * 0.8f).coerceAtMost(0.95f); val m = wide / 2
        for (i in 0 until 5) { val l = longest * STEPS[i]; val y = 0.72f - i * 0.12f; add(Spot(m - l / 2, y + 0.02f), Spot(m + l / 2, y - 0.02f)) } }
    /** A string with a note of its own, whatever its length. */
    fun add(a: Spot, b: Spot, hz: Float = pitch(a.to(b))) { if (!full) all += AirString(next++, a, b, hz) }
    fun pitch(length: Float) = notes.near((LOW * LONG / length.coerceAtLeast(0.05f)).coerceIn(82f, 1_760f))
    private fun middle(s: AirString) = (s.a.x + s.b.x) / 2

    companion object { const val MOST = 8; const val SHORT = 0.1f; const val LONG = 0.8f; const val LOW = 146.83f; private val TIPS = intArrayOf(8, 12, 16, 20).toList()
        private val STEPS = floatArrayOf(1f, 0.84f, 0.71f, 0.6f, 0.5f)
        private const val SHUT = 0.34f; private const val OPEN = 0.5f; private const val STEADY = 90L; private const val CALM = 1.1f; private const val NEAR = 0.1f; private const val REACH = 1.2f
        private const val LOST = 260L; private const val BLINK = 140L; private const val JUMP = 0.45f; private const val SLOW = 0.9f; private const val AGAIN = 90L
        /** Where along [a]-[b] the way [p]-[q] goes through it, or null. */
        fun meet(p: Spot, q: Spot, a: Spot, b: Spot): Float? { val rx = q.x - p.x; val ry = q.y - p.y; val sx = b.x - a.x; val sy = b.y - a.y; val d = rx * sy - ry * sx; if (abs(d) < 1e-9f) return null
            val t = ((a.x - p.x) * sy - (a.y - p.y) * sx) / d; val u = ((a.x - p.x) * ry - (a.y - p.y) * rx) / d; return if (t in 0f..1f && u in 0f..1f) u else null } }
}
