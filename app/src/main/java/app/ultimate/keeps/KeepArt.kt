package app.ultimate.keeps

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.ultimate.core.motionOn
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The colours of the sky with the sun at a height, top then horizon. */
object SkyColors {
    private class Stop(val h: Double, val top: Long, val low: Long)
    private val stops = listOf(Stop(-18.0, 0xFF050819, 0xFF141B3F), Stop(-9.0, 0xFF0C1437, 0xFF3A2F6B), Stop(-3.0, 0xFF232A66, 0xFFE0665E), Stop(2.0, 0xFF4C68B8, 0xFFFFA05C),
        Stop(10.0, 0xFF4B93DE, 0xFFFFD9A0), Stop(25.0, 0xFF2F86DE, 0xFFB5DEFF), Stop(60.0, 0xFF1F74D4, 0xFF93CDFF))
    fun at(h: Double): Pair<Color, Color> {
        val b = stops.firstOrNull { it.h >= h } ?: stops.last(); val a = stops.lastOrNull { it.h <= h } ?: stops.first(); if (a === b) return Color(a.top) to Color(a.low)
        val t = ((h - a.h) / (b.h - a.h)).toFloat(); return lerp(Color(a.top), Color(b.top), t) to lerp(Color(a.low), Color(b.low), t)
    }
}

private fun rnd(seed: Long, i: Int): Float { val x = sin((seed % 9973) * 12.9898 + i * 78.233) * 43758.5453; return (x - kotlin.math.floor(x)).toFloat() }
private val HEART = Color(0xFFFF5C7A)

/**
 * A moment as a picture, [s] seconds in: the sky as it was at that hour and place with the moon as it was, and an orb that beats at your heart rate then. A ring
 * around it is the sound, [played] of it so far lit. With no heart rate it only breathes.
 */
