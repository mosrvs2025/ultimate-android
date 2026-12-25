package app.ultimate.orb

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** What it notices about where the phone is. All from sensors that need no permission; nothing is kept. */
enum class Noticed { /** A hand over the phone. */ Covered, /** And away again, soon after. */ Peekaboo, /** It was longer than a game. */ Uncovered, Dark, Lit, Sun, Shade, Up, Down, Arrived, Opened, Pinched, /** Half open, and kept like that. */ Bent, Flat }

/**
 * Light, and a hand in front of it. A hand is quick and soon gone; a room that goes dark stays dark. So it hides at once, and only when
 * it stays dark does it become a lamp. Pure: lux, and milliseconds.
 */
class Around {
    private var lux = -1f; private var usual = -1f; private var near = false; private var hid = 0L; private var told = false; private var rest = 0L
    private var dimAt = 0L; private var litAt = 0L; private var sunAt = 0L; private var shadeAt = 0L; private var last = 0L
    var dark = false; private set
    var sun = false; private set

    fun light(v: Float) { lux = v; if (usual < 0f) usual = v }
    fun near(v: Boolean) { near = v }
    fun step(at: Long): Noticed? {
        val dt = if (last == 0L) 0f else ((at - last) / 1000f).coerceIn(0f, 1f); last = at
        val over = near || !dark && usual > 25f && lux in 0f..minOf(12f, usual * 0.12f)
        if (!over && lux >= 0f) usual += (lux - usual) * (1f - exp(-dt / 2f))
        if (over) {
            if (hid == 0L) hid = at
            if (!told && at - hid > 220 && at > rest) { told = true; return Noticed.Covered }
        } else if (hid > 0L) {
            val long = at - hid; hid = 0L
            if (told) { told = false; rest = at + 2_500; return if (long < GAME) Noticed.Peekaboo else Noticed.Uncovered }
        }
        if (lux < 0f) return null
        // Held for a while, each way, so a shadow or a passing lamp is nothing.
        dimAt = if (!near && lux < DIM) (if (dimAt == 0L) at else dimAt) else 0L; litAt = if (lux > LIGHT) (if (litAt == 0L) at else litAt) else 0L
        sunAt = if (lux > SUN) (if (sunAt == 0L) at else sunAt) else 0L; shadeAt = if (lux < SUN * 0.4f && !near) (if (shadeAt == 0L) at else shadeAt) else 0L
        return when {
            !dark && dimAt > 0L && at - dimAt > GAME -> { dark = true; usual = lux; hid = 0L; if (told) { told = false; rest = at + 2_500 }; Noticed.Dark }
            dark && litAt > 0L && at - litAt > 700 -> { dark = false; usual = lux; Noticed.Lit }
            !sun && sunAt > 0L && at - sunAt > 1_500 -> { sun = true; Noticed.Sun }
            sun && shadeAt > 0L && at - shadeAt > 3_000 -> { sun = false; Noticed.Shade }
            else -> null
        }
    }
    /** The screen went off: what it was like before says nothing any more. */
    fun forget() { lux = -1f; usual = -1f; near = false; hid = 0L; told = false; dimAt = 0L; litAt = 0L; sunAt = 0L; shadeAt = 0L; last = 0L; dark = false; sun = false }
    companion object { const val GAME = 5_000L; const val DIM = 3f; const val LIGHT = 14f; /** Only outside, in the sun. */ const val SUN = 11_000f }
}

/** A lift, from the air pressure: up or down at a steady pace no stairs have. Pure: hPa and milliseconds. */
class Lift {
    private var h = Float.NaN; private var v = 0f; private var last = 0L; private var since = 0L; private var still = 0L; private var riding = 0
    fun step(hpa: Float, at: Long): Noticed? {
        val now = 44_330f * (1f - (hpa / 1013.25f).pow(0.1903f)); val dt = (at - last) / 1000f; last = at
        if (h.isNaN() || dt !in 0f..2f) { h = now; v = 0f; since = 0L; riding = 0; return null }
        if (dt < 0.02f) return null
        val was = h; h += (now - h) * (1f - exp(-dt / 0.8f)); v += ((h - was) / dt - v) * (1f - exp(-dt / 1.1f))
        if (riding == 0) { since = if (abs(v) > FAST) (if (since == 0L) at else since) else 0L; if (since > 0L && at - since > 2_200) { riding = if (v > 0) 1 else -1; still = 0L; return if (v > 0) Noticed.Up else Noticed.Down } }
        else { still = if (abs(v) < 0.25f) (if (still == 0L) at else still) else 0L; if (still > 0L && at - still > 900) { riding = 0; since = 0L; return Noticed.Arrived } }
        return null
    }
    fun forget() { h = Float.NaN; v = 0f; last = 0L; since = 0L; riding = 0 }
    companion object { /** Metres a second. Running up the stairs is about half of one. */ const val FAST = 0.8f }
}

