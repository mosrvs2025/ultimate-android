package app.ultimate.orb

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Hearts, stars and a burst of light round it, for a second or two. Pixels; the light is where [at] is. */
class Bits(private val density: Float) {
    enum class Kind { Heart, Star }
    private class Bit(val kind: Kind, var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float, val turn: Float, val ink: Color, val life: Float) { var t = 0f }
    private val all = ArrayList<Bit>(); private var shine = -1f
    val done get() = all.isEmpty() && shine < 0f
    val size get() = all.size
    fun hearts(at: Offset, r: Random = Random) = repeat(2) { add(Bit(Kind.Heart, at.x + (r.nextFloat() - 0.5f) * 40 * density, at.y - 16 * density, (r.nextFloat() - 0.5f) * 60 * density, -(70 + 70 * r.nextFloat()) * density, (9 + 9 * r.nextFloat()) * density, (r.nextFloat() - 0.5f) * 40, HEARTS[r.nextInt(3)], 1.3f)) }
    fun stars(at: Offset, r: Random = Random) = repeat(16) { val a = it / 16f * 2 * PI.toFloat() + r.nextFloat() * 0.3f; val v = (150 + 170 * r.nextFloat()) * density; add(Bit(Kind.Star, at.x, at.y, cos(a) * v, sin(a) * v, (6 + 6 * r.nextFloat()) * density, r.nextFloat() * 360, STARS[it % STARS.size], 0.95f)) }
    fun shine() { shine = 0f }
    private fun add(b: Bit) { if (all.size < 60) all += b }
    fun step(dt: Float) {
        for (b in all) { b.t += dt; b.x += b.vx * dt; b.y += b.vy * dt; if (b.kind == Kind.Star) { val k = exp(-2.2f * dt); b.vx *= k; b.vy = b.vy * k + 160 * density * dt } else b.x += sin(b.t * 6f + b.turn) * 22 * density * dt }
        all.removeAll { it.t >= it.life }; if (shine >= 0f) { shine += dt / 2.2f; if (shine >= 1f) shine = -1f }
    }
    fun draw(s: DrawScope, at: Offset) = with(s) {
        if (shine >= 0f) { val up = (shine / 0.25f).coerceAtMost(1f); val a = if (shine < 0.25f) up else 1f - (shine - 0.25f) / 0.75f; val r = (90 + 230 * (1 - (1 - up) * (1 - up))) * density; drawCircle(Brush.radialGradient(0f to LAMP.copy(alpha = 0.6f * a), 0.4f to LAMP.copy(alpha = 0.22f * a), 1f to Color.Transparent, center = at, radius = r), r, at) }
        for (b in all) { val p = b.t / b.life; val grow = (b.t / 0.16f).coerceAtMost(1f); val a = (1.4f - 1.4f * p).coerceIn(0f, 1f); val c = Offset(b.x, b.y)
            rotate(b.turn + if (b.kind == Kind.Star) 160 * b.t else 0f, c) { drawPath(if (b.kind == Kind.Heart) heart(c, b.size * grow) else star(c, b.size * grow), b.ink, alpha = a) } }
    }
    companion object {
        val LAMP = Color(0xFFFFD58A); private val HEARTS = listOf(Color(0xFFFF6B9D), Color(0xFFFF9EC4), Color(0xFFFF4F7B)); private val STARS = listOf(Color(0xFFFFE066), Color(0xFF7DF3E6), Color(0xFFFF9EC4), Color(0xFFB7A6FF))
        fun heart(c: Offset, s: Float) = Path().apply { moveTo(c.x, c.y + s * 0.8f); cubicTo(c.x - s * 1.5f, c.y - s * 0.2f, c.x - s * 0.7f, c.y - s * 1.2f, c.x, c.y - s * 0.35f); cubicTo(c.x + s * 0.7f, c.y - s * 1.2f, c.x + s * 1.5f, c.y - s * 0.2f, c.x, c.y + s * 0.8f); close() }
        fun star(c: Offset, s: Float) = Path().apply { for (i in 0 until 10) { val r = if (i % 2 == 0) s else s * 0.45f; val a = i * PI.toFloat() / 5 - PI.toFloat() / 2; val x = c.x + r * cos(a); val y = c.y + r * sin(a); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
    }
}
