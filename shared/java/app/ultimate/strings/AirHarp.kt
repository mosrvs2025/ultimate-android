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
    /** The note [by] steps above [hz], or below. */
    fun step(hz: Float, by: Int): Float { val set = allowed ?: return hz; if (by == 0) return hz; var n = Math.round(69 + 12 * log2(hz / 440f)); var left = abs(by); while (left > 0) { n += if (by > 0) 1 else -1; if (((n % 12) + 12) % 12 in set) left-- }; return 440f * 2f.pow((n - 69) / 12f) }
    /** [n] notes going up from [base]. */
    fun up(base: Float, n: Int): List<Float> { val set = allowed ?: Fits.allowed!!; val first = Math.round(69 + 12 * log2(base / 440f)); return generateSequence(first) { it + 1 }.filter { ((it % 12) + 12) % 12 in set }.take(n).map { 440f * 2f.pow((it - 69) / 12f) }.toList() }
}

/** One string, from [a] to [b]. */
class AirString(val id: Int, a: Spot, b: Spot, hz: Float) { var a = a; internal set; var b = b; internal set; var hz = hz; internal set
    /** How many notes above or below its length it was tuned, so that no two strings are the same. */ internal var shift = 0
    /** Still between two fingers that make it. */ var making = false; internal set
    val length get() = a.to(b) }

/**
 * Something was struck: how hard (0..1), where along it (0..1), and from which side. A [soft] one only lets you hear a new note.
 * [part] is the key or the bar, for a thing with several.
 */
data class Pluck(val id: Int, val hz: Float, val power: Float, val along: Float, val side: Float, val x: Float, val soft: Boolean = false, val shape: Shape = Shape.Line, val part: Int = 0)

/** A finger is on a singing line: the note, how loud, and where on the line. */
data class Sung(val id: Int, val hz: Float, val level: Float, val at: Spot)

/**
 * Instruments in the air. Pinch and draw with one hand: a line is a string, a circle a drum, and so on ([Sketch] says which). Pinch with both hands
 * and pull apart for a string. A fast finger plays what it goes through. Pinch something to move it, with both hands to make it larger or smaller;
 * out of the picture, or with the ends pushed together, it's gone. As with a real string, half the length is an octave higher.
 *
 * Takes hands as 21 points each (MediaPipe's order), already mirrored the way you see yourself. Pure.
 */
class AirHarp(notes: Notes = Notes.Fits) {
    var notes = notes; set(v) { field = v; strings.forEach { it.hz = tune(it) }; made.forEach(::tune) }
    /** The picture's width for a height of 1. When it changes, everything moves along so that it stays in view. */
    var wide = 0.75f; set(v) { if (abs(v - field) > 0.01f) refit(field, v); field = v }
    private var shrunk = 1f
    private fun refit(was: Float, now: Float) { val need = (all.flatMap { listOf(it.a, it.b) } + made.flatMap { it.points }).maxOfOrNull { abs(it.x - was / 2) } ?: 0f; val fits = (now / 2 - 0.02f) / (need).coerceAtLeast(0.01f)
        val k = if (fits < 1) fits else minOf(fits, 1 / shrunk); shrunk = (shrunk * k).coerceAtMost(1f); val fit = { p: Spot -> Spot(now / 2 + (p.x - was / 2) * k, 0.5f + (p.y - 0.5f) * k) }
        all.forEach { it.a = fit(it.a); it.b = fit(it.b); if (k != 1f) it.hz = tune(it) }; made.forEach { it.points = it.points.map(fit); if (k != 1f) tune(it) } }
    private val all = ArrayList<AirString>(); val strings: List<AirString> get() = all
    private val made = ArrayList<AirThing>(); val things: List<AirThing> get() = made
    private var next = 1; private val struck = HashMap<Int, Long>(); private var gone: String? = null
    /** Where a finger is singing now. */ var singing = emptyList<Sung>(); private set
    /** Counts what is on the stage, without a string still being pulled. */ val count get() = all.count { !it.making } + made.size
    /** Goes up when something was made, moved or taken away by hand. */ var changes = 0; private set

