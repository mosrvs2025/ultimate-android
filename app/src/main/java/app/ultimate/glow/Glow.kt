package app.ultimate.glow

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** What plays when the phone is plugged in. */
enum class GlowStyle(val label: String, val blurb: String) {
    Electric("Electric", "Bolts race up both sides, collide at the top, and the current keeps running"),
    Pulse("Pulse", "Light climbs both sides, meets at the top and breathes"),
    Comet("Comets", "Two comets chase each other around the edge"),
    Liquid("Liquid", "Fills up to your real battery level"),
    Storm("Lightning", "Sparks crackle along the edge"),
    Aurora("Aurora", "Slow curtains of colour"),
    Embers("Embers", "Sparks rise from the charger"),
}

enum class GlowColor(val label: String, val colors: List<Color>) {
    Level("By battery", emptyList()),
    Ocean("Ocean", listOf(Color(0xFF39D0C3), Color(0xFF4F8DFF), Color(0xFF8E7CFF))),
    Sunset("Sunset", listOf(Color(0xFFFFB347), Color(0xFFFF5E7E), Color(0xFFB04CFF))),
    Neon("Neon", listOf(Color(0xFFFF2FD0), Color(0xFF7B5CFF), Color(0xFF19E3FF))),
    Gold("Gold", listOf(Color(0xFFFFE7A3), Color(0xFFFFB800), Color(0xFFFF7A00))),
    Rainbow("Rainbow", listOf(Color(0xFFFF5252), Color(0xFFFFC23C), Color(0xFF4BE37A), Color(0xFF35B6FF), Color(0xFFB266FF)));

    fun at(level: Int): List<Color> = if (this != Level) colors else when {
        level <= 20 -> listOf(Color(0xFFFF5A4F), Color(0xFFFF9A3D))
        level <= 60 -> listOf(Color(0xFFFFC24A), Color(0xFF8EE36B))
        else -> listOf(Color(0xFF4BE39A), Color(0xFF39D0C3))
    }
}

data class GlowChoice(val on: Boolean = true, val style: GlowStyle = GlowStyle.Electric, val color: GlowColor = GlowColor.Ocean, val seconds: Int = 6, val locked: Boolean = true, val stay: Boolean = true, val feel: Boolean = true, val sound: Boolean = true, /** The same light in red, running out, at 50, 20, 10 and 5 percent. */ val low: Boolean = true, /** Waves when Wi-Fi comes or goes. */ val link: Boolean = true, /** Over the lock screen it stays until the charger comes out, instead of [seconds]. */ val hold: Boolean = true) {
    companion object {
        private fun p(c: Context) = c.getSharedPreferences("glow", Context.MODE_PRIVATE)
        fun load(c: Context) = p(c).run { val d = GlowChoice(); GlowChoice(getBoolean("on", d.on), GlowStyle.entries.firstOrNull { it.name == getString("style", null) } ?: d.style, GlowColor.entries.firstOrNull { it.name == getString("color", null) } ?: d.color, getInt("seconds", d.seconds).coerceIn(3, 15), getBoolean("locked", d.locked), getBoolean("stay", d.stay), getBoolean("feel", d.feel), getBoolean("sound", d.sound), getBoolean("low", d.low), getBoolean("link", d.link), getBoolean("hold", d.hold)) }
        fun save(c: Context, g: GlowChoice) = p(c).edit().putBoolean("on", g.on).putString("style", g.style.name).putString("color", g.color.name).putInt("seconds", g.seconds).putBoolean("locked", g.locked).putBoolean("stay", g.stay).putBoolean("feel", g.feel).putBoolean("sound", g.sound).putBoolean("low", g.low).putBoolean("link", g.link).putBoolean("hold", g.hold).apply()
    }
}