internal fun DrawScope.keepFrame(k: Keepsake, zone: ZoneId, s: Float, played: Float = 0f, warmth: Float = 0f, orb: Float = 0.5f) {
    val h = SkyMath.height(k, zone); val (top, low) = SkyColors.at(h); val w = size.width; val t = size.height; val u = minOf(w, t)
    drawRect(Brush.verticalGradient(listOf(top, lerp(top, low, 0.45f), low), endY = t * 0.86f))
    val dark = ((-h - 4) / 8).coerceIn(0.0, 1.0).toFloat()
    if (dark > 0f) repeat(70) { i ->
        val tw = 0.55f + 0.45f * sin(s * (0.6f + rnd(k.at, i + 400)) + i)
        drawCircle(Color.White.copy(alpha = dark * tw * (0.35f + 0.6f * rnd(k.at, i + 200))), u * (0.0018f + 0.0035f * rnd(k.at, i + 300)), Offset(w * rnd(k.at, i), t * 0.72f * rnd(k.at, i + 100)))
    }
    if (h > -5) { val at = Offset(w * (0.22f + 0.56f * rnd(k.at, 7)), t * (0.74f - 0.62f * (h / 60).coerceIn(-0.05, 1.0).toFloat())); val c = lerp(Color(0xFFFFB45E), Color(0xFFFFF6DC), (h / 20).coerceIn(0.0, 1.0).toFloat())
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.75f), c.copy(alpha = 0f)), at, u * 0.42f), u * 0.42f, at); drawCircle(c, u * 0.045f, at) }
    if (h < 1) moon(SkyMath.moon(k.at), Offset(w * if (orb < 0f) 0.5f else 0.8f, t * 0.17f), u * 0.052f, top)
    // Three hills, darker as they come closer.
    repeat(3) { i ->
        val base = t * (0.76f + 0.075f * i); val p = Path().apply { moveTo(0f, t); var x = 0f; while (x <= w + 8f) { val a = x / w * 2 * PI.toFloat()
            lineTo(x, base - t * 0.05f * (sin(a * (0.7f + rnd(k.at, 20 + i)) + 6.28f * rnd(k.at, 30 + i)) + 0.4f * sin(a * (2f + 1.5f * rnd(k.at, 40 + i))))); x += maxOf(4f, w / 90) }; lineTo(w, t); close() }
        drawPath(p, lerp(lerp(low, top, 0.55f), Color(0xFF060914), 0.45f + 0.2f * i))
    }
    // Only the sky, for a page of the journal.
    if (orb < 0f) return
    // ---- the orb
    val mid = Offset(w / 2, t * orb); val rate = k.bpm; val p = if (rate != null) s * rate / 60f else 0f; val now = p - kotlin.math.floor(p)
    val beat = if (rate != null) SkyMath.beat(now) else 0.35f + 0.35f * sin(s * 1.3f)
    val r = u * 0.135f * (1f + (0.07f + 0.05f * warmth) * beat); val tint = if (rate != null) HEART else lerp(Color(0xFF7FE8FF), low, 0.25f)
    if (rate != null) repeat(3) { i -> val g = (now + i) / 3f; drawCircle(tint.copy(alpha = (1f - g) * (1f - g) * (0.45f + 0.35f * warmth)), r * (1.05f + 1.7f * g), mid, style = Stroke(u * 0.007f * (1.3f - g))) }
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.5f + 0.25f * beat), tint.copy(alpha = 0f)), mid, r * 2.5f), r * 2.5f, mid)
    if (k.levels.isNotEmpty()) { val n = 72; repeat(n) { i -> val v = k.levels[i * k.levels.size / n] / 100f; val a = i / n.toFloat() * 2 * PI.toFloat() - PI.toFloat() / 2; val d = Offset(cos(a), sin(a)); val lit = i / n.toFloat() < played
        drawLine(if (lit) Color.White else Color.White.copy(alpha = 0.5f), mid + d * (r * 1.32f), mid + d * (r * (1.36f + 0.62f * v)), u * 0.007f, StrokeCap.Round) } }
    drawCircle(Brush.radialGradient(listOf(lerp(tint, Color.White, 0.75f), tint, lerp(tint, Color(0xFF240A3A), 0.6f)), mid - Offset(r * 0.3f, r * 0.38f), r * 1.55f), r, mid)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0f)), mid - Offset(r * 0.36f, r * 0.45f), r * 0.42f), r * 0.42f, mid - Offset(r * 0.36f, r * 0.45f))
    drawCircle(Color.White.copy(alpha = 0.35f), r, mid, style = Stroke(u * 0.0035f))
}

/** The moon, lit as it was: growing from the right, shrinking to the left. */
private fun DrawScope.moon(p: Float, at: Offset, r: Float, sky: Color) {
    val c = Color(0xFFF6F1DC); val lit = (1 - cos(2 * PI.toFloat() * p)) / 2
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.35f * lit), c.copy(alpha = 0f)), at, r * 3.6f), r * 3.6f, at)
    drawCircle(lerp(sky, c, 0.10f), r, at)
    if (lit < 0.02f) return
    val edge = cos(2 * PI.toFloat() * p); val side = if (p < 0.5f) 1f else -1f; val n = 40
    drawPath(Path().apply {
        for (i in 0..n) { val y = -1f + 2f * i / n; val x = kotlin.math.sqrt(1 - y * y) * side; if (i == 0) moveTo(at.x + r * x, at.y + r * y) else lineTo(at.x + r * x, at.y + r * y) }
        for (i in n downTo 0) { val y = -1f + 2f * i / n; lineTo(at.x + r * kotlin.math.sqrt(1 - y * y) * side * edge, at.y + r * y) }
        close()
    }, c)
}

/** The picture, alive while [live]. */
@Composable
fun KeepArt(k: Keepsake, modifier: Modifier = Modifier, live: Boolean = true, played: () -> Float = { 0f }, warmth: () -> Float = { 0f }, orb: Float = 0.5f) {
    val zone = remember { ZoneId.systemDefault() }; var s by remember { mutableFloatStateOf(0.1f) }; val go = live && motionOn()
    if (go) LaunchedEffect(k.at) { var from = 0L; while (true) withFrameNanos { if (from == 0L) from = it; s = 0.1f + (it - from) / 1e9f } }
    Canvas(modifier) { keepFrame(k, zone, s, played(), warmth(), orb) }
}

