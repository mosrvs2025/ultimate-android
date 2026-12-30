package app.ultimate.strings

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import app.ultimate.plate.Hue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.sin

/** What the instruments look like. Strings are light that swings the way a plucked string does, slowed down so that you can see it, with sparks where a finger went through. */
class StringScene {
    private class Swing(val from: Float, val power: Float, val along: Float, val side: Float) { var age = 0f }
    private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, var left: Float, val hue: Float)
    private val swings = HashMap<Int, Swing>(); private val sparks = ArrayList<Spark>(); private var clock = 0f; private var dice = 12_345

    private fun rnd(): Float { dice = dice * 1_103_515_245 + 12_345; return (dice ushr 8 and 0xFFFF) / 65_536f }
    val moving get() = sparks.isNotEmpty() || swings.values.any { it.age < 4f } || hits.values.any { it.age < 3f }

    fun struck(p: Pluck, s: AirString) { swings[p.id] = Swing(clock, p.power, p.along.coerceIn(0.06f, 0.94f), p.side); val at = s.a.mix(s.b, p.along); val hue = Hue.of(p.hz)
        repeat((6 + 26 * p.power).toInt()) { val t = rnd() * 2 * PI.toFloat(); val v = (0.05f + 0.5f * rnd()) * (0.3f + p.power); sparks += Spark(at.x, at.y, cos(t) * v, sin(t) * v - 0.12f, 0.4f + 0.7f * rnd(), hue) }
        while (sparks.size > 260) sparks.removeAt(0) }

    private val hits = HashMap<Int, Swing>()
    /** A drum, key, bell or bar was hit at [at]. */
    fun struck(p: Pluck, t: AirThing) { hits[p.id * 32 + p.part] = Swing(clock, p.power, p.along.coerceIn(0.06f, 0.94f), p.side); val c = when (t.shape) { Shape.Keys -> t.keyBox(p.part).let { Spot((it[0] + it[2]) / 2, (it[1] + it[3]) / 2) }; Shape.Bars -> t.points[p.part].mix(t.points[p.part + 1], p.along); else -> t.centre }; val hue = hue(t, p.part)
        val r = if (t.shape == Shape.Drum) t.radius else 0f; repeat((6 + 22 * p.power).toInt()) { val a = rnd() * 2 * PI.toFloat(); val v = (0.05f + 0.5f * rnd()) * (0.3f + p.power); sparks += Spark(c.x + cos(a) * r, c.y + sin(a) * r, cos(a) * v, sin(a) * v - 0.12f, 0.35f + 0.6f * rnd(), hue) }
        while (sparks.size > 260) sparks.removeAt(0) }
    /** Light falls off a singing line where the finger is. */
    fun sung(s: Sung) { if (rnd() < 0.5f) sparks += Spark(s.at.x, s.at.y, (rnd() - 0.5f) * 0.12f, -0.1f - 0.2f * rnd() * s.level, 0.7f, Hue.of(s.hz)); while (sparks.size > 260) sparks.removeAt(0) }
    /** Drums have no note to take a colour from: small ones are warm, big ones blue. */
    private fun hue(t: AirThing, part: Int) = if (t.shape == Shape.Drum) 330f - 100f * ((t.radius - 0.05f) / 0.2f).coerceIn(0f, 1f) else Hue.of(t.hz.getOrElse(part) { 440f })
    private fun col(h: Float, s: Float = 0.55f) = Color.hsv(((h % 360f) + 360f) % 360f, s, 1f)

    fun advance(dt: Float) { clock += dt; swings.values.forEach { it.age += dt }; hits.values.forEach { it.age += dt }
        val all = sparks.iterator(); while (all.hasNext()) { val s = all.next(); s.left -= dt; if (s.left <= 0) { all.remove(); continue }; s.x += s.vx * dt; s.y += s.vy * dt; s.vy += 0.5f * dt; s.vx *= 1 - 1.2f * dt } }

    /** How far off its rest a string is at [u], as a share of its length. The first six ways it can swing, each from where it was pulled. */
    private fun off(w: Swing, u: Float, t: Float): Float { var v = 0f; for (k in 1..6) v += sin(k * PI.toFloat() * w.along) * sin(k * PI.toFloat() * u) / (k * k) * cos(k * t) * exp(-w.age * (0.9f + 0.5f * k)); return v * w.side * w.power * 0.13f }

    /** [at] turns a place in the picture into one on the screen; [unit] is one dp. */
    fun DrawScope.draw(strings: List<AirString>, unit: Float, at: (Spot) -> Offset) {
        for (s in strings) { val hue = Color.hsv(((Hue.of(s.hz) % 360f) + 360f) % 360f, 0.55f, 1f); val a = at(s.a); val b = at(s.b); val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f); val nx = -(b.y - a.y) / len; val ny = (b.x - a.x) / len
            val w = swings[s.id]?.takeIf { it.age < 6f }; val live = if (w == null) 0f else w.power * exp(-w.age * 1.4f); val dim = if (s.length < AirHarp.SHORT) 0.35f else 1f
            fun line(t: Float) = Path().apply { moveTo(a.x, a.y); if (w == null) lineTo(b.x, b.y) else for (i in 1..36) { val u = i / 36f; val d = off(w, u, t) * len; lineTo(a.x + (b.x - a.x) * u + nx * d, a.y + (b.y - a.y) * u + ny * d) } }
            // Higher strings shiver faster. Real ones swing hundreds of times a second; these about ten.
            val t = (w?.age ?: 0f) * (52f + 8f * log2(s.hz / 146f)); val p = line(t)
            for (g in 1..9) drawPath(p, hue.copy(alpha = (0.022f + 0.012f * g / 3 + 0.05f * live) * dim), style = Stroke((30 - 2.9f * g) * unit, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
            if (live > 0.02f) for (i in 1..4) drawPath(line(t - i * 0.75f), hue.copy(alpha = 0.34f * live.coerceAtMost(1f) * (1 - i / 5f)), style = Stroke(2.4f * unit), blendMode = BlendMode.Plus)
            drawPath(p, hue.copy(alpha = dim), style = Stroke(3.6f * unit, cap = StrokeCap.Round)); drawPath(p, Color.White.copy(alpha = dim), style = Stroke(1.6f * unit, cap = StrokeCap.Round))
            for (e in listOf(a, b)) { drawCircle(Color.White, 3.2f * unit, e) } }
        sparks(unit, at) }

    private fun DrawScope.sparks(unit: Float, at: (Spot) -> Offset) {
        for (s in sparks) { val l = s.left.coerceAtMost(1f); drawCircle(Color.hsv(((s.hue % 360f) + 360f) % 360f, 0.3f, 1f, abs(l)), (0.8f + 1.4f * l) * unit, at(Spot(s.x, s.y))) } }

    /** A line of light along [p]: soft at the edge, white in the middle. */
    private fun DrawScope.glow(p: Path, c: Color, unit: Float, live: Float, dim: Float = 1f, core: Float = 1f) { for (g in 1..7) drawPath(p, c.copy(alpha = (0.024f + 0.014f * g / 3 + 0.05f * live) * dim), style = Stroke((25 - 3f * g) * unit * core, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        drawPath(p, c.copy(alpha = dim), style = Stroke(3.4f * unit * core, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(p, Color.White.copy(alpha = 0.9f * dim), style = Stroke(1.4f * unit * core, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    private fun path(p: List<Offset>, closed: Boolean = false) = Path().apply { p.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; if (closed) close() }

    /** Everything that isn't a string. [singing] are the lines a finger is on. */
    fun DrawScope.things(all: List<AirThing>, singing: List<Sung>, unit: Float, at: (Spot) -> Offset) { for (t in all) { val c = at(t.centre); fun live(i: Int) = hits[t.id * 32 + i]?.let { it.power * exp(-it.age * 3.2f) } ?: 0f
        when (t.shape) {
            // A skin gives way in the middle and rings run out over it.
            Shape.Drum -> { val h = hits[t.id * 32]; val l = live(0); val r = (at(Spot(t.centre.x + t.radius, t.centre.y)).x - c.x); val k = col(hue(t, 0)); val beat = if (h == null) 0f else l * cos(h.age * 34f) * 0.03f
                drawCircle(Brush.radialGradient(listOf(k.copy(alpha = 0.10f + 0.5f * l), k.copy(alpha = 0.05f + 0.12f * l)), c, r), r, c); if (h != null && h.age < 0.7f) for (i in 0..2) { val f = h.age * 2.2f - i * 0.22f; if (f in 0f..1f) drawCircle(k.copy(alpha = (1 - f) * 0.7f * h.power), r * f, c, style = Stroke(2.5f * unit * (1 - f) + unit)) }
                glow(path(List(49) { val a = 2 * PI.toFloat() * it / 48; val q = r * (1 + beat * cos(4 * a)); Offset(c.x + cos(a) * q, c.y + sin(a) * q) }, true), k, unit, l) }
            Shape.Keys -> { for (i in 0 until t.keys) { val b = t.keyBox(i); val l = live(i); val k = col(hue(t, i)); val a = at(Spot(b[0], b[1])); val z = at(Spot(b[2], b[3])); val pad = 2.5f * unit; val size = Size((z.x - a.x - 2 * pad).coerceAtLeast(1f), (z.y - a.y - 2 * pad).coerceAtLeast(1f)); val o = Offset(a.x + pad, a.y + pad + 3 * unit * l)
                    drawRoundRect(Brush.verticalGradient(listOf(k.copy(alpha = 0.12f + 0.45f * l), k.copy(alpha = 0.28f + 0.7f * l)), o.y, o.y + size.height), o, size, CornerRadius(7 * unit)); drawRoundRect(k.copy(alpha = 0.8f), o, size, CornerRadius(7 * unit), Stroke((1.3f + 1.6f * l) * unit)); if (l > 0.02f) drawRoundRect(Color.White.copy(alpha = 0.7f * l), o, size, CornerRadius(7 * unit), Stroke(2 * unit)) } }
            // It hangs from its top corner and swings.
            Shape.Bell -> { val h = hits[t.id * 32]; val l = live(0); val k = col(hue(t, 0)); val top = at(t.points.minBy { it.y }); val turn = if (h == null) 0f else h.power * 0.16f * sin(h.age * 9f) * exp(-h.age * 1.3f); val p = t.points.map { val o = at(it); val x = o.x - top.x; val y = o.y - top.y; Offset(top.x + x * cos(turn) - y * sin(turn), top.y + x * sin(turn) + y * cos(turn)) }; val way = path(p, true)
                drawPath(way, k.copy(alpha = 0.08f + 0.35f * l)); glow(way, k, unit, l); if (h != null && h.age < 1.4f) for (i in 1..2) { val f = 1 + h.age * 0.8f * i; val m = Offset(p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat()); drawPath(path(p.map { Offset(m.x + (it.x - m.x) * f, m.y + (it.y - m.y) * f) }, true), k.copy(alpha = 0.4f * h.power * (1 - h.age / 1.4f) / i), style = Stroke(1.5f * unit, join = StrokeJoin.Round)) } }
            Shape.Bars -> for (i in 0 until t.points.size - 1) { val l = live(i); val k = col(hue(t, i)); val a = at(t.points[i]); val b = at(t.points[i + 1]); val n = hits[t.id * 32 + i]?.let { l * sin(it.age * 60f) * 5 * unit } ?: 0f; val x = b.x - a.x; val y = b.y - a.y; val d = hypot(x, y).coerceAtLeast(1f); val m = Offset((a.x + b.x) / 2 - y / d * n, (a.y + b.y) / 2 + x / d * n)
                val way = path(listOf(Offset(a.x + x * 0.04f, a.y + y * 0.04f), m, Offset(b.x - x * 0.04f, b.y - y * 0.04f))); drawPath(way, k.copy(alpha = 0.3f + 0.6f * l), style = Stroke(11 * unit, cap = StrokeCap.Round)); glow(way, k, unit, l) }
            else -> { val on = singing.firstOrNull { it.id == t.id }; val p = t.points.map(at); val near = on?.let { at(it.at) }
                val way = path(if (near == null) p else p.mapIndexed { i, o -> val f = exp(-hypot(o.x - near.x, o.y - near.y) / (38 * unit)); Offset(o.x, o.y + sin(clock * 38f + i * 1.3f) * 7 * unit * f * on.level) }); glow(way, col(if (on != null) Hue.of(on.hz) else 285f), unit, on?.level ?: 0f)
                if (near != null) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Transparent), near, 20 * unit * (0.6f + on.level)), 20 * unit * (0.6f + on.level), near) } } } }

    /** What a hand is drawing now; fainter with a small [dim]. */
    fun DrawScope.pen(p: List<Spot>, unit: Float, dim: Float, at: (Spot) -> Offset) { if (p.size < 2) return; glow(path(p.map(at)), Color(0xFFBFE9FF), unit, 0.3f, dim); drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = dim), Color.Transparent), at(p.last()), 13 * unit), 13 * unit, at(p.last())) }
}
