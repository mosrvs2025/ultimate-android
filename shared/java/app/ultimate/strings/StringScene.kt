package app.ultimate.strings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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

/** What the strings look like: light that swings the way a plucked string does, slowed down so that you can see it, with sparks where a finger went through. */
class StringScene {
    private class Swing(val from: Float, val power: Float, val along: Float, val side: Float) { var age = 0f }
    private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, var left: Float, val hue: Float)
    private val swings = HashMap<Int, Swing>(); private val sparks = ArrayList<Spark>(); private var clock = 0f; private var dice = 12_345

    private fun rnd(): Float { dice = dice * 1_103_515_245 + 12_345; return (dice ushr 8 and 0xFFFF) / 65_536f }
    val moving get() = sparks.isNotEmpty() || swings.values.any { it.age < 4f }

    fun struck(p: Pluck, s: AirString) { swings[p.id] = Swing(clock, p.power, p.along.coerceIn(0.06f, 0.94f), p.side); val at = s.a.mix(s.b, p.along); val hue = Hue.of(p.hz)
        repeat((6 + 26 * p.power).toInt()) { val t = rnd() * 2 * PI.toFloat(); val v = (0.05f + 0.5f * rnd()) * (0.3f + p.power); sparks += Spark(at.x, at.y, cos(t) * v, sin(t) * v - 0.12f, 0.4f + 0.7f * rnd(), hue) }
        while (sparks.size > 260) sparks.removeAt(0) }

    fun advance(dt: Float) { clock += dt; swings.values.forEach { it.age += dt }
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
        for (s in sparks) { val l = s.left.coerceAtMost(1f); drawCircle(Color.hsv(((s.hue % 360f) + 360f) % 360f, 0.3f, 1f, abs(l)), (0.8f + 1.4f * l) * unit, at(Spot(s.x, s.y))) } }
}
