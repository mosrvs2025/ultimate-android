package app.ultimate.episode

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.ultimate.journal.SkyMap
import app.ultimate.journal.mood
import app.ultimate.keeps.Keepsake
import app.ultimate.keeps.keepFrame
import app.ultimate.shift.ShiftMath
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val INKS = listOf(Color(0xFF5DE4C7), Color(0xFFFFB454), Color(0xFFB79BFF), Color(0xFF7FB8FF), Color(0xFFFF8FA3), Color(0xFFA5E075))
internal fun ease(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }
/** From 0 to 1 between [a] and [b] seconds. */
internal fun ramp(s: Float, a: Float, b: Float) = ease((s - a) / (b - a))

/**
 * Draws a scene [s] seconds into its [long] seconds, at any size: small while you look at it, full size when it is filmed, and the same both times.
 * One for each scene, because it keeps what it worked out.
 */
internal class SceneArt(private val scene: Scene, private val zone: ZoneId, private val bold: Typeface, private val plain: Typeface, picture: Bitmap? = null) {
    private val image = picture?.asImageBitmap(); private val texts = HashMap<String, StaticLayout>()
    private fun clock(at: Long) = DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(Instant.ofEpochMilli(at).atZone(zone))

    fun draw(d: DrawScope, s: Float, long: Float) = with(d) {
        when (scene) {
            is Scene.Open -> open(scene, s, long); is Scene.Way -> way(scene, s, long); is Scene.Steps -> steps(scene, s, long); is Scene.Kept -> kept(scene, s)
            is Scene.Picture -> picture(scene, s, long); is Scene.Written -> written(scene, s); is Scene.End -> end(scene, s, long) }
        // Every scene comes out of the dark and goes back into it.
        val dark = maxOf(1 - ramp(s, 0f, 0.4f), ramp(s, long - 0.35f, long)); if (dark > 0.004f) drawRect(Color.Black.copy(alpha = dark))
    }