/** The numbers behind it. Pure. */
object GlowMath {
    /** In over the first half second, out over the last. */
    fun fade(s: Float, total: Float): Float = smooth(minOf(s / 0.5f, (total - s) / 0.8f))
    /** When the two bolts of Electric meet, and the surges after it: when, and how strong. Far enough apart not to strobe. */
    const val STRIKE = 0.42f
    val SURGES = listOf(STRIKE to 1f, 0.86f to 0.75f, 1.32f to 0.55f)
    /** Electric is there at once, and its current dies slowly over the last third. */
    fun current(s: Float, total: Float): Float = smooth((total - s) / (total * 0.35f))
    /** A crooked line, -1..1: big bends with small ones on top. [n] is which bolt it is; the same [n] always looks the same. */
    fun jag(i: Int, n: Int, k: Int): Float { val a = rnd(n * 31 + i / 3, k); val b = rnd(n * 31 + i / 3 + 1, k); return (a + (b - a) * (i % 3) / 3f - 0.5f) * 1.3f + (rnd(n * 17 + i, k + 50) - 0.5f) * 0.7f }
    fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    /** How far up both sides the light has climbed, 0 at the charger to 1 at the top. */
    fun climb(s: Float) = 1f - (1f - (s / 1.5f).coerceIn(0f, 1f)).let { it * it * it }
    /** One slow breath every three seconds, 0..1. */
    fun breath(s: Float) = (1f - kotlin.math.cos(s * 2 * PI.toFloat() / 3f)) / 2f
    /** The quiet glow is bright up to where the battery is, and faint above. [high] is how far up the screen. */
    fun lit(high: Float, level: Int) = 0.22f + 0.78f * smooth((level / 100f - high) / 0.06f + 0.5f)
    /** The same scatter every time for the same [i] and [k]. */
    fun rnd(i: Int, k: Int): Float { val x = sin(i * 127.1f + k * 311.7f) * 43758.547f; return x - kotlin.math.floor(x) }
    fun until(ms: Long): String? { val m = (ms / 60_000).toInt(); return when { ms <= 0 -> null; m < 1 -> "almost full"; m < 60 -> "full in $m min"; m % 60 == 0 -> "full in ${m / 60} h"; else -> "full in ${m / 60} h ${m % 60} min" } }
}

/** The edge as one line from the middle of the bottom, up the right side, over the top and down the left. */
internal class Edge(size: Size, corner: Float, inset: Float) {
    private val path = Path().apply {
        val r = (corner - inset).coerceAtLeast(1f).coerceAtMost(minOf(size.width, size.height) / 2 - inset); val l = inset; val t = inset; val rt = size.width - inset; val b = size.height - inset; val c = size.width / 2
        moveTo(c, b); lineTo(rt - r, b); arcTo(Rect(rt - 2 * r, b - 2 * r, rt, b), 90f, -90f, false); lineTo(rt, t + r); arcTo(Rect(rt - 2 * r, t, rt, t + 2 * r), 0f, -90f, false)
        lineTo(l + r, t); arcTo(Rect(l, t, l + 2 * r, t + 2 * r), 270f, -90f, false); lineTo(l, b - r); arcTo(Rect(l, b - 2 * r, l + 2 * r, b), 180f, -90f, false); lineTo(c, b)
    }
    private val measure = PathMeasure().apply { setPath(path, false) }
    val length = measure.length
    private val meshes = HashMap<Int, Mesh>()
    fun mesh(n: Int) = meshes.getOrPut(n) { Mesh() }.apply { size(n) }
    fun part(from: Float, to: Float, into: Path): Path { into.reset(); measure.getSegment(from.coerceIn(0f, 1f) * length, to.coerceIn(0f, 1f) * length, into, true); return into }
    /** How far light may reach in from the rim before it would meet itself inside a corner. */
    val deep = corner.coerceAtLeast(24f)
    private val place = FloatArray((STEPS + 1) * 4).also { a -> for (i in 0..STEPS) { val d = length * i / STEPS; val p = measure.getPosition(d); val g = measure.getTangent(d); a[i * 4] = p.x; a[i * 4 + 1] = p.y; a[i * 4 + 2] = g.y; a[i * 4 + 3] = -g.x } }
    /** One number of the place at [t]: 0 and 1 are x and y, 2 and 3 the way inwards. */
    fun place(t: Float, k: Int): Float { val x = (t - kotlin.math.floor(t)) * STEPS; val i = x.toInt().coerceAtMost(STEPS - 1); val f = x - i; return place[i * 4 + k] * (1 - f) + place[i * 4 + 4 + k] * f }
    fun at(t: Float): Offset = measure.getPosition((t - kotlin.math.floor(t)) * length)
    /** Towards the middle of the screen from there. */
    fun inward(t: Float): Offset { val g = measure.getTangent((t - kotlin.math.floor(t)) * length); return Offset(g.y, -g.x) }
}

