package app.ultimate.orb

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/** His clothes have a weight of their own: they lag behind him, swing past and come to rest. Pure; [step] says when there is nothing left to move. */
class Sway {
    /** How far the hat leans, in degrees. */ var hat = 0f; private set
    /** How far it is off his head, as a share of him. */ var lift = 0f; private set
    /** How far what hangs round his neck swings, in degrees. */ var hang = 0f; private set
    /** Where the wind of his own speed blows a cape. */ var blowX = 0f; private set
    var blowY = 0f; private set
    /** Something that turns with his speed, in degrees. */ var whirl = 0f; private set
    var rush = 0f; private set
    private val v = FloatArray(5); private var hitWas = 0f; private var headWas = 0f
    /** Bumped at every step, so a drawing that reads it is drawn again. */
    var tick by mutableIntStateOf(0); private set

    private fun pull(i: Int, x: Float, to: Float, k: Float, c: Float, dt: Float): Float { v[i] += ((to - x) * k - v[i] * c) * dt; return x + v[i] * dt }
    /** [vx], [vy] and [hit] as in [BuddyMove], [head] how far his head is turned. */
    fun step(vx: Float, vy: Float, hit: Float, head: Float, dt: Float): Boolean {
        val t = dt.coerceIn(0f, 0.033f); if (t == 0f) return true
        val x = vx.coerceIn(-1.5f, 1.5f); val y = vy.coerceIn(-1.5f, 1.5f); val turn = ((head - headWas) / t).coerceIn(-6f, 6f); headWas = head
        if (hit > hitWas + 0.1f) { v[1] += hit * 1.5f; v[0] += (if (x >= 0) 1 else -1) * hit * 260f; v[2] += (if (x >= 0) -1 else 1) * hit * 320f }; hitWas = hit
        repeat(2) { val h = t / 2
            hat = pull(0, hat, -x * 20f - turn * 2.5f, 190f, 9f, h).coerceIn(-34f, 34f); hang = pull(2, hang, x * 34f + turn * 4f, 120f, 5.5f, h).coerceIn(-65f, 65f)
            lift = pull(1, lift, (y * 0.05f).coerceAtLeast(0f), 260f, 13f, h); if (lift < 0f) { lift = 0f; if (v[1] < 0f) v[1] *= -0.3f }; lift = lift.coerceAtMost(0.13f)
            blowX = pull(3, blowX, -x, 90f, 8f, h); blowY = pull(4, blowY, -y, 90f, 8f, h) }
        rush += (hypot(x, y).coerceAtMost(1f) - rush) * (t * if (hypot(x, y) > rush) 9f else 1.4f); whirl = (whirl + rush * 1_500f * t) % 3600f
        tick++
        val still = abs(hat) < 0.3f && abs(hang) < 0.4f && lift < 0.002f && abs(blowX) < 0.01f && abs(blowY) < 0.01f && rush < 0.02f && abs(v[0]) < 3f && abs(v[1]) < 0.02f && abs(v[2]) < 4f && abs(v[3]) < 0.04f && abs(v[4]) < 0.04f
        if (still && hypot(x, y) < 0.01f) { rest(); return false }; return true
    }
    private fun rest() { hat = 0f; lift = 0f; hang = 0f; blowX = 0f; blowY = 0f; rush = 0f; v.fill(0f) }
}

/** What he does when you ask for his trick. It goes with what he wears. */
enum class Trick(val label: String, val ms: Int) {
    Twirl("a twirl", 900), Tip("tips his hat", 1_100), Magic("a little magic", 1_500), Fly("flies", 1_300), Rock("rocks out", 1_500), Wiggle("wiggles his ears", 1_000), Shine("shines", 1_300), Blast("lifts off", 1_300);
    /** How he is, [t] of the way through. Every trick starts and ends as he was. */
    fun at(t: Float): Pose { if (t <= 0f || t >= 1f) return Pose.NONE; val up = sin(PI.toFloat() * t); val w = 2 * PI.toFloat() * t
        return when (this) {
            Twirl -> Pose(spin = 360f * (t * t * (3 - 2 * t)), y = -0.05f * up, sparks = up)
            Tip -> Pose(hatLift = 0.10f * up, hatTurn = -30f * up, wink = (up * 1.6f).coerceAtMost(1f), lean = 9f * up)
            Magic -> Pose(sparks = up, y = -0.04f * up, lean = 5f * sin(w * 2) * up, hatTurn = 8f * sin(w * 3) * up)
            Fly -> Pose(y = -0.10f * up, x = 0.06f * sin(w), lean = 14f * sin(w), blow = up)
            Rock -> Pose(y = 0.05f * abs(sin(w * 2)), lean = 15f * sin(w * 2) * (1 - t * 0.4f) * up.coerceAtMost(0.8f) / 0.8f, hatTurn = -9f * sin(w * 2) * up, hang = 45f * sin(w * 2) * up)
            Wiggle -> Pose(hatTurn = 13f * sin(w * 4) * (1 - t), wink = if (t in 0.35f..0.65f) 1f else 0f, y = -0.03f * up)
            Shine -> Pose(sparks = up, hatLift = 0.02f * up, lean = -4f * up, wink = if (t in 0.4f..0.7f) 1f else 0f)
            Blast -> Pose(y = -0.13f * up, x = 0.012f * sin(w * 9) * up, flame = up, blow = up * 0.6f)
        } }
    companion object {
        fun of(s: Style): Trick = when {
            s.neck == Neck.Jetpack || s.top == Topper.Space -> Blast
            s.neck == Neck.Cape || s.neck == Neck.Wings -> if (s.top == Topper.Crown) Shine else Fly
            s.top == Topper.Wizard || s.neck == Neck.Cloak || s.top == Topper.Unicorn || s.top == Topper.Halo -> Magic
            s.top == Topper.Horns -> Rock
            s.top == Topper.Cat || s.top == Topper.Bunny -> Wiggle
            s.top == Topper.Crown || s.neck == Neck.Medal || s.paint == Paint.Heaven && s.top == Topper.None -> Shine
            s.top != Topper.None && s.top != Topper.Flower -> Tip
            s.neck == Neck.Chain -> Rock
            else -> Twirl
        }
    }
}
/** Shifts as shares of him, turns in degrees. [spin] is round his own middle, like a dancer. */
data class Pose(val x: Float = 0f, val y: Float = 0f, val lean: Float = 0f, val spin: Float = 0f, val hatLift: Float = 0f, val hatTurn: Float = 0f, val hang: Float = 0f, val wink: Float = 0f, val blow: Float = 0f, val sparks: Float = 0f, val flame: Float = 0f) { companion object { val NONE = Pose() } }

