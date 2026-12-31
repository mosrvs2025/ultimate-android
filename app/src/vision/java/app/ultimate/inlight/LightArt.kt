package app.ultimate.inlight

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.ultimate.core.motionOn
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal val Motif.shapes get() = when (this) { Motif.Stars -> listOf(Shape.Spiral, Shape.Dots); Motif.Veils -> listOf(Shape.Waves, Shape.Rays); Motif.Waves -> listOf(Shape.Waves); Motif.Petals -> listOf(Shape.Petals); Motif.Rings -> listOf(Shape.Tunnel, Shape.Rings); Motif.Embers -> listOf(Shape.Dots); Motif.Drops -> listOf(Shape.Rings); Motif.Breath -> listOf(Shape.Rings, Shape.Petals); Motif.Dial -> listOf(Shape.Rays, Shape.Rings) }

/** A picture that turns slowly, at the pace of breathing. Still when the phone wants no motion. */
@Composable internal fun Moving(shapes: List<Shape>, inks: List<Color>, modifier: Modifier, strength: Float = 1f) { var t by remember { mutableFloatStateOf(3f) }; val moves = motionOn()
    LaunchedEffect(moves) { if (moves) { val from = withFrameNanos { it } - (t * 1e9).toLong(); while (true) withFrameNanos { t = (it - from) / 1e9f } } }
    Canvas(modifier) { vision(shapes, inks, t, strength) } }

/** The same as a picture to keep. */
internal fun picture(shapes: List<Shape>, inks: List<Color>, side: Int = 1_200): Bitmap { val b = ImageBitmap(side, side); CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(b), Size(side.toFloat(), side.toFloat())) { drawRect(Color(0xFF05040C)); vision(shapes, inks, 3f, 1f) }; return b.asAndroidBitmap() }

internal fun DrawScope.vision(shapes: List<Shape>, inks: List<Color>, t: Float, strength: Float) { val col = inks.ifEmpty { listOf(Color(0xFF8FB8FF)) }; val r = size.minDimension / 2; val breath = Breath.full(t.toDouble()).toFloat()
    drawCircle(Brush.radialGradient(listOf(col[0].copy(alpha = 0.30f * strength), Color.Transparent), center, r * (1.1f + 0.15f * breath)), r * 1.3f)
    shapes.take(3).ifEmpty { listOf(Shape.Petals) }.forEachIndexed { k, s -> rotate(t * (if (k % 2 == 0) 2.2f else -1.6f)) { one(s, { i -> col[(i + k) % col.size] }, r * (1f - 0.04f * k), t, breath, strength * (if (k == 0) 0.9f else 0.6f)) } } }

private fun DrawScope.glow(p: Path, c: Color, w: Float, a: Float) { drawPath(p, c.copy(alpha = a * 0.16f), style = Stroke(w * 5), blendMode = BlendMode.Plus); drawPath(p, c.copy(alpha = a.coerceIn(0f, 1f)), style = Stroke(w), blendMode = BlendMode.Plus) }
private fun at(c: Offset, r: Float, a: Double) = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
private fun ring(c: Offset, r: Float, n: Int, turn: Double) = Path().apply { for (i in 0 until n) at(c, r, turn + 2 * PI * i / n).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }; close() }