private const val STEPS = 900

private fun pick(colors: List<Color>, t: Float): Color { val n = colors.size; val x = (t - kotlin.math.floor(t)) * n; val i = x.toInt() % n; return lerp(colors[i], colors[(i + 1) % n], x - x.toInt()) }

private val DEEP = floatArrayOf(-1f, 0f, 0.35f, 0.9f, 1.7f, 3f, 5f, 8f)
private val FALL = floatArrayOf(0.55f, 0.95f, 0.9f, 0.55f, 0.3f, 0.15f, 0.05f, 0f)

/** A bolt along the edge from [from] to [to], [n] and [k] its shape, leaning inwards so that it isn't cut off by the rim. */
internal fun DrawScope.bolt(edge: Edge, from: Float, to: Float, n: Int, k: Int, tall: Float, tmp: Path, c: Color, w: Float, a: Float) {
    val steps = maxOf(8, (abs(to - from) * 200).toInt()); tmp.reset()
    for (i in 0..steps) {
        val q = i / steps.toFloat(); val t = from + (to - from) * q
        val o = (0.35f + GlowMath.jag(i, n, k)) * tall * minOf(1f, q * steps / 3f, (1 - q) * steps / 3f); val x = edge.place(t, 0) + edge.place(t, 2) * o; val y = edge.place(t, 1) + edge.place(t, 3) * o
        if (i == 0) tmp.moveTo(x, y) else tmp.lineTo(x, y)
    }
    arcs(tmp, c, w, a)
}

/** A short branch from the edge at [t] towards the middle of the screen. */
private fun DrawScope.fork(edge: Edge, t: Float, n: Int, k: Int, long: Float, tmp: Path, c: Color, w: Float, a: Float) {
    val ix = edge.place(t, 2); val iy = edge.place(t, 3); val lean = (GlowMath.rnd(n, k) - 0.5f) * 1.6f; tmp.reset()
    for (i in 0..7) {
        val q = i / 7f; val side = (lean * q + GlowMath.jag(i, n, k + 9) * 0.28f * minOf(1f, q * 4)) * long; val x = edge.place(t, 0) + ix * long * q - iy * side; val y = edge.place(t, 1) + iy * long * q + ix * side
        if (i == 0) tmp.moveTo(x, y) else tmp.lineTo(x, y)
    }
    arcs(tmp, c, w, a)
}