    private class Hand(var at: Long) { var points = emptyList<Spot>(); var tips = emptyList<Spot>(); var palm = Spot(0f, 0f); var pinch = Spot(0f, 0f); var closed = false; var closedAt = 0L; var calm = false; var tight = 1f; var gap = 1f; var reach = 1f
        var string: AirString? = null; var endA = false; var thing: AirThing? = null; var whole: AirString? = null; var heldAt = 0L; var heldFrom = Spot(0f, 0f); var freeAt = 0L; var pen: ArrayList<Spot>? = null
        /** Where the pinch has been since it closed: a drawing begins there, not where it was understood. */ val trail = ArrayList<Spot>()
        val busy get() = string != null || thing != null || whole != null
        fun drop() { string = null; thing = null; whole = null; pen = null } }
    private val hands = ArrayList<Hand>()
    /** Where a pinch is seen now, for a mark on the screen, and whether it holds something. */
    val pinches: List<Pair<Spot, Boolean>> get() = hands.filter { it.closed && it.calm && (it.busy || it.pen != null || it.reach < 1.25f) }.map { it.pinch to it.busy }
    /** What is being drawn in the air at this moment. */
    val pens: List<List<Spot>> get() = hands.mapNotNull { it.pen }.filter { it.size > 1 }
    /** The tips of the first fingers of open hands, for a button in the air. */
    val pointers: List<Spot> get() = hands.filter { !it.closed && it.points.size >= 21 && out(it.points, 8) }.map { it.points[8] }
    val full get() = all.size + made.size >= MOST

    fun feed(seen: List<List<Spot>>, at: Long): List<Pluck> { val out = ArrayList<Pluck>()
        // Now and then the same hand is found twice.
        val left = ArrayList<List<Spot>>(); for (p in seen) if (p.size >= 21 && left.none { it[9].to(p[9]) < 0.05f && it[0].to(p[0]) < 0.06f }) left += p
        // The tracker doesn't say which hand is which from one picture to the next: the nearest one is the same one.
        val pairs = hands.flatMap { h -> left.map { Triple(h, it, h.palm.to(it[9])) } }.sortedBy { it.third }; val known = HashSet<Hand>()
        for ((h, p, d) in pairs) if (h !in known && left.any { it === p } && d < JUMP) { known += h; left.removeAll { it === p }; move(h, p, at, out) }
        hands.toList().filter { it !in known && at - it.at > (if (it.busy) LOST * 2 else LOST) }.forEach { letGo(it, out); hands -= it }
        for (p in left) if (hands.size < 2) { val h = Hand(at); hands += h; h.palm = p[9]; h.pinch = p[4].mix(p[8], 0.5f); h.points = p; h.tips = TIPS.map { p[it] }; h.gap = p[4].to(p[8]) / size(p) }
        val x = hands.getOrNull(0); val y = hands.getOrNull(1)
        if (x != null && y != null && x.ready(at) && y.ready(at) && x.reach < BOTH && y.reach < BOTH) both(x, y, at)
        singing = hands.filter { !it.closed && at - it.at < BLINK && out(it.points, 8) }.mapNotNull { sing(it.points[8]) }.distinctBy { it.id }
        return out }

    private fun size(p: List<Spot>) = maxOf(p[0].to(p[9]), p[5].to(p[17]) * 1.3f, 0.02f)
    /**
     * A pinch by one hand alone has to be a clear one: it may only be a relaxed hand, whose thumb and finger touch as well. There the finger points
     * away from the wrist, in a pinch that is meant it bends back. Told apart on two people's real hands.
     */
    private fun Hand.sure(at: Long) = ready(at) && at - closedAt >= SURE && tight < TIGHT && reach < 1.25f
    private fun Hand.ready(at: Long) = closed && calm && at - closedAt >= STEADY && at - this.at < LOST

