package app.ultimate.orb

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** The ring round him while you wind him up, and the points when he lands. Numbers only; [draw] shows them. */
class Meter {
    /** How fast your hand goes now, how fast it went at most, and what the bar shows, in dp a second. */
    var hand = 0f; var peak = 0f; private set; var bar = 0f; private set
    /** How much of it is there, 0..1. */ var there = 0f; private set
    var wall = Wallness.Brick; private set; /** How far wound up, 0..1. */ var wound = 0f; private set; private var through = false; private var clock = 0f; var best = 0; private set
    var points = -1; private set; var record = false; private set; private var scored = -1f; private var up = false; private var gone = false

    /** Where he hit. */ private var spot = Offset.Zero
    fun clear() { spot = Offset.Zero; hand = 0f; peak = 0f; bar = 0f; there = 0f; points = -1; scored = -1f; up = false; gone = false; wound = 0f; through = false }
    fun start(wallNow: Wallness, bestSoFar: Int) { clear(); wall = wallNow; best = bestSoFar }
    /** It only comes up for a real wind-up: moving the helper somewhere else isn't a game. */
    fun pull(speed: Float, woundUp: Float = 0f) { hand = speed; wound = woundUp; if (speed > SHOWS || woundUp > 0.3f) up = true }
    /** Let go this fast: that is what counts. */
    fun release(speed: Float) { hand = speed; peak = speed; up = true }
    fun score(p: Int, isRecord: Boolean, wentThrough: Boolean = false) { points = p; through = wentThrough; record = isRecord; scored = 0f; hand = 0f }
    /** Put down, not thrown. */
    fun away() { gone = true; hand = 0f }
    fun step(dt: Float) {
        clock += dt; bar += (hand - bar) * (1f - exp(-dt / if (hand > bar) 0.03f else 0.25f)); if (scored < 0f && !gone) { if (bar > peak) peak = bar; if (hand < peak * 0.5f) peak += (hand - peak) * (1f - exp(-dt / 0.5f)) }
        if (scored >= 0f) scored += dt; if (scored > STAYS) gone = true
        there += ((if (up && !gone) 1f else 0f) - there) * (1f - exp(-dt / 0.09f)); if (there < 0.004f) there = 0f; hand *= exp(-dt / 0.35f)
    }

    /**
     * All of it is on him: a thin ring round him ([me], [r] wide from his middle) that closes as he is wound up and glows when he is ready.
     * Where he lands the points rise from the spot, small, and are gone. Nothing anywhere else on the screen.
     */
    fun draw(g: DrawScope, text: TextMeasurer, me: Offset, r: Float) = with(g) {
        if (there == 0f) return@with
        val u = density
        if (scored < 0f) {
            if (wound < 0.05f) return@with
            val ready = wound >= 1f; val beat = if (ready) 0.5f + 0.5f * cos(clock * 11f) else 0f; val far = r + (4 + 1.5f * beat) * u; val c = lerp(Color(0xFF8FE3FF), Color(0xFFFFD76A), wound)
            if (ready) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.34f * there), Color.Transparent), me, far + 13 * u), far + 13 * u, me)
            drawCircle(Color.White.copy(alpha = 0.14f * there), far, me, style = Stroke(2 * u))
            drawArc(c, -90f, 360f * wound, false, Offset(me.x - far, me.y - far), Size(far * 2, far * 2), there * 0.95f, Stroke((if (ready) 3f else 2.4f) * u, cap = StrokeCap.Round))
            return@with
        }
        if (spot == Offset.Zero) spot = me
        fun line(s: String, up: Float, sp: Int, c: Color) {
            val l = text.measure(s, TextStyle(fontSize = sp.sp, fontWeight = FontWeight.Bold, color = c, shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, u), 6 * u)))
            // Beside him where he hit an edge, and never off the screen.
            val x = (spot.x - l.size.width / 2f).coerceIn(12 * u, maxOf(12 * u, size.width - l.size.width - 12 * u)); val y = (spot.y - r - up).coerceIn(30 * u, maxOf(30 * u, size.height - l.size.height - 30 * u))
            drawText(l, topLeft = Offset(x, y), alpha = there)
        }
        val rise = 16 * u * (1f - exp(-4f * scored)); line("+$points", 26 * u + rise, 18, Power.slam(peak, through).color); if (record) line("New best", 42 * u + rise, 12, Color(0xFFFFD76A))
    }
    companion object { const val SHOWS = 1_900f; const val STAYS = 1.2f }
}