    private fun DrawScope.words(t: String, size: Float, y: Float, alpha: Float, strong: Boolean = true, wide: Float = 0.84f, middle: Boolean = true, color: Color = Color.White) {
        if (t.isEmpty() || alpha <= 0.004f) return; val px = this.size.width * size; val w = (this.size.width * wide).toInt()
        val l = texts.getOrPut("$t|$px|$w|$strong") { StaticLayout.Builder.obtain(t, 0, t.length, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = px; typeface = if (strong) bold else plain }, w).setAlignment(if (middle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.12f).setIncludePad(false).build() }
        l.paint.color = android.graphics.Color.argb((255 * alpha.coerceIn(0f, 1f) * color.alpha).toInt(), (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt()); l.paint.setShadowLayer(px * 0.22f, 0f, px * 0.05f, android.graphics.Color.argb((150 * alpha.coerceIn(0f, 1f)).toInt(), 0, 0, 0))
        drawContext.canvas.nativeCanvas.apply { save(); translate((this@words.size.width - w) / 2f, y * this@words.size.height - l.height / 2f); l.draw(this); restore() }
    }
    private fun DrawScope.shade(from: Float, deep: Float = 0.75f) = drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = deep)), size.height * from, size.height))

    /** The sky of that morning, with an hour of it going by. */
    private fun DrawScope.open(x: Scene.Open, s: Float, long: Float) { val go = s / long
        keepFrame(Keepsake(x.at - ((1 - go) * 55 * 60_000).toLong()), zone, s, orb = -1f)
        drawRect(Color.Black.copy(alpha = 0.18f)); val up = 1 - ramp(s, 0.5f, 1.5f)
        words(x.title, 0.135f, 0.40f + 0.02f * up, 1 - up); words(x.sub, 0.05f, 0.475f + 0.02f * up, ramp(s, 1f, 2f) * 0.9f, strong = false) }

    /** The way you went as a ribbon of light, turning slowly, while the count climbs. */
    private fun DrawScope.way(x: Scene.Way, s: Float, long: Float) { val p = x.walked.dots; val w = size.width; val h = size.height; drawRect(Brush.verticalGradient(listOf(Color(0xFF060A1C), Color(0xFF111A3E), Color(0xFF1C1440))))
        val go = ramp(s, 0.6f, long - 1.6f); val a = 0.5 + s * 0.16; val c = cos(a); val q = sin(a); val mx = (p.minOf { it.x } + p.maxOf { it.x }) / 2; val my = (p.minOf { it.y } + p.maxOf { it.y }) / 2; val wide = p.maxOf { hypot(it.x - mx, it.y - my) }.coerceAtLeast(5f); val k = w * 0.42 / wide; val t0 = p.first().at; val all = (p.last().at - t0).coerceAtLeast(1)
        fun at(px: Float, py: Float, up: Double): Offset { val i = (px - mx) * c - (py - my) * q; val j = (px - mx) * q + (py - my) * c; return Offset((w / 2 + i * k).toFloat(), (h * 0.60 - j * k * 0.42 - up * h * 0.26).toFloat()) }
        for (i in -5..5) { val g = i / 5f * wide * 1.15f; val e = wide * 1.15f; val dim = INKS[0].copy(alpha = 0.10f); drawLine(dim, at(mx + g, my - e, 0.0), at(mx + g, my + e, 0.0), w * 0.002f); drawLine(dim, at(mx - e, my + g, 0.0), at(mx + e, my + g, 0.0), w * 0.002f) }
        val now = t0 + (all * go).toLong(); val step = (p.size / 900).coerceAtLeast(1); var last: Offset? = null; var ink = INKS[0]
        for (i in p.indices step step) { val d = p[i]; if (d.at > now) break; val o = at(d.x, d.y, (d.at - t0).toDouble() / all); ink = if (d.ink < 0) Color(0xFF8A93A8) else INKS[d.ink % INKS.size]; last?.let { drawLine(ink.copy(alpha = 0.18f), it, o, w * 0.022f, StrokeCap.Round); drawLine(ink, it, o, w * 0.0065f, StrokeCap.Round) }; last = o }
        last?.let { drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.85f), Color.Transparent), it, w * 0.07f), w * 0.07f, it); drawCircle(Color.White, w * 0.012f, it) }
        words("${Math.round(x.number * go)}", 0.27f, 0.17f, ramp(s, 0.3f, 1f)); words(x.what, 0.055f, 0.262f, ramp(s, 0.6f, 1.3f) * 0.9f, strong = false); words("a guess, from how it felt", 0.031f, 0.92f, ramp(s, 1.2f, 2f) * 0.55f, strong = false) }

    /** Every quarter of an hour as a tower, lit as you walked it. */
    private fun DrawScope.steps(x: Scene.Steps, s: Float, long: Float) { val w = size.width; val h = size.height; keepFrame(Keepsake(x.at), zone, s, orb = -1f); drawRect(Color.Black.copy(alpha = 0.35f)); val go = ramp(s, 0.5f, long - 1.8f)
        val bars = x.minutes.chunked(maxOf(5, x.minutes.size / 28 + 1)).map { it.sum() / it.size.toFloat() }; val top = bars.maxOrNull()?.coerceAtLeast(1f) ?: 1f; val each = w * 0.84f / bars.size.coerceAtLeast(1)
        bars.forEachIndexed { i, v -> val t = ease(go * (bars.size + 4) / 4f - i / 4f); if (t > 0f) { val b = h * 0.30f * (0.03f + 0.97f * v / top) * t; val l = w * 0.08f + i * each; val c = lerp(INKS[3], INKS[0], v / top); drawRect(Brush.verticalGradient(listOf(c, c.copy(alpha = 0.25f)), h * 0.80f - b, h * 0.80f), Offset(l + each * 0.12f, h * 0.80f - b), Size(each * 0.76f, b)) } }
        words(ShiftMath.num(Math.round(x.number * go)), 0.21f, 0.23f, ramp(s, 0.3f, 1f)); words(x.what, 0.055f, 0.312f, ramp(s, 0.6f, 1.3f) * 0.9f, strong = false) }

    private fun DrawScope.kept(x: Scene.Kept, s: Float) { keepFrame(x.k, zone, s, warmth = 0.4f, orb = 0.40f); shade(0.5f); words(x.k.note.ifBlank { "A moment you kept" }.take(120), 0.068f, 0.73f, ramp(s, 0.6f, 1.4f)); words(listOf(clock(x.at), x.k.place, x.k.song.orEmpty()).filter { it.isNotBlank() }.joinToString("  \u00b7  "), 0.038f, 0.84f, ramp(s, 1.1f, 1.9f) * 0.8f, strong = false) }

    /** A photo fills the frame and drifts; one of the wrong shape sits on its own blur of colour instead of losing its edges. */
    private fun DrawScope.picture(x: Scene.Picture, s: Float, long: Float) { val i = image; drawRect(Color(0xFF05070F)); if (i != null) { val w = size.width; val h = size.height; val fill = maxOf(w / i.width, h / i.height); val fit = minOf(w / i.width, h / i.height); val go = 1.02f + 0.08f * s / long
            fun put(k: Float, alpha: Float) { val iw = i.width * k; val ih = i.height * k; drawImage(i, IntOffset.Zero, IntSize(i.width, i.height), IntOffset(((w - iw) / 2).toInt(), ((h - ih) / 2).toInt()), IntSize(iw.toInt(), ih.toInt()), alpha, filterQuality = FilterQuality.Medium) }
            if (fill / fit > 1.45f) { put(fill * 1.3f, 0.22f); put(fit * go, 1f) } else clipRect { put(fill * go, 1f) } }
        shade(0.72f, 0.6f); words(clock(x.at), 0.042f, 0.93f, ramp(s, 0.4f, 1f) * 0.85f, strong = false) }

    /** Your words come a few at a time, at the pace of reading. */
    private fun DrawScope.written(x: Scene.Written, s: Float) { keepFrame(Keepsake(x.at), zone, s, orb = -1f); drawRect(Color.Black.copy(alpha = 0.42f)); val n = ((s - 0.6f) * 26).toInt().coerceIn(0, x.words.length); val c = mood(x.page.mood)
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.5f), Color.Transparent), Offset(size.width / 2, size.height * 0.24f), size.width * 0.16f), size.width * 0.16f, Offset(size.width / 2, size.height * 0.24f)); drawCircle(lerp(c, Color.White, 0.5f), size.width * 0.018f, Offset(size.width / 2, size.height * 0.24f))
        // The hidden rest keeps its room, so lines never jump.
        val t = android.text.SpannableString(x.words).apply { setSpan(android.text.style.ForegroundColorSpan(0), n, length, 0) }; val px = size.width * 0.064f; val w = (size.width * 0.8f).toInt()
        val l = StaticLayout.Builder.obtain(t, 0, t.length, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = px; typeface = plain; color = -1 }, w).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.3f).build()
        drawContext.canvas.nativeCanvas.apply { save(); translate((size.width - w) / 2f, size.height * 0.5f - l.height / 2f); l.draw(this); restore() } }

    /** The month's stars, and today's lights up last. */
    private fun DrawScope.end(x: Scene.End, s: Float, long: Float) { val w = size.width; val h = size.height; keepFrame(Keepsake(x.at), zone, s, orb = -1f); drawRect(Color(0xFF050818).copy(alpha = 0.55f)); val m = YearMonth.from(x.day); val st = SkyMap.stars(x.month, m, zone); val go = ramp(s, 0.3f, long - 2f) * st.size
        withTransform({ translate(0f, h * 0.12f) }) { fun at(i: Int) = Offset(w * (0.06f + 0.88f * st[i].x), h * 0.42f * st[i].y)
            for (i in 1 until st.size) { val t = (go - i).coerceIn(0f, 1f); if (t > 0) drawLine(mood(st[i].mood).copy(alpha = 0.4f), at(i - 1), at(i - 1) + (at(i) - at(i - 1)) * t, w * 0.003f, StrokeCap.Round) }
            st.indices.forEach { i -> val t = (go - i).coerceIn(0f, 1f); if (t > 0) { val today = st[i].day == x.day.dayOfMonth; val c = mood(st[i].mood); val r = w * (0.008f + 0.007f * st[i].big) * t * if (today) 1.7f + 0.2f * sin(s * 4) else 1f; drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.6f), Color.Transparent), at(i), r * 5), r * 5, at(i)); drawCircle(lerp(c, Color.White, 0.6f), r, at(i)) } } }
        words(x.title, 0.085f, 0.70f, ramp(s, 1f, 2f)) }

    companion object {
        const val W = 720; const val H = 1280
        fun paint(into: Bitmap, a: SceneArt, s: Float, long: Float) = CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(into.asImageBitmap()), Size(into.width.toFloat(), into.height.toFloat())) { a.draw(this, s, long) }
    }
}