    /** Two hands pinch. Close together, or neither far into a drawing, they pull a new string, also when one of them has just caught the end of an old one. */
    private fun both(x: Hand, y: Hand, at: Long) { val d = x.pinch.to(y.pinch)
        fun still(h: Hand) = h.pen?.let { it.first().to(h.pinch) < 0.07f && Sketch.length(it) < 0.12f } == true
        fun chance(h: Hand) = !h.busy && h.pen == null || still(h) || h.string?.making == false && d < CLOSE && at - h.heldAt < 450 && h.heldFrom.to(h.pinch) < 0.035f
        if (full || x.string != null && x.string === y.string || !(still(x) || still(y)) || !chance(x) || !chance(y) || d > REACH) return
        x.drop(); y.drop(); val s = AirString(next++, x.pinch, y.pinch, pitch(d)); s.making = true; all += s; x.string = s; x.endA = true; y.string = s; y.endA = false }

    private fun move(h: Hand, p: List<Spot>, at: Long, out: MutableList<Pluck>) {
        val dt = ((at - h.at) / 1000f).coerceAtLeast(0.001f); val size = size(p); val raw = p[4].to(p[8]) / size; h.gap += (raw - h.gap) * (dt * 22).coerceIn(0.4f, 1f); val gap = h.gap; val far = p[8].to(p[0]) / p[6].to(p[0]).coerceAtLeast(0.01f); h.reach += (far - h.reach) * 0.4f; val to = p[4].mix(p[8], 0.5f)
        val speed = h.pinch.to(to) / dt
        // A fist brings thumb and finger together as well, but there the fingertip lies in the palm, nearer to the wrist than its own middle joint.
        val curled = p[8].to(p[0]) < p[6].to(p[0]) * 0.92f && p[8].to(p[9]) < size * 0.5f
        // Letting go is opening the fingers by a good bit from where they were, not by a fixed amount.
        if (h.closed) { h.tight = minOf(h.tight, gap); if (gap > (h.tight + 0.3f).coerceIn(LEAST, OPEN) || !h.busy && curled) { val held = h.busy || h.pen != null; if (curled) h.pen = null; h.closed = false; h.calm = false; if (held) { letGo(h, out); h.freeAt = at } } }
        else if (gap < SHUT && !curled) { h.closed = true; h.closedAt = at; h.calm = false; h.tight = gap; h.reach = far }
        // A hand that flicks curls up for a moment too. A pinch that means something comes to rest first.
        if (h.closed && !h.calm) { if (speed > CALM) h.closedAt = at else if (at - h.closedAt >= STEADY) h.calm = true }
        val was = h.tips; val gone = at - h.at; val before = h.pinch; h.pinch = if (h.string == null) (if (h.pen != null || h.busy) h.pinch.mix(to, 0.7f) else to) else h.pinch.mix(to, (0.35f + speed * 0.6f).coerceAtMost(1f)); h.palm = p[9]; h.points = p; h.tips = TIPS.map { p[it] }; h.at = at
        if (!h.closed || h.closedAt == at) h.trail.clear(); if (h.closed && h.trail.size < 60) h.trail += h.pinch
        if (h.pen == null && !h.busy && h.ready(at)) { val o = hands.firstOrNull { it !== h && it.ready(at) }; if (o != null && h.reach < BOTH && o.reach < BOTH || h.sure(at)) take(h, at) }
        h.pen?.let { if (it.last().to(h.pinch) > 0.005f && it.size < 900) it += h.pinch }
        val s = h.string
        if (s != null) { if (h.endA) s.a = h.pinch else s.b = h.pinch; val hz = tune(s); val step = abs(log2(hz / s.hz)) > 0.04f && notes != Notes.Free; s.hz = hz
            if (step && !s.making && at - (struck[s.id * 32] ?: 0) > 700) { struck[s.id * 32] = at; out += Pluck(s.id, hz, 0.22f, 0.5f, 1f, middle(s), soft = true) }; return }
        val dx = h.pinch.x - before.x; val dy = h.pinch.y - before.y
        h.whole?.let { it.a = Spot(it.a.x + dx, it.a.y + dy); it.b = Spot(it.b.x + dx, it.b.y + dy); return }
        h.thing?.let { t -> val o = hands.firstOrNull { it !== h && it.thing === t }
            if (o == null) t.shift(dx, dy) else { val k = (h.pinch.to(o.pinch) / before.to(o.pinch).coerceAtLeast(0.02f)).coerceIn(0.8f, 1.25f); val big = maxOf(t.wide, t.high) * k; if (big in 0.07f..1.1f) t.scale(k); t.shift(dx / 2, dy / 2); tune(t) }; return }
        if (h.pen != null || gone > BLINK || at - h.freeAt < 200) return
        for (i in was.indices) { cross(was[i], h.tips[i], gone, at, out); if (out(p, TIPS[i])) hit(was[i], h.tips[i], gone, at, out) } }

