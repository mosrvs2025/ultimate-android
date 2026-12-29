package app.ultimate.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** What it leaves behind it on the move: the faster, the longer. Pure, in pixels and seconds; [u] is how many pixels a dp is. */
class Tail(private val u: Float) {
    data class Bead(val x: Float, val y: Float, /** 1 at the helper, 0 at the very end. */ val near: Float)
    private data class Spot(val t: Float, val x: Float, val y: Float)
    private val spots = ArrayDeque<Spot>(); private var pace = 0f; private var now = 0f

    fun clear() { spots.clear(); pace = 0f; now = 0f }
    /** It is at ([x], [y]) now, [dt] after the last time, going [speed] dp a second. */
    fun add(x: Float, y: Float, speed: Float, dt: Float) {
        now += dt; pace += ((speed / 2_600f).coerceIn(0f, 1f) - pace) * (1f - exp(-14f * dt))
        spots.addLast(Spot(now, x, y)); while (spots.size > 2 && now - spots.first().t > 0.3f) spots.removeFirst()
    }

    /** Beads close enough together to look like one thing, from the helper backwards. Empty when it is slow. */
    fun beads(): List<Bead> {
        if (spots.size < 2 || pace < 0.06f) return emptyList()
        val longest = (14f + 250f * pace) * u; val since = now - (0.06f + 0.2f * pace)
        val line = ArrayList<Pair<Float, Spot>>(); var run = 0f; var last = spots.last(); line += 0f to last
        for (i in spots.size - 2 downTo 0) {
            val s = spots[i]; val d = hypot(s.x - last.x, s.y - last.y)
            if (run + d >= longest) { val k = if (d > 0) (longest - run) / d else 0f; line += longest to Spot(s.t, last.x + (s.x - last.x) * k, last.y + (s.y - last.y) * k); run = longest; break }
            run += d; line += run to s; last = s; if (s.t < since) break
        }
        if (run < 8f * u) return emptyList()
        val n = (run / (3f * u)).toInt().coerceIn(6, 90); var j = 0
        return List(n + 1) { i ->
            val at = run * i / n; while (j < line.size - 2 && line[j + 1].first < at) j++
            val (a, p) = line[j]; val (b, q) = line[j + 1]; val k = if (b > a) ((at - a) / (b - a)).coerceIn(0f, 1f) else 0f
            Bead(p.x + (q.x - p.x) * k, p.y + (q.y - p.y) * k, 1f - i.toFloat() / n)
        }
    }
}

/** Draws [beads] behind a helper [orb] wide. The helper is a window of its own above this one, so it covers where the tail begins. */
fun DrawScope.tail(beads: List<Tail.Bead>, orb: Float) {
    if (beads.size < 2) return
    val head = Offset(beads.first().x, beads.first().y); val end = Offset(beads.last().x, beads.last().y)
    fun ribbon(wide: Float, power: Float) = Path().apply { for (b in beads) addOval(Rect(Offset(b.x, b.y), (orb * wide * b.near.pow(power)).coerceAtLeast(0.5f))) }
    run {
        val far = if ((end - head).getDistance() < 1f) head + Offset(1f, 0f) else end
        drawPath(ribbon(0.40f, 0.8f), Brush.linearGradient(listOf(VIOLET.copy(alpha = 0.95f), BLUE.copy(alpha = 0.7f), BLUE.copy(alpha = 0f)), head, far))
        drawPath(ribbon(0.2f, 1.1f), Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)), head, far))
        // Drops that came loose.
        if (beads.size > 24) for ((k, at) in listOf(0.55f, 0.72f, 0.88f).withIndex()) { val i = (beads.size * at).toInt(); val b = beads[i]; val o = beads[i - 2]; val l = hypot(b.x - o.x, b.y - o.y).coerceAtLeast(0.01f); val away = (if (k % 2 == 0) 1 else -1) * orb * 0.2f
            drawCircle(BLUE.copy(alpha = 0.7f - 0.15f * k), orb * (0.055f - 0.01f * k), Offset(b.x - (b.y - o.y) / l * away, b.y + (b.x - o.x) / l * away)) }
    }
}