/** The screen's light gathers and falls into the helper at [to], [p] from 0 to 1. In the colours of the sky right now. */
internal fun DrawScope.gather(p: Float, to: Offset, r: Float, a: Color, b: Color, seed: Long) {
    val ease = p * p * (3 - 2 * p)
    repeat(5) { i ->
        val g = ((p * 1.35f) - i * 0.07f).coerceIn(0f, 1f); val e = g * g * (3 - 2 * g); if (g <= 0f || g >= 1f) return@repeat
        val l = to.x * e + 0f; val tt = to.y * e; val rr = size.width + (to.x - size.width) * e; val bb = size.height + (to.y - size.height) * e; val q = 60f * (1 - e) + r * e
        drawRoundRect(lerp(a, b, i / 4f).copy(alpha = 0.75f * (1 - i * 0.15f) * minOf(1f, g * 8f)), Offset(l - r * e, tt - r * e), Size(rr - l + 2 * r * e, bb - tt + 2 * r * e), androidx.compose.ui.geometry.CornerRadius(q, q), style = Stroke((14f - 2f * i) * (1f - 0.6f * e)))
    }
    repeat(46) { i ->
        val late = 0.35f * rnd(seed, i); val g = ((p - late) / (1f - late)).coerceIn(0f, 1f); if (g <= 0f || g >= 1f) return@repeat; val e = g * g * g
        val from = Offset(size.width * rnd(seed, i + 100), size.height * rnd(seed, i + 200)); val d = to - from; val bend = Offset(-d.y, d.x) * (0.28f * (rnd(seed, i + 300) - 0.5f) * sin(g * PI.toFloat()) * 2)
        drawCircle(lerp(lerp(a, b, rnd(seed, i + 400)), Color.White, 0.45f).copy(alpha = (0.2f + 0.8f * sin(g * PI.toFloat()))), (3f + 7f * rnd(seed, i + 500)) * (1f - 0.5f * e), from + d * e + bend)
    }
    val end = ((ease - 0.8f) / 0.2f).coerceIn(0f, 1f); if (end > 0f) drawCircle(Color.White.copy(alpha = 0.7f * (1 - end)), r * (1f + 1.6f * end), to, style = Stroke(6f * (1 - end) + 1f))
}

/** The moment as a picture to send. Where it was is on it only as the name you gave the place. */
object KeepCard {
    const val W = 1080; const val H = 1350
    fun draw(k: Keepsake, when_: String, lines: List<String>, zone: ZoneId = ZoneId.systemDefault()): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val img = b.asImageBitmap()
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(img), Size(W.toFloat(), H.toFloat())) { keepFrame(k, zone, if (k.bpm != null) 0.1f * 60 / k.bpm else 0.6f, orb = 0.4f) }
        val c = android.graphics.Canvas(img.asAndroidBitmap()); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textAlign = Paint.Align.CENTER; setShadowLayer(12f, 0f, 2f, 0x99000000.toInt()) }
        fun line(s: String, y: Float, size: Float, bold: Boolean, alpha: Int) { p.textSize = size; p.typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL); p.alpha = alpha
            val fit = p.measureText(s); if (fit > W - 120) p.textSize = maxOf(30f, size * (W - 120) / fit); c.drawText(android.text.TextUtils.ellipsize(s, android.text.TextPaint(p), W - 120f, android.text.TextUtils.TruncateAt.END).toString(), W / 2f, y, p) }
        var y = H - 90f - 58f * lines.size; if (k.note.isNotBlank()) { line("\u201c${k.note}\u201d", y - 78, 58f, true, 255) }
        line(when_, y, 46f, k.note.isBlank(), 245); lines.forEach { y += 58; line(it, y, 38f, false, 215) }
        return b
    }
}