    /** Is this finger stretched out? A curled one hits nothing with its tip. */
    private fun out(p: List<Spot>, tip: Int) = p[tip].to(p[0]) > p[tip - 2].to(p[0])

    /** A pinch takes hold of what is under it. On nothing, it starts to draw. */
    private fun take(h: Hand, at: Long) { val q = h.pinch; val o = hands.firstOrNull { it !== h && it.closed && !it.busy && it.pinch.to(q) < CLOSE }
        fun free(s: AirString, a: Boolean) = hands.none { it.string === s && it.endA == a }
        val end = all.flatMap { s -> listOf(Triple(s, true, q.to(s.a)), Triple(s, false, q.to(s.b))) }.filter { it.third < NEAR && free(it.first, it.second) }.minByOrNull { it.third }
        // Both hands close together want a new string, unless each is right on an end of the same one.
        val pull = o != null && (end == null || end.third > ON || o.pinch.to(if (end.second) end.first.b else end.first.a) > ON)
        h.heldAt = at; h.heldFrom = q; if (pull && !full) { h.pen = ArrayList(h.trail); return }
        if (end != null) { h.string = end.first; h.endA = end.second; return }
        made.lastOrNull { it.holds(q) }?.let { h.thing = it; return }
        all.firstOrNull { s -> !s.making && q.to(s.a.mix(s.b, 0.5f)) < 0.05f && hands.none { it.string === s || it.whole === s } }?.let { h.whole = it; return }
        if (!full) h.pen = ArrayList(h.trail) }

    /** A finger went from [from] to [to] in [ms]: everything in between sounds. For a finger on the screen as well. */
    fun touch(from: Spot, to: Spot, ms: Long, at: Long): List<Pluck> = ArrayList<Pluck>().also { cross(from, to, ms, at, it, 0f); hit(from, to, ms, at, it, 0f) }
    /** A finger came down on the screen at [p]. */
    fun tap(p: Spot, at: Long): List<Pluck> = ArrayList<Pluck>().also { o -> made.lastOrNull { it.inside(p) }?.let { ring(it, it.key(p).coerceAtLeast(0), 0.75f, p, at, o) } }
    /** The singing line under [p], if there is one. */
    fun sing(p: Spot): Sung? = made.filter { it.shape == Shape.Song }.map { it to it.near(p) }.minByOrNull { it.second.second }?.takeIf { it.second.second < SINGS }?.let { (t, n) -> Sung(t.id, note(n.first.y), (1.5f * (1 - n.second / SINGS)).coerceIn(0.1f, 1f), n.first) }
    /** A singing line goes by height: three octaves from the bottom of the picture to the top. */
    private fun note(y: Float) = notes.near(130.81f * 2f.pow((0.92f - y).coerceIn(0f, 0.84f) / 0.28f))

