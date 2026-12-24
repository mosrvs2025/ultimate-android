package app.ultimate.orb

import android.content.Context
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * What it takes to go through the edge of the screen. Throwing hard isn't enough: he has to be wound up first, swung
 * round or shaken for [swing] dp within three seconds, and then thrown at [speed] dp a second.
 */
enum class Wallness(val label: String, val speed: Float, val swing: Float, /** Wound up this far, a hard throw sticks him to the edge. */ val part: Float, /** So does this fast without any. */ val bare: Float) {
    Glass("Easier", 3_000f, 1_500f, 0.25f, 5_000f), Brick("Hard", 3_500f, 2_400f, 0.4f, 7_000f), Steel("Brutal", 5_500f, 3_600f, 0.7f, 10_000f) }

/** Winding him up: how far your finger went without getting anywhere, lately. Going somewhere, however fast, doesn't count. */
class Windup(private val u: Float) {
    private val path = ArrayDeque<Triple<Long, Float, Float>>(); private var full = 0f; private var fullAt = 0L
    fun clear() { path.clear(); full = 0f; fullAt = 0L }
    /** How far wound up, 0..1, with your finger at ([x], [y]) at [t] milliseconds. */
    fun move(t: Long, x: Float, y: Float, need: Float): Float {
        path.addLast(Triple(t, x, y)); while (t - path.first().first > WINDOW) path.removeFirst()
        var long = 0f; for (i in 1 until path.size) long += hypot(path[i].second - path[i - 1].second, path[i].third - path[i - 1].third)
        val net = hypot(x - path.first().second, y - path.first().third); val now = ((long - net) / u / need).coerceIn(0f, 1f)
        if (now >= full || t - fullAt > KEEPS) { full = now; fullAt = t }; return full
    }
    companion object { const val WINDOW = 3_000L; /** It stays wound up this long: time to aim. */ const val KEEPS = 700L }
}

/** The throwing game: how hard you throw is what you score. Pure, except for the few numbers it keeps. */
object Power {
    enum class Slam(val label: String, val color: Color) { Soft("Soft", Color(0xFF4FC3F7)), Good("Nice throw", Color(0xFF7DF3E6)), Hard("Hard throw!", Color(0xFF9B8CFF)), Brutal("Brutal!", Color(0xFFFFC857)), Monster("MONSTER!", Color(0xFFFF7A59)), Through("THROUGH THE WALL!", Color(0xFFFF3D7F)) }

    /** Twice as hard is four times the points, and wound up all the way it is double. */
    fun points(speed: Float, wound: Float = 0f) = (speed / 1_000f).let { it * it * 10f * (1f + wound.coerceIn(0f, 1f)) }.roundToInt()
    fun slam(speed: Float, through: Boolean = false) = when { through -> Slam.Through; speed >= 6_500f -> Slam.Monster; speed >= 4_500f -> Slam.Brutal; speed > Body.SPLAT -> Slam.Hard; speed > 1_800f -> Slam.Good; else -> Slam.Soft }
    /** Whether he goes flat against the edge, hitting it at [knock]. A flick, however quick, only makes him bounce. */
    fun sticks(speed: Float, wound: Float, knock: Float, wall: Wallness) = knock > Body.SPLAT && (wound >= wall.part || speed >= wall.bare)
    fun breaks(speed: Float, wound: Float, wall: Wallness) = wound >= 1f && speed >= wall.speed

    private fun prefs(c: Context) = c.getSharedPreferences("orb", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("meter", true)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("meter", on).apply() }
    fun wall(c: Context) = runCatching { Wallness.valueOf(prefs(c).getString("wall", null)!!) }.getOrDefault(Wallness.Brick)
    fun setWall(c: Context, w: Wallness) { prefs(c).edit().putString("wall", w.name).apply() }
    fun best(c: Context) = prefs(c).getInt("best", 0)
    fun through(c: Context) = prefs(c).getInt("through", 0)
    /** True when this is the most you ever scored. */
    fun keep(c: Context, points: Int, through: Boolean): Boolean { val e = prefs(c).edit(); val more = points > best(c); if (more) e.putInt("best", points); if (through) e.putInt("through", through(c) + 1); e.apply(); return more }
    fun forget(c: Context) { prefs(c).edit().remove("best").remove("through").apply() }
}

/** The meter over the screen while you wind up, and the points when it lands. Numbers only; [draw] shows them. */
class Meter {
    /** How fast your hand goes now, how fast it went at most, and what the bar shows, in dp a second. */
    var hand = 0f; var peak = 0f; private set; var bar = 0f; private set
    /** How much of it is there, 0..1. */ var there = 0f; private set
    var wall = Wallness.Brick; private set; /** How far wound up, 0..1. */ var wound = 0f; private set; private var through = false; private var flat = false; private var clock = 0f; var best = 0; private set
    var points = -1; private set; var record = false; private set; private var scored = -1f; private var up = false; private var gone = false

