package app.ultimate.orb

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

internal val VIOLET = Color(0xFF8E7CFF); internal val BLUE = Color(0xFF4FC3F7); internal val DARK = Color(0xFF11151F)
/** The side of the goo that is away from the light. */
internal val DEEP = Color(0xFF3F32B8)

object GooMath {
    /** One arm it throws out: which way, how long, how wide it starts and how big its end is, in helpers. */
    class Arm(val angle: Float, val long: Float, val wide: Float, val end: Float)
    /** How far the arms are out: in a blink, a bit too far, and back. */
    fun reach(t: Float) = if (t <= 0f) 0f else 1f - exp(-13f * t) * cos(15f * t)
}

/** An arm of goo from [from] towards [angle]: wide where it leaves the body, a thin neck, and a heavy round end. */
internal fun limb(from: Offset, angle: Float, long: Float, wide: Float, end: Float, neck: Float): Path = Path().apply {
    val c = cos(angle); val s = sin(angle); fun p(a: Float, n: Float) = Offset(from.x + c * a - s * n, from.y + s * a + c * n)
    fun curve(x: Offset, y: Offset, z: Offset) = cubicTo(x.x, x.y, y.x, y.y, z.x, z.y)
    p(0f, -wide).let { moveTo(it.x, it.y) }
    curve(p(long * 0.12f, -wide * 0.35f), p(long * 0.3f, -neck), p(long * 0.55f, -neck)); curve(p(long - end * 1.2f, -neck), p(long - end * 0.8f, -end), p(long, -end))
    curve(p(long + end * 1.3f, -end), p(long + end * 1.3f, end), p(long, end))
    curve(p(long - end * 0.8f, end), p(long - end * 1.2f, neck), p(long * 0.55f, neck)); curve(p(long * 0.3f, neck), p(long * 0.12f, wide * 0.35f), p(0f, wide)); close()
}

/** Goo with some body to it: its shadow, its dark side, and the light side a little towards the light. */
internal fun DrawScope.thick(shapes: List<Path>, light: Brush, u: Float, alpha: Float = 1f) {
    translate(0f, u * 0.07f) { for (p in shapes) drawPath(p, Color.Black, 0.16f * alpha) }
    for (p in shapes) drawPath(p, DEEP, alpha)
    translate(-u * 0.012f, -u * 0.032f) { for (p in shapes) drawPath(p, light, alpha) }
}