/** The fold in the middle of the phone. Pure: degrees, 180 is flat, and milliseconds. */
class Hinge {
    private var deg = -1f; private var most = 0f; private var least = 180f; private var bentAt = 0L; var bent = false; private set
    fun turn(d: Float) { if (deg < 0f) { most = d; least = d }; deg = d }
    fun step(at: Long): Noticed? {
        if (deg < 0f) return null
        most = maxOf(most, deg); least = minOf(least, deg)
        if (deg > 168f) { val opened = least < 60f; val was = bent; bent = false; bentAt = 0L; least = deg; most = deg; if (opened) return Noticed.Opened; if (was) return Noticed.Flat }
        else if (most > 168f && deg < 142f) { most = deg; return Noticed.Pinched }
        bentAt = if (deg in 65f..125f) (if (bentAt == 0L) at else bentAt) else 0L
        if (!bent && bentAt > 0L && at - bentAt > 900) { bent = true; return Noticed.Bent }
        if (bent && deg !in 50f..140f) { bent = false; return Noticed.Flat }
        return null
    }
    fun forget() { deg = -1f; bentAt = 0L; bent = false }
    companion object {
        /** Whether the crease lies across the screen like a shelf. A phone that folds small has it so when upright, one that opens like a book when turned. */
        fun shelf(w: Int, h: Int, rotation: Int): Boolean { val (a, b) = if (rotation % 2 == 0) w to h else h to w; val small = b > a * 1.7f; return small == (rotation % 2 == 0) }
    }
}

/** Being stroked: a finger going back and forth over it, short and gentle. Winding it up is wide and wild. Pure: dp and milliseconds. */
class Strokes {
    private var x = 0f; private var y = 0f; private var fromX = 0f; private var fromY = 0f; private var at = 0L; private var farX = 0f; private var farY = 0f; private var far = 0f
    var count = 0; private set
    fun start(px: Float, py: Float, t: Long) { fromX = px; fromY = py; farX = px; farY = py; far = 0f; at = t; count = 0 }
    /** True for every stroke that feels nice. */
    fun move(px: Float, py: Float, t: Long): Boolean {
        val d = hypot(px - fromX, py - fromY)
        if (d >= far) { far = d; farX = px; farY = py; if (d > LONG) { start(px, py, t) }; return false }
        // Turned round: that was one stroke, if it was long enough to be one.
        if (hypot(px - farX, py - farY) < 6f || far < SHORT) return false
        val took = t - at; val nice = took in 70..700; fromX = farX; fromY = farY; far = hypot(px - fromX, py - fromY); farX = px; farY = py; at = t; count = if (nice) count + 1 else 0
        return count >= ENOUGH
    }
    companion object { const val SHORT = 12f; const val LONG = 95f; const val ENOUGH = 4 }
}

/** What it has on for the day. */
enum class Hat { None, Santa, Party, Witch;
    companion object { fun of(d: LocalDate): Hat = when { d.monthValue == 12 && d.dayOfMonth in 18..26 -> Santa; d.monthValue == 12 && d.dayOfMonth == 31 || d.monthValue == 1 && d.dayOfMonth == 1 -> Party; d.monthValue == 10 && d.dayOfMonth in 25..31 -> Witch; else -> None } }
}
/** What it wears because of where it is: [lamp] in the dark, [shades] in the sun. */
data class Outfit(val lamp: Boolean = false, val shades: Boolean = false, val hat: Hat = Hat.None)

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