    private fun cross(from: Spot, to: Spot, ms: Long, at: Long, out: MutableList<Pluck>, slowest: Float = SLOW) { val speed = from.to(to) / (ms.coerceAtLeast(1) / 1000f); if (speed < slowest) return
        fun side(a: Spot, b: Spot) = if ((b.x - a.x) * (to.y - from.y) - (b.y - a.y) * (to.x - from.x) >= 0) 1f else -1f
        for (s in all) { if (s.making || at - (struck[s.id * 32] ?: 0) < AGAIN) continue; val u = meet(from, to, s.a, s.b) ?: continue; struck[s.id * 32] = at
            out += Pluck(s.id, s.hz, power(speed, slowest), u, side(s.a, s.b), s.a.mix(s.b, u).x) }
        for (t in made) if (t.shape == Shape.Bars) for (i in 0 until minOf(t.points.size - 1, t.hz.size)) { val k = t.id * 32 + i; if (at - (struck[k] ?: 0) < AGAIN) continue; val a = t.points[i]; val b = t.points[i + 1]; val u = meet(from, to, a, b) ?: continue; struck[k] = at
            out += Pluck(t.id, t.hz[i], power(speed, slowest), u, side(a, b), a.mix(b, u).x, shape = Shape.Bars, part = i) } }

    /** Skins, bells and keys sound when a finger comes in from outside, or lands on another key. */
    private fun hit(from: Spot, to: Spot, ms: Long, at: Long, out: MutableList<Pluck>, slowest: Float = SLOW * 0.6f) { val speed = from.to(to) / (ms.coerceAtLeast(1) / 1000f); if (speed < slowest) return
        for (t in made) when (t.shape) {
            Shape.Drum, Shape.Bell -> { if (t.inside(from)) continue; val in0 = (1..6).firstOrNull { t.inside(from.mix(to, it / 6f)) } ?: continue; ring(t, 0, power(speed, slowest), from.mix(to, in0 / 6f), at, out) }
            Shape.Keys -> { var was = t.key(from); for (i in 1..8) { val q = from.mix(to, i / 8f); val k = t.key(q); if (k >= 0 && k != was) ring(t, k, power(speed, slowest), q, at, out); was = k } }
            else -> Unit } }
    private fun ring(t: AirThing, part: Int, power: Float, p: Spot, at: Long, out: MutableList<Pluck>) { val k = t.id * 32 + part; if (part >= t.hz.size || at - (struck[k] ?: 0) < BOUNCE) return; struck[k] = at; out += Pluck(t.id, t.hz[part], power, 0.5f, 1f, p.x, shape = t.shape, part = part) }
    private fun power(speed: Float, slowest: Float) = (0.3f + (speed - slowest) / 9f).coerceIn(0.3f, 1f)

    private fun letGo(h: Hand, out: MutableList<Pluck>) {
        h.pen?.let { p -> h.pen = null; draw(p)?.let { out += it }; return }
        h.thing?.let { t -> h.thing = null; if (hands.none { it.thing === t }) { val c = t.centre; if (c.x < EDGE || c.x > wide - EDGE || c.y < EDGE || c.y > 1 - EDGE) made -= t }; changes++; return }
        h.whole?.let { s -> h.whole = null; val c = s.a.mix(s.b, 0.5f); if (c.x < EDGE || c.x > wide - EDGE || c.y < EDGE || c.y > 1 - EDGE) all -= s; changes++; return }
        val s = h.string ?: return; h.string = null; changes++; if (hands.any { it.string === s && it !== h } && !s.making) return
        if (s.length < SHORT) { all -= s; hands.forEach { if (it.string === s) it.string = null }; return }
        if (s.making) { s.making = false; own(s); hands.forEach { if (it.string === s) { it.string = null; it.closed = false; it.calm = false } }; struck[s.id * 32] = h.at; out += Pluck(s.id, s.hz, 0.45f, 0.5f, 1f, middle(s), soft = true) } }