    fun clear() { hand = 0f; peak = 0f; bar = 0f; there = 0f; points = -1; scored = -1f; up = false; gone = false; wound = 0f; through = false; flat = false }
    fun start(wallNow: Wallness, bestSoFar: Int) { clear(); wall = wallNow; best = bestSoFar }
    /** It only comes up for a real wind-up: moving the helper somewhere else isn't a game. */
    fun pull(speed: Float, woundUp: Float = 0f) { hand = speed; wound = woundUp; if (speed > SHOWS || woundUp > 0.3f) up = true }
    /** Let go this fast: that is what counts. */
    fun release(speed: Float) { hand = speed; peak = speed; up = true }
    fun score(p: Int, isRecord: Boolean, wentThrough: Boolean = false, stuck: Boolean = false) { points = p; through = wentThrough; flat = stuck; record = isRecord; scored = 0f; hand = 0f }
    /** Put down, not thrown. */
    fun away() { gone = true; hand = 0f }
    fun step(dt: Float) {
        clock += dt; bar += (hand - bar) * (1f - exp(-dt / if (hand > bar) 0.03f else 0.25f)); if (scored < 0f && !gone) { if (bar > peak) peak = bar; if (hand < peak * 0.5f) peak += (hand - peak) * (1f - exp(-dt / 0.5f)) }
        if (scored >= 0f) scored += dt; if (scored > STAYS) gone = true
        there += ((if (up && !gone) 1f else 0f) - there) * (1f - exp(-dt / 0.09f)); if (there < 0.004f) there = 0f; hand *= exp(-dt / 0.35f)
    }

    fun draw(g: DrawScope, text: TextMeasurer, top: Float) = with(g) {
        if (there == 0f) return@with
        val u = density; val w = minOf(size.width - 48 * u, 340 * u); val h = 22 * u; val x = (size.width - w) / 2; val y = top - (1f - there) * 60 * u; val full = FULL
        val shake = if (scored in 0f..0.35f && points > 0) (1f - scored / 0.35f) * 7 * u * cos(scored * 90f) else 0f
        val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x + shake, y, x + shake + w, y + h, CornerRadius(h / 2))) }
        drawRoundRect(Color(0xF0101420), Offset(x + shake - 4 * u, y - 4 * u), Size(w + 8 * u, h + 8 * u), CornerRadius(h), alpha = there)
        val slam = Power.slam(peak, through); val to = (maxOf(bar, if (scored >= 0f) peak else 0f) / full).coerceIn(0f, 1f) * w
        clipPath(shape) {
            drawRect(Color.White.copy(alpha = 0.10f * there), Offset(x + shake, y), Size(w, h))
            drawRect(Brush.horizontalGradient(0f to Color(0xFF4FC3F7), 0.35f to Color(0xFF8E7CFF), 0.62f to Color(0xFFFFC857), 0.85f to Color(0xFFFF3D7F), startX = x, endX = x + w), Offset(x + shake, y), Size(to, h), alpha = there)
            drawRect(Color.White.copy(alpha = 0.35f * there), Offset(x + shake, y + 3 * u), Size(to, h * 0.22f))
        }
        // Where he splats and sticks: a lot sooner once he is wound up a bit.
        val a = x + shake + w * ((if (wound >= wall.part) Body.SPLAT else wall.bare) / full).coerceAtMost(1f); drawLine(Color.White.copy(alpha = 0.7f * there), Offset(a, y + 4 * u), Offset(a, y + h - 4 * u), 1.6f * u)
        // How far he is wound up. All the way, and there is a crack in the bar to throw him through.
        val ready = wound >= 1f; val glow = if (ready) 0.7f + 0.3f * cos(clock * 22f) else 1f
        if (wound > 0.05f && scored < 0f) { val y2 = y + h + 9 * u; drawRoundRect(Color(0xD0101420), Offset(x, y2), Size(w, 9 * u), CornerRadius(5 * u), alpha = there); drawRoundRect(Color(0xFFFFD76A), Offset(x + 1.5f * u, y2 + 1.5f * u), Size((w - 3 * u) * wound, 6 * u), CornerRadius(3 * u), alpha = there * glow) }
        if (ready) { val b = x + shake + w * (wall.speed / full); drawPath(Path().apply { moveTo(b, y - 5 * u); lineTo(b - 4 * u, y + h * 0.35f); lineTo(b + 4 * u, y + h * 0.55f); lineTo(b - 1 * u, y + h + 5 * u) }, Color.White, there * glow, Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        fun line(s: String, at: Float, sp: Int, c: Color, weight: FontWeight, grow: Float) { val l = text.measure(s, TextStyle(fontSize = sp.sp, fontWeight = weight, color = c, shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2 * u), 10 * u))); val m = Offset(size.width / 2, at + l.size.height / 2f)
            // Never wider than the screen.
            val fit = minOf(1f, (size.width - 24 * u) / l.size.width); scale(grow * fit, m) { drawText(l, topLeft = Offset(m.x - l.size.width / 2f, at), alpha = there) } }
        if (scored < 0f) { if (wound > 0.3f) line(if (ready) "NOW THROW HIM!" else "Winding up…", y + h + 24 * u, if (ready) 24 else 16, if (ready) Color(0xFFFFD76A) else Color.White, FontWeight.ExtraBold, 1f); return@with }
        val pop = 1f + 1.6f * exp(-11f * scored) * cos(16f * scored); val count = (points * (1f - exp(-9f * scored)) + 0.5f).toInt().let { if (scored > 0.6f) points else it }
        line("+$count", y + h + 14 * u, 64, slam.color, FontWeight.Black, pop.coerceAtLeast(0.2f))
        line(if (flat && !through) "SPLAT!" else slam.label, y + h + 92 * u, 22, Color.White, FontWeight.ExtraBold, (1f - exp(-14f * (scored - 0.1f).coerceAtLeast(0f))).coerceAtLeast(0.01f))
        line(if (record) "New best!" else "Best $best", y + h + 122 * u, 15, if (record) Color(0xFFFFD76A) else Color.White, FontWeight.SemiBold, (1f - exp(-14f * (scored - 0.22f).coerceAtLeast(0f))).coerceAtLeast(0.01f))
    }
    companion object { const val SHOWS = 1_900f; const val STAYS = 2.3f; /** The end of the bar. */ const val FULL = 9_000f }
}