/** Doing a trick: give it to his face and call [play]. */
class Act {
    var what by mutableStateOf(Trick.Twirl); private set
    internal val t = Animatable(1f)
    /** From anywhere: a service has no clock for animations of its own, and without one this would take the app down. */
    suspend fun play(s: Style) {
        suspend fun go() { what = Trick.of(s); t.snapTo(0f); t.animateTo(1f, tween(what.ms, easing = LinearEasing)) }
        if (currentCoroutineContext()[MonotonicFrameClock] != null) go() else withContext(AndroidUiDispatcher.Main) { go() }
    }
    internal fun pose() = what.at(t.value)
    /** In the middle of it. */ val busy get() = t.value < 1f
}

/** Little stars round him: [out] 0 close by to 1 far, [a] how bright, [turn] how far round. */
internal fun DrawScope.sparks(d: Float, c: Offset, out: Float, a: Float, turn: Float) { for (k in 0 until 9) { val w = (k * 40f + turn + (k % 3) * 9f) * PI.toFloat() / 180f; val far = d * (0.44f + 0.13f * out + 0.03f * (k % 3))
    drawPath(Bits.star(c + Offset(cos(w), sin(w)) * far, d * (0.03f + 0.014f * (k % 3)) * (0.5f + 0.5f * a)), if (k % 2 == 0) Color(0xFFFFE066) else Color.White, alpha = a.coerceIn(0f, 1f)) } }

/** On his back: wings that beat and a jetpack that burns, both by how fast he goes. */
internal fun DrawScope.back(n: Neck, d: Float, c: Offset, whirl: Float, rush: Float, flame: Float) {
    if (n == Neck.Wings) { val beat = 6f + 24f * maxOf(rush, flame) * sin(whirl * PI.toFloat() / 130f)
        for (s in intArrayOf(-1, 1)) rotate(s * -beat, c + Offset(s * d * 0.3f, d * 0.04f)) { val p = Path().apply { val x = c.x + s * d * 0.3f; val y = c.y + d * 0.04f; moveTo(x, y); cubicTo(x + s * d * 0.05f, y - d * 0.28f, x + s * d * 0.27f, y - d * 0.33f, x + s * d * 0.28f, y - d * 0.16f); quadraticTo(x + s * d * 0.3f, y - d * 0.02f, x + s * d * 0.2f, y + d * 0.02f); quadraticTo(x + s * d * 0.22f, y + d * 0.13f, x + s * d * 0.1f, y + d * 0.14f); close() }
            drawPath(p, Brush.linearGradient(listOf(Color(0xFFF7FBFF), Color(0xFF9FD8FF), Color(0xFFD9B8FF)), c, c + Offset(s * d * 0.6f, -d * 0.2f)), alpha = 0.95f); drawPath(p, Color(0xFF5B6B99), alpha = 0.6f, style = Stroke(d * 0.012f, join = StrokeJoin.Round)) } }
    if (n == Neck.Jetpack) for (s in intArrayOf(-1, 1)) { val x = c.x + s * d * 0.43f; val burn = maxOf(rush, flame)
        if (burn > 0.05f) { val long = d * (0.10f + 0.16f * burn) * (0.85f + 0.15f * sin(whirl * 0.35f + s)); for ((w, ink) in listOf(0.065f to Color(0xFFFF7A2E), 0.036f to Color(0xFFFFE27A))) drawPath(Path().apply { moveTo(x - w * d, c.y + d * 0.24f); quadraticTo(x - w * d * 0.7f, c.y + d * 0.24f + long * 0.5f, x, c.y + d * 0.24f + long * (if (w > 0.05f) 1f else 0.65f)); quadraticTo(x + w * d * 0.7f, c.y + d * 0.24f + long * 0.5f, x + w * d, c.y + d * 0.24f); close() }, ink, alpha = burn.coerceIn(0.4f, 1f)) }
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFE8EDF7), Color(0xFF8792AC)), c.y - d * 0.15f, c.y + d * 0.24f), Offset(x - d * 0.075f, c.y - d * 0.15f), Size(d * 0.15f, d * 0.37f), CornerRadius(d * 0.07f)); drawRect(Color(0xFFFF4B5C), Offset(x - d * 0.075f, c.y - d * 0.03f), Size(d * 0.15f, d * 0.045f)); drawRoundRect(Color(0xFF3A435C), Offset(x - d * 0.055f, c.y + d * 0.2f), Size(d * 0.11f, d * 0.05f), CornerRadius(d * 0.015f)) }
}