/** Sharp corners and a white-hot middle: lightning, where [glow] is soft light. */
private fun DrawScope.arcs(p: Path, c: Color, w: Float, a: Float) {
    for ((k, al) in HAZE) drawPath(p, c, alpha = (al * a).coerceIn(0f, 1f), style = Stroke(w * k, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    drawPath(p, lerp(c, Color.White, 0.85f), alpha = a.coerceIn(0f, 1f), style = Stroke(w * 0.5f, cap = StrokeCap.Round, join = StrokeJoin.Miter), blendMode = BlendMode.Plus)
}
private val HAZE = listOf(9f to 0.06f, 4.5f to 0.14f, 1.8f to 0.45f)

/** What a ribbon is made of, kept so that nothing is allocated while it plays. */
internal class Mesh {
    var at = FloatArray(0); var tint = IntArray(0); var order = ShortArray(0)
    val paint = android.graphics.Paint().apply { if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.PLUS }
    fun size(n: Int) {
        val d = DEEP.size; if (tint.size == (n + 1) * d) return
        at = FloatArray((n + 1) * d * 2); tint = IntArray((n + 1) * d); order = ShortArray(n * (d - 1) * 6); var k = 0
        for (i in 0 until n) for (j in 0 until d - 1) { val p = i * d + j; for (v in intArrayOf(p, p + 1, p + d, p + 1, p + d + 1, p + d)) order[k++] = v.toShort() }
    }
}

/**
 * Light along the edge from [from] to [to] as one piece: bright at the rim, fading inwards, its colour flowing without a seam. [color] gives the
 * colour and strength from 0 to 1 along it. One draw however long it is.
 */
private fun DrawScope.ribbon(edge: Edge, from: Float, to: Float, w: Float, least: Int, white: Float = 0.7f, color: (Float) -> Color) {
    if (abs(to - from) < 0.0005f) return
    // Pieces short enough that a rounded corner looks round, whatever the length.
    val n = maxOf(least, (abs(to - from) * 340).toInt()); val m = edge.mesh((n + 19) / 20 * 20); val count = (n + 19) / 20 * 20; val d = DEEP.size
    val reach = minOf(1f, edge.deep / (DEEP.last() * w))
    for (i in 0..count) {
        val q = i / count.toFloat(); val t = from + (to - from) * q; val x = edge.place(t, 0); val y = edge.place(t, 1); val ix = edge.place(t, 2); val iy = edge.place(t, 3)
        val c = color(q); val hot = lerp(c, Color.White.copy(alpha = c.alpha), white); val half = lerp(hot, c, 0.5f)
        for (j in 0 until d) {
            val p = i * d + j; val o = DEEP[j] * w * (if (j < 4) 1f else reach); m.at[p * 2] = x + ix * o; m.at[p * 2 + 1] = y + iy * o
            m.tint[p] = (if (j <= 1) hot else if (j == 2) half else c).copy(alpha = (c.alpha * FALL[j]).coerceIn(0f, 1f)).toArgb()
        }
    }
    drawContext.canvas.nativeCanvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, m.at.size, m.at, 0, null, 0, m.tint, 0, m.order, 0, m.order.size, m.paint)
}

/** A line that glows: wide and faint, then narrower and brighter, then almost white. Looks like blur and costs far less. */
private fun DrawScope.glow(p: Path, c: Color, w: Float, a: Float, core: Boolean = true) {
    for ((k, al) in WIDE) drawPath(p, c, alpha = al * a, style = Stroke(w * k, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    if (core) drawPath(p, lerp(c, Color.White, 0.65f), alpha = 0.9f * a, style = Stroke(w * 0.45f, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
}
private val WIDE = listOf(9f to 0.05f, 6f to 0.08f, 3.6f to 0.14f, 2f to 0.28f, 1f to 0.75f)

/**
 * One frame of [style] at [s] seconds, [a] strong. [level] is the real battery. [calm] is the quiet one that stays on home while it charges.
 */
internal fun DrawScope.glowFrame(style: GlowStyle, colors: List<Color>, s: Float, a: Float, level: Int, edge: Edge, tmp: Path, calm: Boolean = false) {
    if (a <= 0f) return
    val u = minOf(size.width, size.height) / 400f; val w = 5f * u
    if (calm && style == GlowStyle.Electric) {
        // A low hum along the rim, and a charge that travels round it.
        ribbon(edge, 0f, 1f, w * 0.55f, 72, white = 0f) { q -> pick(colors, q + s * 0.03f).copy(alpha = a * 0.34f * GlowMath.lit(1f - edge.place(q, 1) / size.height, level)) }
        val head = s * 0.11f; ribbon(edge, head - 0.16f, head, w * 0.9f, 48) { q -> pick(colors, q * 0.6f).copy(alpha = a * 0.75f * q * q) }
        bolt(edge, head - 0.035f, head + 0.012f, (s * 11).toInt(), 3, 9f * u, tmp, colors[colors.size / 2], w * 0.3f, a * 0.6f); return
    }
    if (calm) { val b = 0.25f + 0.35f * GlowMath.breath(s * 0.6f); ribbon(edge, 0f, 1f, w * 0.7f, 72, white = 0f) { q -> pick(colors, q + s * 0.03f).copy(alpha = a * b * GlowMath.lit(1f - edge.place(q, 1) / size.height, level)) }; return }
    when (style) {
        GlowStyle.Electric -> {
            val strike = GlowMath.STRIKE; val mid = colors[colors.size / 2]; val n = (s * 20).toInt()
            if (s < strike) {
                // From the charger up both sides at once, the wire behind the front already hot.
                val up = (s / strike).let { 1f - (1f - it) * (1f - it) } / 2
                for (side in 0..1) {
                    val to = if (side == 0) up else 1f - up; val from = side.toFloat()
                    ribbon(edge, from, to, w * 1.1f, 40) { q -> pick(colors, q * 0.9f).copy(alpha = a * (0.25f + 0.75f * q * q)) }
                    bolt(edge, from, to, n, side, 24f * u, tmp, colors.first(), w * 0.6f, a); bolt(edge, from, to, n + 7, side + 2, 15f * u, tmp, mid, w * 0.35f, a * 0.8f)
                    for (j in 0..2) { val t = up * (0.45f + 0.5f * GlowMath.rnd(n, j + side * 5)); fork(edge, if (side == 0) t else 1f - t, n, j + side * 5, (50f + 60f * GlowMath.rnd(n, j + 30)) * u, tmp, colors.first(), w * 0.3f, a * 0.8f) }
                    spark(edge.at(to), 62f * u, colors.first(), a)
                }
                spark(edge.at(0f), 130f * u * (1f - 0.4f * s / strike), mid, a)
            } else {
                val hit = GlowBuzz.surge(s); val t = s - strike
                // The whole rim: a flash at each surge, then a wire that stays warm, with a charge flowing round it.
                ribbon(edge, 0f, 1f, w * (0.6f + 1.9f * hit), 110, white = 0.15f + 0.65f * hit) { q -> val flow = 0.5f + 0.5f * sin((q * 3 - s * 0.55f) * 2 * PI.toFloat()); pick(colors, q * 2f - s * 0.12f).copy(alpha = a * (0.18f + 0.3f * flow + 0.7f * hit).coerceAtMost(1f)) }
                spark(edge.at(0.5f), 190f * u * (1f - GlowMath.smooth(t / 0.5f)), mid, a * (1f - t / 0.5f).coerceIn(0f, 1f))
                // The current: bolts that run round the screen both ways, fewer as it settles.
                val runners = if (s < 1.9f) 6 else 5; val rest = 0.8f + 0.2f * GlowMath.smooth(1f - (s - 1.4f) / 1.2f)
                for (k in 0 until runners) {
                    val way = if (k % 2 == 0) 1f else -1f; val head = k / runners.toFloat() + way * t * (0.2f + 0.1f * GlowMath.rnd(k, 40)); val long = way * (0.07f + 0.07f * GlowMath.rnd(k, 41)); val shape = n + k * 13
                    // Each one goes out now and then and comes back, on its own time.
                    val live = GlowMath.smooth(0.5f + 1.3f * sin(s * (2.1f + k * 0.37f) + k * 2f) + hit * 2f); if (live <= 0.02f) continue
                    val c = pick(colors, k * 0.37f); val al = a * live * rest
                    bolt(edge, head - long, head, shape, k, (13f + 13f * hit) * u, tmp, c, w * 0.5f, al)
                    if (GlowMath.rnd(shape / 3, k + 60) > 0.55f - 0.5f * hit) fork(edge, head - long * GlowMath.rnd(shape / 3, k + 61), shape, k, (18f + 34f * GlowMath.rnd(shape, k + 62) + 40f * hit) * u, tmp, c, w * 0.26f, al * 0.8f)
                    spark(edge.at(head), 26f * u, c, al)
                }
            }
        }
        GlowStyle.Pulse -> {
            val up = GlowMath.climb(s) / 2; val b = if (s < 1.5f) 1f else 0.45f + 0.55f * GlowMath.breath(s - 1.5f + 1.5f)
            // Fades towards the tip while it climbs, so the light has a soft front.
            val soft = 0.16f * (1f - GlowMath.smooth((s - 1.1f) / 0.4f))
            for (side in 0..1) ribbon(edge, if (side == 0) 0f else 1f, if (side == 0) up else 1f - up, w * (0.8f + 0.5f * b), 40) { q -> pick(colors, q * up * 1.6f + s * 0.06f).copy(alpha = a * b * (if (soft <= 0f) 1f else ((1f - q) / soft).coerceIn(0f, 1f))) }
            // Where the two meet, a flash at the top.
            val m = 1f - abs(s - 1.35f) / 0.45f
            if (m > 0) spark(edge.at(0.5f), 90f * u * m, colors.last(), a * m)
        }
        GlowStyle.Comet -> for (k in 0..1) {
            val head = (s * 0.42f + k * 0.5f); val long = 0.3f * GlowMath.smooth(s / 0.9f)
            ribbon(edge, head - long, head, w * 1.25f, 48) { q -> pick(colors, q * 0.8f + k * 0.4f).copy(alpha = a * q * q) }
            spark(edge.at(head), 34f * u, colors[k % colors.size], a)
        }
        GlowStyle.Liquid -> {
            val total = (level / 100f).coerceIn(0.04f, 1f); val fill = total * GlowMath.climb(s * 0.75f); val y0 = size.height * (1 - fill)
            for (layer in 0..2) {
                val amp = (13f - layer * 3f) * u * (1.6f - 0.6f * GlowMath.smooth(s / 3f)); val c = pick(colors, layer * 0.3f)
                tmp.reset(); tmp.moveTo(0f, size.height); val step = size.width / 36
                for (i in 0..36) { val x = i * step; tmp.lineTo(x, y0 - layer * 7f * u + amp * sin(x / size.width * 2 * PI.toFloat() * (1.1f + layer * 0.35f) + s * (2.2f + layer * 0.7f) + layer * 2f)) }
                tmp.lineTo(size.width, size.height); tmp.close()
                drawPath(tmp, Brush.verticalGradient(listOf(c.copy(alpha = 0.42f), c.copy(alpha = 0.10f)), y0, size.height), alpha = a * (0.75f - layer * 0.18f))
            }
            for (i in 0 until 16) { val life = (s * (0.25f + 0.3f * GlowMath.rnd(i, 1)) + GlowMath.rnd(i, 2)) % 1f; val y = size.height - life * (size.height - y0); if (fill > 0.05f) drawCircle(Color.White, (2f + 4f * GlowMath.rnd(i, 3)) * u, Offset(size.width * GlowMath.rnd(i, 4) + 8 * u * sin(s * 2 + i), y), alpha = a * 0.35f * (1 - life)) }
            glow(edge.part(0f, 1f, tmp), colors.first(), w * 0.5f, a * 0.45f, core = false)
        }
        GlowStyle.Storm -> {
            glow(edge.part(0f, 1f, tmp), colors.first(), w * 0.5f, a * (0.25f + 0.2f * GlowMath.rnd((s * 14).toInt(), 9)), core = false)
            for (k in 0 until 6) {
                val beat = (s * 5.5f + k * 0.37f); val n = beat.toInt(); val live = 1f - (beat - n); val from = GlowMath.rnd(n, k); val long = 0.06f + 0.12f * GlowMath.rnd(n, k + 20)
                tmp.reset(); for (i in 0..14) { val q = from + long * i / 14f; val jag = (GlowMath.rnd(n * 31 + i, k) - 0.25f) * 26f * u * sin(PI.toFloat() * i / 14f); val o = edge.at(q) + edge.inward(q) * jag; if (i == 0) tmp.moveTo(o.x, o.y) else tmp.lineTo(o.x, o.y) }
                glow(tmp, pick(colors, from), w * 0.55f, a * live)
                if (live > 0.6f) spark(edge.at(from + long), 40f * u * live, colors.last(), a * live)
            }
        }
        GlowStyle.Aurora -> {
            ribbon(edge, 0f, 1f, w * 2.1f, 110, white = 0.35f) { q -> val wave = 0.5f + 0.5f * sin(q * 4 * PI.toFloat() + s * 1.3f) * sin(q * 6 * PI.toFloat() - s * 0.9f); pick(colors, q * 2f + s * 0.07f).copy(alpha = a * (0.12f + 0.88f * wave)) }
        }
        GlowStyle.Embers -> {
            glow(edge.part(0f, 0.12f, tmp), colors.first(), w * 0.8f, a * 0.8f); glow(edge.part(0.88f, 1f, tmp), colors.first(), w * 0.8f, a * 0.8f)
            for (i in 0 until 60) {
                val life = (s * (0.22f + 0.25f * GlowMath.rnd(i, 1)) + GlowMath.rnd(i, 2)); if (life > 1f + s * 0.4f) continue; val q = life % 1f
                // From the charger outwards, hugging the sides, so the middle of the screen stays readable.
                val side = if (i % 2 == 0) 1 else -1; val out = GlowMath.smooth(q * 3f) * (0.36f + 0.13f * GlowMath.rnd(i, 3)); val x = size.width * (0.5f + side * out) + 12 * u * sin(s * 3 + i); val y = size.height * (1 - q)
                val c = pick(colors, GlowMath.rnd(i, 5)); val r = (2f + 3.5f * GlowMath.rnd(i, 6)) * u * (1 - q * 0.6f); val al = a * (1 - q) * (0.6f + 0.4f * sin(s * 9 + i * 2f))
                drawCircle(c, r * 3.2f, Offset(x, y), alpha = al * 0.22f, blendMode = BlendMode.Plus); drawCircle(lerp(c, Color.White, 0.5f), r, Offset(x, y), alpha = al, blendMode = BlendMode.Plus)
            }
        }
    }
}

internal fun DrawScope.spark(at: Offset, r: Float, c: Color, a: Float) { if (r > 1f) drawCircle(Brush.radialGradient(listOf(lerp(c, Color.White, 0.8f), c.copy(alpha = 0.5f), Color.Transparent), at, r), r, at, alpha = a.coerceIn(0f, 1f), blendMode = BlendMode.Plus) }

/**
 * Plays [g] once, [GlowChoice.seconds] long, then calls [onEnd]. With [loop] it plays on, for the preview; [calm] is the quiet one for home.
 * Only drawing happens per frame: nothing is laid out again.
 */
@Composable
fun GlowPlay(g: GlowChoice, level: Int, modifier: Modifier = Modifier, corner: Dp = 40.dp, loop: Boolean = false, calm: Boolean = false, onEnd: () -> Unit = {}) {
    val clock = remember(g.style, loop) { mutableFloatStateOf(0f) }
    LaunchedEffect(g.style, loop, calm) {
        val start = withFrameNanos { it }; var last = 0L
        while (loop || calm || clock.floatValue < g.seconds) withFrameNanos { n -> if (!calm || n - last > 30_000_000L) { last = n; clock.floatValue = (n - start) / 1e9f } }
        onEnd()
    }
    val colors = g.color.at(level); val kept = remember { arrayOfNulls<Any>(2) }; val tmp = remember { Path() }
    Canvas(modifier) {
        val key = Triple(size, corner, calm); if (kept[0] != key) { kept[0] = key; kept[1] = Edge(size, corner.toPx(), 2.5f * minOf(size.width, size.height) / 400f) }
        // In the preview the strike comes back every eight seconds.
        val s = clock.floatValue.let { if (loop && g.style == GlowStyle.Electric) it % 8f else it }; val a = if (loop || calm) (if (g.style == GlowStyle.Electric && !calm) 1f else GlowMath.smooth(s / 0.5f)) else if (g.style == GlowStyle.Electric) GlowMath.current(s, g.seconds.toFloat()) else GlowMath.fade(s, g.seconds.toFloat())
        glowFrame(g.style, colors, s, a, level, kept[1] as Edge, tmp, calm)
    }
}

/** One moment of [style], standing still, for choosing between them. */
@Composable
fun GlowStill(style: GlowStyle, color: GlowColor, level: Int, modifier: Modifier = Modifier, at: Float = 2.1f, corner: Dp = 14.dp) {
    val tmp = remember { Path() }; val colors = color.at(level)
    Canvas(modifier) { glowFrame(style, colors, at, 1f, level, Edge(size, corner.toPx(), 2.5f * minOf(size.width, size.height) / 400f), tmp) }
}