private fun DrawScope.one(s: Shape, ink: (Int) -> Color, r: Float, t: Float, breath: Float, a: Float) { val c = center; val w = r * 0.011f; val deep = (t * 0.07f) % 1f
    when (s) {
        Shape.Spiral -> for (arm in 0 until 8) glow(Path().apply { for (i in 0..90) { val q = i / 90f; at(c, r * 0.03f + r * 0.95f * q.pow(1.35f), 2 * PI * arm / 8 + q * (4.2 + 0.5 * breath)).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }, ink(arm), w, a * 0.8f)
        Shape.Tunnel -> for (i in 0 until 13) { val q = (i + deep) / 13f; val z = r * 0.02f + r * 1.05f * q * q; glow(ring(c, z, 6, q * 2.4), ink(i), w * (0.4f + 1.4f * q), a * (0.25f + 0.75f * q) * minOf(1f, (1f - q) * 6)) }
        Shape.Rings -> for (i in 0 until 9) { val q = (i + deep) / 9f; val e = a * minOf(1f, (1f - q) * 4) * minOf(1f, q * 5); drawCircle(ink(i).copy(alpha = e * 0.14f), r * q, c, style = Stroke(w * 6), blendMode = BlendMode.Plus); drawCircle(ink(i).copy(alpha = e * 0.85f), r * q, c, style = Stroke(w), blendMode = BlendMode.Plus) }
        Shape.Honey -> { val d = r * 0.15f; for (y in -6..6) for (x in -6..6) { val p = Offset(c.x + (x + (y and 1) * 0.5f) * d * 1.732f, c.y + y * d * 1.5f); val f = (p - c).getDistance() / r; if (f < 0.96f) glow(ring(p, d * (0.55f + 0.4f * f), 6, PI / 6), ink((f * 4 + t * 0.12f).toInt()), w * 0.8f, a * (1f - f * 0.6f)) } }
        Shape.Grid -> for (i in 1 until 9) for (k in 0 until 24) if ((i + k) % 2 == 0) { val r1 = r * (i / 9f).pow(1.5f); val r2 = r * ((i + 1) / 9f).pow(1.5f); val a1 = 2 * PI * k / 24; val a2 = 2 * PI * (k + 1) / 24; drawPath(Path().apply { at(c, r1, a1).let { moveTo(it.x, it.y) }; listOf(at(c, r2, a1), at(c, r2, a2), at(c, r1, a2)).forEach { lineTo(it.x, it.y) }; close() }, ink(i).copy(alpha = a * 0.55f), blendMode = BlendMode.Plus) }
        Shape.Rays -> for (i in 0 until 36) { val long = 0.72f + 0.24f * sin(i * 2.4f + t * 0.3f); drawLine(Brush.radialGradient(listOf(ink(i).copy(alpha = a), Color.Transparent), c, r * long), at(c, r * 0.10f, 2 * PI * i / 36), at(c, r * long, 2 * PI * i / 36), w * (if (i % 3 == 0) 2.6f else 1.2f), blendMode = BlendMode.Plus) }
        Shape.Petals -> for (k in 0 until 3) { val n = 6 * (k + 1); val z = r * (0.34f + 0.27f * k) * (0.94f + 0.06f * breath); for (i in 0 until n) { val m = 2 * PI * (i + k * 0.5) / n; val tip = at(c, z, m); val side = z * (if (k == 0) 0.62f else 0.70f); val half = PI / n * 1.15; glow(Path().apply { moveTo(c.x, c.y); at(c, side, m - half).let { quadraticTo(it.x, it.y, tip.x, tip.y) }; at(c, side, m + half).let { quadraticTo(it.x, it.y, c.x, c.y) } }, ink(k + i % 2), w * 0.8f, a * 0.75f) } }
        Shape.Waves -> for (i in -7..7) glow(Path().apply { for (k in 0..60) { val x = -1f + 2f * k / 60; val y = i / 7.5f + 0.085f * sin(x * 7f + i * 0.55f + t * 0.35f) + 0.04f * sin(x * 13f - t * 0.2f); val h = sqrt(maxOf(0f, 1f - x * x)); val o = Offset(c.x + x * r, c.y + y * h * r); if (k == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }, ink(i + 7), w, a * (1f - 0.07f * kotlin.math.abs(i)))
        Shape.Dots -> for (i in 1..220) { val f = sqrt(i / 220f); val p = at(c, r * 0.97f * f, i * 2.399963 + 0.05 * sin(t * 0.2 + i)); val e = 0.5f + 0.5f * sin(i * 1.7f + t * 0.5f); drawCircle(ink(i).copy(alpha = a * 0.10f), w * (2.5f + 4f * e), p, blendMode = BlendMode.Plus); drawCircle(ink(i).copy(alpha = a * (0.35f + 0.65f * e)), w * (0.5f + 1.1f * e), p, blendMode = BlendMode.Plus) }
        Shape.Lines -> for (i in 1..6) glow(Path().apply { val n = 12 + 6 * (i % 3); for (k in 0..n * 2) { val z = r * i / 6.3f * (if (k % 2 == 0) 1f else 0.78f); at(c, z, PI * k / n + i * 0.2).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }, ink(i), w, a * 0.85f)
        Shape.Eyes -> for (k in 0 until 2) for (i in 0 until 6 * (k + 1)) rotate(360f * i / (6 * (k + 1)) + k * 15, c) { val o = Offset(c.x, c.y - r * (0.38f + 0.36f * k)); val h = r * 0.13f; glow(Path().apply { moveTo(o.x - h, o.y); quadraticTo(o.x, o.y - h, o.x + h, o.y); quadraticTo(o.x, o.y + h, o.x - h, o.y) }, ink(k), w, a); drawCircle(ink(k + 1).copy(alpha = a * 0.9f), h * (0.28f + 0.05f * breath), o, blendMode = BlendMode.Plus) }
    } }