    /** Turns a drawing into what it looks like. The answer lets you hear it once. */
    fun draw(p: List<Spot>): Pluck? { if (full) return null; val r = Sketch.read(p) ?: return null; changes++
        if (r.shape == Shape.Line) { val s = AirString(next++, r.points[0], r.points[1], pitch(r.points[0].to(r.points[1]))); all += s; own(s); return Pluck(s.id, s.hz, 0.45f, 0.5f, 1f, middle(s), soft = true) }
        val t = put(r.shape, r.points); return t.hz.firstOrNull()?.let { Pluck(t.id, it, 0.5f, 0.5f, 1f, t.centre.x, soft = true, shape = t.shape) } }
    private fun put(shape: Shape, points: List<Spot>) = AirThing(next++, shape, if (shape == Shape.Bars) points.take(13).let { if (it.first().x > it.last().x) it.reversed() else it } else points).also { tune(it); made += it }
    private fun tune(t: AirThing) { t.hz = when (t.shape) { Shape.Drum -> listOf((10.5f / t.radius).coerceIn(46f, 330f)); Shape.Bell -> listOf(notes.near((LOW * LONG / (maxOf(t.wide, t.high) * 0.36f)).coerceIn(420f, 2_600f)))
        Shape.Keys -> notes.up(pitch(maxOf(t.wide, t.high)), t.keys); Shape.Bars -> notes.up(pitch((Sketch.length(t.points) / (t.points.size - 1)).coerceAtLeast(0.12f)), t.points.size - 1); else -> emptyList() } }

    /** Takes the last one away. After [clear], brings everything back. */
    fun undo() { val back = gone; if (count == 0 && back != null) { restore(back, wide); gone = null; changes++; return }
        val s = all.maxByOrNull { it.id }; val t = made.maxByOrNull { it.id }; if (t != null && t.id > (s?.id ?: 0)) { made -= t; hands.forEach { if (it.thing === t) it.thing = null } } else if (s != null) { all -= s; hands.forEach { if (it.string === s) it.string = null; if (it.whole === s) it.whole = null } }; changes++ }
    val undoable get() = count > 0 || gone != null
    fun clear() { if (count > 0) gone = store(); empty(); changes++ }
    private fun empty() { all.clear(); made.clear(); shrunk = 1f; singing = emptyList(); hands.forEach { it.drop() } }
    /** No hands any more, the instruments stay. */
    fun away() { hands.toList().forEach { it.pen = null; letGo(it, ArrayList()) }; hands.clear(); singing = emptyList() }
    /** Five strings like a small harp, so that one free hand is enough. [wide] is the picture's width for a height of 1. */
    fun ready(wide: Float) { clear(); this.wide = wide; val longest = (wide * 0.8f).coerceAtMost(0.95f); val m = wide / 2
        for (i in 0 until 5) { val l = longest * STEPS[i]; val y = 0.72f - i * 0.12f; add(Spot(m - l / 2, y + 0.02f), Spot(m + l / 2, y - 0.02f)) } }
    /** Drums and a bell, spread out over the width. */
    fun drums(wide: Float) { clear(); this.wide = wide; val u = minOf(wide, 1.1f); val m = wide / 2; put(Shape.Drum, Sketch.circle(Spot(m, 0.7f), u * 0.22f)); put(Shape.Drum, Sketch.circle(Spot(m - u * 0.33f, 0.5f), u * 0.13f)); put(Shape.Drum, Sketch.circle(Spot(m + u * 0.33f, 0.5f), u * 0.09f))
        put(Shape.Bell, listOf(Spot(m, 0.24f), Spot(m + u * 0.13f, 0.4f), Spot(m - u * 0.13f, 0.4f))) }
    /** A bit of everything: drum left, keys below, strings right, a bell on top. */
    fun band(wide: Float) { clear(); this.wide = wide; put(Shape.Keys, Sketch.rect(wide * 0.12f, 0.72f, wide * 0.88f, 0.88f)); put(Shape.Drum, Sketch.circle(Spot(wide * 0.22f, 0.54f), wide.coerceAtMost(1f) * 0.15f)); put(Shape.Drum, Sketch.circle(Spot(wide * 0.2f, 0.3f), wide.coerceAtMost(1f) * 0.09f))
        for (i in 0 until 3) add(Spot(wide * (0.46f + 0.08f * i), 0.6f - i * 0.1f), Spot(wide * 0.93f, 0.57f - i * 0.1f)); put(Shape.Bell, listOf(Spot(wide * 0.5f, 0.14f), Spot(wide * 0.6f, 0.26f), Spot(wide * 0.4f, 0.26f))) }
    /** A string with a note of its own, whatever its length. */
    fun add(a: Spot, b: Spot, hz: Float = pitch(a.to(b))) { if (!full) all += AirString(next++, a, b, hz) }
    fun pitch(length: Float) = notes.near((LOW * LONG / length.coerceAtLeast(0.05f)).coerceIn(82f, 1_760f))
    private fun tune(s: AirString) = notes.step(pitch(s.length), s.shift)
    /** On a small stage most strings are about as long. A new one that would sound like one that's there moves on to the next note, up when it's the shorter one. */
    private fun own(s: AirString) { if (notes == Notes.Free) return; fun taken(hz: Float) = all.any { it !== s && !it.making && abs(log2(it.hz / hz)) < 0.02f }
        val twin = all.firstOrNull { it !== s && abs(log2(it.hz / s.hz)) < 0.02f } ?: return; val up = if (s.length <= twin.length) 1 else -1
        s.shift = (1..6).flatMap { listOf(it * up, -it * up) }.firstOrNull { !taken(notes.step(pitch(s.length), it)) } ?: 0; s.hz = tune(s) }
    private fun middle(s: AirString) = (s.a.x + s.b.x) / 2