/** Flat against a wall: how far along that is, read only while drawing. */
class SplatMove { var pull by mutableFloatStateOf(0f); var t by mutableFloatStateOf(0f); var wall = Wall.Left; var seed = 0 }

object SplatMath {
    /** How wide its window is, in helpers. */
    const val ROOM = 3.4f
    /** How long it sticks before it comes off by itself, in seconds. */
    const val HOLD = 7f
    /** Spreads in a blink, too far, and wobbles into shape: 0 at first, 1 in the end. */
    fun spread(t: Float) = if (t <= 0f) 0f else 1f - exp(-9f * t) * cos(20f * t)
    /** How far it has run, 0 to 1. */
    fun run(t: Float) = 1f - exp(-(t - 0.25f).coerceAtLeast(0f) / 1.8f)

    /** One place it drips from: where along the blob, how long and wide it gets (in helpers), when it starts and how often a drop lets go. */
    class Drip(val at: Float, val long: Float, val wide: Float, val from: Float, val every: Float)
    val drips = listOf(Drip(-0.42f, 0.5f, 0.11f, 0.5f, 1.7f), Drip(0.08f, 0.82f, 0.14f, 0.3f, 2.1f), Drip(0.5f, 0.42f, 0.1f, 0.8f, 1.4f))
    /** On a side wall: how far from the wall and how far down each begins, along the underside of the blob. */
    private val under = listOf(0.14f to 0.80f, 0.42f to 0.62f, 0.66f to 0.30f)
    /** How long drip [k] is: it runs, stretches as a drop gathers, and springs back when that lets go. */
    fun hang(k: Int, t: Float): Float { val d = drips[k]; val s = t - d.from; if (s <= 0f) return 0f
        val p = (s / d.every) % 1f; val back = if (s > d.every) 0.3f * exp(-10f * p) * cos(22f * p) else 0f
        return d.long * (1f - exp(-s / 0.7f)) * (0.62f + 0.38f * p * p * p - back * 0.35f).coerceAtLeast(0.2f) }
    /** Which drips let a drop go between these two moments. */
    fun let(before: Float, now: Float): List<Int> = drips.indices.filter { k -> val d = drips[k]; ((now - d.from) / d.every).toInt() > ((before - d.from).coerceAtLeast(0f) / d.every).toInt() }
    /** Where drip [k] begins, from the middle of the blob's window, in helpers. Null on the floor: there is nowhere to run to. */
    fun root(w: Wall, k: Int): Pair<Float, Float>? = when (w) { Wall.Left -> under[k].first - ROOM / 2 to under[k].second; Wall.Right -> ROOM / 2 - under[k].first to under[k].second; Wall.Ceiling -> drips[k].at to 0.62f - ROOM / 2; Wall.Floor -> null }
    /** The edge of the blob, from one end of the wall over to the other: along the wall and away from it, in helpers. */
    fun edge(seed: Int, spread: Float): List<Pair<Float, Float>> = List(61) { i ->
        val a = (Math.PI * i / 60).toFloat(); val s = seed % 7
        // Lumps, stronger near the wall where it was squeezed out.
        val lump = 1f + (0.13f * sin(7f * a + s) + 0.08f * sin(11f * a + 2f * s)) * spread * (0.45f + 0.55f * abs(cos(a)))
        val along = 0.47f + (1.02f - 0.47f) * spread; val out = 0.94f + (0.80f - 0.94f) * spread
        cos(a) * along * lump to sin(a).coerceAtLeast(0f).pow(0.75f) * out * lump
    }
    /** Arms it throws out along the wall and into the room: which way (0 and half a turn are along the wall), how long, how wide and how big at the end, in helpers. */
    fun arms(seed: Int): List<GooMath.Arm> = java.util.Random(seed * 4_409L + 3).let { r -> List(7) { i -> val a = 0.16f + (i + 0.5f + 0.6f * (r.nextFloat() - 0.5f)) / 7 * (3.1416f - 0.32f)
        // Longer along the wall than out into the room.
        GooMath.Arm(a, (0.3f + 0.26f * r.nextFloat()) * (0.6f + 0.4f * abs(cos(a))), 0.13f + 0.08f * r.nextFloat(), 0.05f + 0.05f * r.nextFloat()) } }
    /** Drops thrown off: along, away, size. */
    fun drops(seed: Int): List<Triple<Float, Float, Float>> = java.util.Random(seed * 7919L + 13).let { r -> List(8) { i -> val side = if (i % 2 == 0) 1 else -1; Triple(side * (0.75f + 0.5f * r.nextFloat()), 0.12f + 0.75f * r.nextFloat(), 0.03f + 0.06f * r.nextFloat()) } }
}