    /** Everything on the stage as text, and back. */
    fun store(): String = (listOf("wide:$wide") + (all.filter { !it.making }.map { it.id to "${Shape.Line.name}:${text(listOf(it.a, it.b))}" } + made.map { it.id to "${it.shape.name}:${text(it.points)}" }).sortedBy { it.first }.map { it.second }).joinToString("\n")
    private fun text(p: List<Spot>) = p.joinToString(";") { "${Math.round(it.x * 1000)},${Math.round(it.y * 1000)}" }
    fun restore(text: String, wide: Float = this.wide) { empty(); val lines = text.lines(); this.wide = lines.firstOrNull { it.startsWith("wide:") }?.drop(5)?.toFloatOrNull()?.takeIf { it in 0.2f..4f } ?: wide
        for (l in lines) { val shape = Shape.entries.firstOrNull { l.startsWith(it.name + ":") } ?: continue; val p = l.substringAfter(':').split(';').mapNotNull { q -> val v = q.split(',').mapNotNull { it.toIntOrNull() }; if (v.size == 2) Spot(v[0] / 1000f, v[1] / 1000f) else null }
            if (full || p.size < (if (shape == Shape.Line) 2 else 3)) continue; if (shape == Shape.Line) { add(p[0], p[1]); own(all.last()) } else put(shape, p) }
        this.wide = wide }

    companion object { const val MOST = 12; const val SHORT = 0.1f; const val LONG = 0.8f; const val LOW = 146.83f; private val TIPS = intArrayOf(8, 12, 16, 20).toList()
        private val STEPS = floatArrayOf(1f, 0.84f, 0.71f, 0.6f, 0.5f)
        private const val SHUT = 0.42f; private const val TIGHT = 0.34f; private const val SURE = 200L; private const val BOTH = 1.5f; private const val ON = 0.045f; private const val OPEN = 0.56f; private const val LEAST = 0.46f; private const val CLOSE = 0.3f; private const val SINGS = 0.07f; private const val EDGE = 0.03f; private const val BOUNCE = 130L; private const val STEADY = 90L; private const val CALM = 1.1f; private const val NEAR = 0.1f; private const val REACH = 1.2f
        private const val LOST = 260L; private const val BLINK = 140L; private const val JUMP = 0.45f; private const val SLOW = 0.9f; private const val AGAIN = 90L
        /** Where along [a]-[b] the way [p]-[q] goes through it, or null. */
        fun meet(p: Spot, q: Spot, a: Spot, b: Spot): Float? { val rx = q.x - p.x; val ry = q.y - p.y; val sx = b.x - a.x; val sy = b.y - a.y; val d = rx * sy - ry * sx; if (abs(d) < 1e-9f) return null
            val t = ((a.x - p.x) * sy - (a.y - p.y) * sx) / d; val u = ((a.x - p.x) * ry - (a.y - p.y) * rx) / d; return if (t in 0f..1f && u in 0f..1f) u else null } }
}