/** The helper as a splat, in a square [SplatMath.ROOM] helpers wide with the wall along one side. */
@Composable
fun SplatFace(look: BuddyLook, m: SplatMove, modifier: Modifier = Modifier) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) { splat(look, m) }
        // Its face, squeezed towards the wall.
        if (look != BuddyLook.Plain) Box(Modifier.layout { it, c ->
            val s = c.maxWidth; val o = (s / SplatMath.ROOM).roundToInt(); val p = it.measure(Constraints.fixed(o, o))
            layout(s, s) { p.placeWithLayer(0, 0) {
                val g = SplatMath.spread(m.t); val out = o * (0.47f - 0.09f * g + 0.22f * m.pull); val mid = (s - o) / 2f
                translationX = when (m.wall) { Wall.Left -> out - o / 2f; Wall.Right -> s - out - o / 2f; else -> mid }
                translationY = when (m.wall) { Wall.Ceiling -> out - o / 2f; Wall.Floor -> s - out - o / 2f; else -> mid + o * 0.05f * SplatMath.run(m.t) }
                val flat = 1f - 0.16f * g + 0.23f * m.pull; val wide = 1f + 0.26f * g - 0.19f * m.pull
                scaleX = if (m.wall.side) flat else wide; scaleY = if (m.wall.side) wide else flat
            } }
        }) { BuddyFace(look, Mood.Splat, Modifier.fillMaxSize(), body = false) }
    }
}

private fun DrawScope.splat(look: BuddyLook, m: SplatMove) {
    val s = size.width; val o = s / SplatMath.ROOM; val g = SplatMath.spread(m.t); val c = s / 2
    fun at(a: Float, n: Float) = when (m.wall) { Wall.Left -> Offset(n * o, c + a * o); Wall.Right -> Offset(s - n * o, c + a * o); Wall.Ceiling -> Offset(c + a * o, n * o); Wall.Floor -> Offset(c + a * o, s - n * o) }
    val all = Brush.linearGradient(listOf(VIOLET, BLUE), at(-1f, 0f), at(1f, 0.6f)); val edge = SplatMath.edge(m.seed, g)
    fun blob(k: Float) = Path().apply { edge.forEachIndexed { i, (a, n) -> val p = at(a * k * (1f - 0.16f * m.pull), n * k * (1f + 0.45f * m.pull)); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
    // Drops fly out first, then stay where they landed.
    val fly = (m.t / 0.16f).coerceIn(0f, 1f)
    for ((a, n, r) in SplatMath.drops(m.seed)) drawCircle(all, o * r * fly, at(a * (0.5f + 0.5f * fly), n * (0.6f + 0.4f * fly)))
    // It runs down: along a side, off a ceiling, and not on the floor.
    for (k in SplatMath.drips.indices) { val (x, y) = SplatMath.root(m.wall, k) ?: break; drip(all, Offset(c + x * o, c + y * o), o * SplatMath.hang(k, m.t), o * SplatMath.drips[k].wide) }
    val out = GooMath.reach(m.t)
    val arms = SplatMath.arms(m.seed).map { a -> val x = cos(a.angle); val y = sin(a.angle); val from = at(x * 0.72f, y * 0.6f + 0.02f); val to = at(x * (0.72f + a.long), y * (0.6f + a.long) + 0.02f); val d = to - from
        limb(from, kotlin.math.atan2(d.y, d.x), d.getDistance() * out + o * 0.12f, o * a.wide, o * a.end * out.coerceIn(0f, 1f), o * a.end * 0.6f) }
    thick(arms + blob(1f), all, o)
    if (look == BuddyLook.Dots || look == BuddyLook.Bot) drawPath(blob(0.88f), DARK)
    drawCircle(Color.White.copy(alpha = 0.16f), o * 0.09f, at(-0.5f * g, 0.3f))
}

/** A drip: an arm pointing down, with a glint. */
private fun DrawScope.drip(paint: Brush, from: Offset, long: Float, wide: Float) {
    if (long < 1f) return
    val r = wide * 0.62f; drawPath(limb(from, 1.5708f, long, wide, r, wide * 0.24f), paint)
    drawCircle(Color.White.copy(alpha = 0.35f), r * 0.24f, Offset(from.x - r * 0.35f, from.y + long - r * 0.1f))
}

/** What comes off it: drops on their way down, the trail where it slid, and what stays on the wall when it is pulled off. In pixels and seconds. */
class Goo(private val orb: Float, private val u: Float) {
    class Drop(val x: Float, var y: Float, val r: Float) { var v = 0f }
    val drops = ArrayList<Drop>()
    /** Bits thrown through the air. */
    class Bit(var x: Float, var y: Float, var vx: Float, var vy: Float, val r: Float, var life: Float, val blue: Boolean)
    val bits = ArrayList<Bit>()
    var wall: Wall? = null; private set
    /** Where it hit, where it is now, along the wall and at it. */
    var x = 0f; private set; var y = 0f; private set; var startY = 0f; private set
    var seed = 0; private set
    /** How long ago it was pulled off, or less than 0 while it still sticks. */
    var off = -1f; private set
    val empty get() = wall == null && drops.isEmpty() && bits.isEmpty()

    fun clear() { drops.clear(); bits.clear(); wall = null; off = -1f }
    fun stick(w: Wall, at: Offset, s: Int) { clear(); wall = w; x = at.x; y = at.y; startY = at.y; seed = s }
    fun slide(to: Float) { y = to }
    fun pull() { if (wall != null) off = 0f }
    fun fall(from: Offset, r: Float) { drops += Drop(from.x, from.y, r) }
    /** It hit something at [at] and bits fly off: all around, or away from wall [w]. */
    fun spray(at: Offset, w: Wall?, s: Int, count: Int = 26, big: Float = 1f) { val r = java.util.Random(s * 911L + 1)
        repeat(count) { val a = if (w == null) r.nextFloat() * 6.2832f else when (w) { Wall.Left -> -1.4f; Wall.Right -> 1.74f; Wall.Ceiling -> 0.17f; Wall.Floor -> 3.31f } + 2.8f * r.nextFloat()
            val v = (300f + 900f * r.nextFloat()) * u * big; bits += Bit(at.x + cos(a) * orb * 0.4f, at.y + sin(a) * orb * 0.4f, cos(a) * v, sin(a) * v - 160f * u, orb * (0.022f + 0.06f * r.nextFloat() * r.nextFloat()) * big, 0.55f + 0.6f * r.nextFloat(), r.nextBoolean()) } }

    /** One frame. [land] hears where a drop reaches the floor. */
    fun step(dt: Float, floor: Float, land: (Drop) -> Unit) {
        val i = drops.iterator(); while (i.hasNext()) { val d = i.next(); d.v += 2_400f * u * dt; d.y += d.v * dt; if (d.y >= floor) { i.remove(); land(d) } }
        val b = bits.iterator(); while (b.hasNext()) { val d = b.next(); d.life -= dt; if (d.life <= 0f || d.y > floor + orb) { b.remove(); continue }; val drag = exp(-1.1f * dt); d.vx *= drag; d.vy = d.vy * drag + 2_000f * u * dt; d.x += d.vx * dt; d.y += d.vy * dt }
        if (off >= 0f) { off += dt; if (off > STAYS) { wall = null; off = -1f } }
    }

    fun draw(g: DrawScope, helper: Offset) = with(g) {
        for (d in drops) { val s = (d.v / (2_000f * u)).coerceIn(0f, 0.7f); drawOval(BLUE, Offset(d.x - d.r * (1 - 0.3f * s), d.y - d.r * (1 + s)), androidx.compose.ui.geometry.Size(d.r * 2 * (1 - 0.3f * s), d.r * 2 * (1 + s))) }
        for (d in bits) { val k = (d.life / 0.3f).coerceAtMost(1f); val v = hypot(d.vx, d.vy).coerceAtLeast(1f); val long = d.r * (v / (520f * u)).coerceAtMost(3f); val back = Offset(d.vx / v * long, d.vy / v * long)
            drawLine(if (d.blue) BLUE else VIOLET, Offset(d.x, d.y) - back, Offset(d.x, d.y), d.r * 2 * k, StrokeCap.Round); drawCircle(Color.White.copy(alpha = 0.4f * k), d.r * 0.3f * k, Offset(d.x - d.r * 0.3f, d.y - d.r * 0.3f)) }
        val w = wall ?: return@with; val left = (1f - off.coerceAtLeast(0f) / STAYS).coerceIn(0f, 1f)
        fun at(a: Float, n: Float) = when (w) { Wall.Left -> Offset(x + n, y + a); Wall.Right -> Offset(x - n, y + a); Wall.Ceiling -> Offset(x + a, y + n); Wall.Floor -> Offset(x + a, y - n) }
        // Where it slid.
        if (w.side && y - startY > 2 * u) { val out = if (w == Wall.Left) 1 else -1; val top = startY - orb * 0.75f
            drawPath(Path().apply { moveTo(x, top); quadraticTo(x + out * orb * 0.3f, startY, x + out * orb * 0.36f, y); quadraticTo(x + out * orb * 0.36f, y + orb * 0.35f, x, y + orb * 0.5f); close() }, Brush.verticalGradient(listOf(VIOLET.copy(alpha = 0.05f * left), VIOLET.copy(alpha = 0.6f * left)), top, y)) }
        if (off < 0f) return@with
        // What is left on the wall draws together and fades.
        val shrink = 1f - 0.45f * (1f - left); val all = Brush.linearGradient(listOf(VIOLET.copy(alpha = 0.9f * left), BLUE.copy(alpha = 0.9f * left)), at(-orb, 0f), at(orb, orb * 0.4f))
        drawPath(Path().apply { SplatMath.edge(seed, 1f).forEachIndexed { i, (a, n) -> val p = at(a * orb * shrink, n * orb * 0.34f * left); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }, all)
        // Strings between it and the wall, thinner the further it gets, until they snap.
        val far = hypot(helper.x - x, helper.y - y) / orb; if (far < SNAPS && off < 0.6f) for ((k, a) in listOf(-0.5f, -0.18f, 0.14f, 0.46f).withIndex()) {
            val p = at(a * orb * 1.3f, orb * 0.1f); val q = helper + Offset(a * orb * (if (w.side) 0f else 0.7f), a * orb * (if (w.side) 0.7f else 0f)); val thin = orb * (0.15f - 0.02f * k) * (1f - far / SNAPS)
            drawPath(Path().apply { moveTo(p.x, p.y); quadraticTo((p.x + q.x) / 2, (p.y + q.y) / 2 + orb * 0.16f * far, q.x, q.y) }, Brush.linearGradient(listOf(VIOLET, BLUE), p, q), style = androidx.compose.ui.graphics.drawscope.Stroke(thin.coerceAtLeast(1f), cap = StrokeCap.Round))
        }
    }
    companion object { const val STAYS = 2.4f; private const val SNAPS = 2.6f }
}
