package app.ultimate.orb

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.ultimate.glow.GlowMath
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Alfie himself: his moods, his face and what is drawn of him. The phone and the watch share this file, so he is the same one on both.
 */

/** How the helper looks. [Plain] is the orb as it was, without a face. */
enum class BuddyLook(val label: String) { Dots("Dots"), Bot("Bot"), Drop("Drop"), Plain("No face") }

/** What it is doing or noticing. Every one of these comes from something real; it never pretends. */
enum class Mood(val words: String) {
    Calm("calm"), Listening("listening"), Thinking("thinking"), Talking("talking"), Happy("happy"), Puzzled("puzzled"),
    Working("working"), Curious("something new"), Music("enjoying the music"), Tired("low battery"), Sleepy("sleepy"), Peeking("peeking out"), Dizzy("dizzy"), Splat("splat"), Whoa("startled"), Waving("waving back"), Hiding("hiding its eyes")
}

/** The face as numbers, so one mood melts into the next. Sizes are shares of the whole. Pure. */
data class Face(
    /** How open the eyes are: 1 round, 0 shut. */ val open: Float = 1f,
    /** 1 bends the eyes into ^ ^, -1 into sleeping curves. */ val bend: Float = 0f,
    val gazeX: Float = 0f, val gazeY: Float = 0f, val size: Float = 1f,
    /** How different the two eyes are: one up, one down. */ val quirk: Float = 0f,
    /** 1 smiles, -1 frowns. */ val smile: Float = 0f, /** 0 no mouth. */ val mouth: Float = 0f, val tilt: Float = 0f,
    /** Eyes like an x. */ val cross: Boolean = false, /** The mouth a round o, this much. */ val gasp: Float = 0f,
)

object BuddyMind {
    /** [voice] is what the voice card is doing, and comes first. */
    data class Facts(val voice: Mood? = null, val tucked: Boolean = false, val working: Boolean = false, val news: Boolean = false, val music: Boolean = false, val battery: Int? = null, val charging: Boolean = false, val hour: Int = 12, val idleMs: Long = 0)

    fun mood(f: Facts): Mood = when {
        f.voice != null -> f.voice
        f.working -> Mood.Working
        f.tucked -> Mood.Peeking
        f.battery != null && f.battery <= 15 && !f.charging -> Mood.Tired
        f.music -> Mood.Music
        f.news -> Mood.Curious
        (f.hour >= 23 || f.hour < 6) && f.idleMs > 120_000 -> Mood.Sleepy
        else -> Mood.Calm
    }

    fun face(m: Mood): Face = when (m) {
        Mood.Calm -> Face(smile = 0.5f, mouth = 0.6f)
        Mood.Listening -> Face(open = 1f, size = 1.25f, smile = 0.2f, mouth = 0.35f)
        Mood.Thinking -> Face(open = 0.8f, gazeX = 0.5f, gazeY = -0.9f, quirk = 0.25f, mouth = 0.35f, tilt = 6f)
        Mood.Talking -> Face(smile = 0.6f, mouth = 1f)
        Mood.Waving -> Face(open = 1f, bend = 1f, smile = 1f, mouth = 1f, tilt = -5f)
        Mood.Hiding -> Face(open = 0.1f, smile = 0.7f, mouth = 0.8f)
        Mood.Happy -> Face(open = 1f, bend = 1f, smile = 1f, mouth = 1f)
        Mood.Puzzled -> Face(open = 0.9f, quirk = 0.7f, smile = -0.35f, mouth = 0.6f, tilt = -10f)
        Mood.Working -> Face(open = 0.55f, gazeY = 0.5f, mouth = 0.4f)
        Mood.Curious -> Face(size = 1.12f, gazeX = 0.8f, gazeY = -0.8f, smile = 0.6f, mouth = 0.6f)
        Mood.Music -> Face(open = 1f, bend = 0.8f, smile = 0.8f, mouth = 0.8f, tilt = 5f)
        Mood.Tired -> Face(open = 0.35f, gazeY = 0.4f, smile = -0.3f, mouth = 0.5f)
        Mood.Sleepy -> Face(open = 1f, bend = -1f, smile = 0.2f, mouth = 0.3f)
        Mood.Peeking -> Face(open = 1f, size = 1.1f)
        Mood.Dizzy -> Face(open = 0.8f, size = 1.1f, quirk = 0.4f, smile = -0.2f, mouth = 0.7f, tilt = 8f)
        Mood.Splat -> Face(size = 1.25f, smile = -0.5f, mouth = 0.9f, tilt = -7f, cross = true)
        Mood.Whoa -> Face(size = 1.5f, gazeY = 0.5f, mouth = 1f, gasp = 1f)
    }

    /** Let go with a good part of it over the side: it stays there and peeks. Null when it isn't. */
    fun tuck(x: Int, orb: Int, screenW: Int): Int? = when { x < -orb / 4 -> -orb * 45 / 100; x + orb > screenW + orb / 4 -> screenW - orb * 55 / 100; else -> null }
}

enum class Wall { Left, Right, Ceiling, Floor; val side get() = this == Left || this == Right }

/** What it has on for the day. */
enum class Hat { None, Santa, Party, Witch;
    companion object { fun of(d: LocalDate): Hat = when { d.monthValue == 12 && d.dayOfMonth in 18..26 -> Santa; d.monthValue == 12 && d.dayOfMonth == 31 || d.monthValue == 1 && d.dayOfMonth == 1 -> Party; d.monthValue == 10 && d.dayOfMonth in 25..31 -> Witch; else -> None } }
}
/** What it wears because of where it is: [lamp] in the dark, [shades] in the sun. */
data class Outfit(val lamp: Boolean = false, val shades: Boolean = false, val hat: Hat = Hat.None)

/** How much life is in it: that is the phone's battery, nothing made up. */
data class Pep(val level: Int? = null, val charging: Boolean = false, val colors: List<Color> = listOf(Color(0xFF39D0C3), Color(0xFF4F8DFF), Color(0xFF8E7CFF))) {
    /** 1 from sixty percent up or on the charger, down to 0 when almost empty. */
    val vigor: Float get() = if (charging || level == null) 1f else ((level - 5) / 55f).coerceIn(0f, 1f)
}

/** Which way its head and eyes are turned across the screen, -1 to 1 each way, right and down. Read only while drawing. */
class Turned {
    var eyeX by mutableFloatStateOf(0f); var eyeY by mutableFloatStateOf(0f); var headX by mutableFloatStateOf(0f); var headY by mutableFloatStateOf(0f)
    private var going = false
    /** One step towards looking at ([x], [y]): the eyes first, the head after them. False when there is nothing to do, and then nothing is drawn. */
    fun step(x: Float, y: Float, dt: Float): Boolean {
        // A hand always trembles a little. That is not worth a move.
        if (!going && hypot(x - headX, y - headY) < STILL) return false
        val e = 1f - exp(-dt / 0.045f); val h = 1f - exp(-dt / 0.13f)
        eyeX += (x - eyeX) * e; eyeY += (y - eyeY) * e; headX += (x - headX) * h; headY += (y - headY) * h
        going = hypot(x - headX, y - headY) > STILL / 4; return true
    }
    fun front() { eyeX = 0f; eyeY = 0f; headX = 0f; headY = 0f; going = false }
    companion object { const val STILL = 0.03f
        /** How far it can turn its head, in radians. */ const val FAR = 0.42f }
}

/** Where a face is on a ball that is turned: how far each part of it moves and how narrow it gets. Shares of the ball's radius. Pure. */
object Ball {
    class Spot(val x: Float, val y: Float, val wide: Float, val high: Float)
    /** A point at ([x], [y]) on the front, once the ball is turned [yaw] to the right and [pitch] down, in radians. */
    fun at(x: Float, y: Float, yaw: Float, pitch: Float): Spot {
        val z = sqrt((1f - x * x - y * y).coerceAtLeast(0.05f))
        val x1 = x * cos(yaw) + z * sin(yaw); val z1 = z * cos(yaw) - x * sin(yaw); val y1 = y * cos(pitch) + z1 * sin(pitch)
        fun flat(now: Float, then: Float) = (sqrt((1f - now * now).coerceAtLeast(0f)) / sqrt((1f - then * then).coerceAtLeast(0.05f))).coerceIn(0.35f, 1.15f)
        return Spot(x1, y1, flat(x1, x), flat(y1, y))
    }
}

private val INK = Color(0xFF11151F); private val GLOW = Color(0xFF7DF3E6)

/**
 * The helper's face. It blinks and looks about now and then, and holds still in between, so it costs next to nothing while nothing happens.
 * [turned] is where it looks to see you; [follows] false when nobody sees it, and then it doesn't.
 * [level] is how loud you or it are (0..1), for the mouth and the eyes. [body] false draws only the face, for a body that is already there.
 */
@Composable
fun AlfieFace(look: BuddyLook, mood: Mood, modifier: Modifier = Modifier, body: Boolean = true, move: BuddyMove? = null, pep: Pep = Pep(), turned: Turned? = null, outfit: Outfit = Outfit(), style: Style = Style(), awake: Boolean = true, moves: Boolean = true, act: Act? = null, /** False where many of him show what there is: then changing is no show. */ dressing: Boolean = true, /** The sky he follows as sun and moon; null is the real one, now. */ sky: Heaven? = null, level: () -> Float = { 0f }) {
    // New clothes go on with a show: one thing drops into its place, and with more of them he spins round and comes out dressed.
    var wear by remember { mutableStateOf(style) }; val spin = remember { Animatable(0f) }; val puff = remember { Animatable(1f) }; val hatOn = remember { Animatable(1f) }; val faceOn = remember { Animatable(1f) }; val neckOn = remember { Animatable(1f) }
    LaunchedEffect(style, moves && dressing) {
        val was = wear; val parts = listOf(was.paint != style.paint || was.made.copy(art = style.made.art) != style.made, was.top != style.top, was.specs != style.specs, was.neck != style.neck).count { it }
        if (!moves || !dressing || parts == 0 || was.made.shape == style.made.shape && was.paint == style.paint && was.made != style.made) { wear = style; spin.snapTo(0f); return@LaunchedEffect }
        val drop = spring<Float>(0.42f, 260f)
        if (parts > 1 || was.paint != style.paint || was.made.shape != style.made.shape) {
            spin.animateTo(90f, tween(170, easing = androidx.compose.animation.core.FastOutLinearInEasing)); wear = style; launch { puff.snapTo(0f); puff.animateTo(1f, tween(650)) }
            spin.snapTo(-90f); spin.animateTo(0f, spring(0.55f, 220f))
        } else { wear = style; spin.snapTo(0f); val on = when { was.top != style.top -> hatOn; was.specs != style.specs -> faceOn; else -> neckOn }; on.snapTo(0f); on.animateTo(1f, drop) }
    }
    val cloth = remember { Sway() }
    val heaven = if (wear.heavenly) sky ?: androidx.compose.runtime.produceState(Heaven.at(java.time.ZonedDateTime.now())) { while (true) { delay(120_000); value = Heaven.at(java.time.ZonedDateTime.now()) } }.value else null
 val turned = turned ?: remember { Turned() }
    val to = BuddyMind.face(mood); val soft = spring<Float>(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)
    val open by animateFloatAsState(to.open, soft, label = "open"); val bend by animateFloatAsState(to.bend, soft, label = "bend"); val size by animateFloatAsState(to.size, soft, label = "size")
    val gx by animateFloatAsState(to.gazeX, soft, label = "gx"); val gy by animateFloatAsState(to.gazeY, soft, label = "gy"); val quirk by animateFloatAsState(to.quirk, soft, label = "quirk")
    val smile by animateFloatAsState(to.smile, soft, label = "smile"); val mouth by animateFloatAsState(to.mouth, soft, label = "mouth"); val tilt by animateFloatAsState(to.tilt, soft, label = "tilt")
    val lid = remember { Animatable(1f) }; val lookX = remember { Animatable(0f) }; val sway = remember { Animatable(0f) }; val talk = remember { Animatable(0f) }; val roll = remember { Animatable(0f) }
    val vigor by animateFloatAsState(pep.vigor, tween(900), label = "vigor"); val charge by animateFloatAsState(if (pep.charging) 1f else 0f, spring(0.45f, 200f), label = "charge")
    val lamp by animateFloatAsState(if (outfit.lamp) 1f else 0f, tween(900), label = "lamp"); val cool by animateFloatAsState(if (outfit.shades || wear.specs == Specs.Shades) 1f else 0f, spring(0.55f, 180f), label = "shades"); val hide by animateFloatAsState(if (mood == Mood.Hiding) 1f else 0f, spring(0.6f, 600f), label = "hide")
    val hand = remember { Animatable(if (mood == Mood.Waving) 1f else 0f) }; val shake = remember { Animatable(0f) }
    val yawn = remember { Animatable(0f) }; val clock = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }; val worn = pep.vigor < 0.6f
    // His clothes move for as long as he does and a moment after, and then nothing is drawn.
    val loose = wear.top != Topper.None || wear.neck != Neck.None || outfit.hat != Hat.None || wear.heavenly || wear.made.aura != Aura.None
    if (moves && dressing && loose) LaunchedEffect(move, turned) {
        fun now() = listOf(move?.vx ?: 0f, move?.vy ?: 0f, move?.hit ?: 0f, turned.headX)
        var seen = now()
        while (true) { snapshotFlow { now() }.first { it != seen }; var last = 0L; var going = true
            while (going) withFrameNanos { t -> seen = now(); going = cloth.step(seen[0], seen[1], seen[2], seen[3], if (last == 0L) 0.016f else (t - last) / 1e9f); last = t } }
    }
    if (moves) {
        // Power runs over it only on the charger, at twenty steps a second, and not in the dark.
        if (pep.charging && awake) LaunchedEffect(Unit) { while (true) { delay(50); clock.floatValue += 0.05f } }
        LaunchedEffect(mood, worn) {
            if (worn && (mood == Mood.Calm || mood == Mood.Tired || mood == Mood.Curious)) while (true) { delay(Random.nextLong(14_000, 32_000)); launch { lid.animateTo(0.12f, tween(500)); delay(500); lid.animateTo(1f, tween(400)) }; yawn.animateTo(1f, tween(550)); delay(450); yawn.animateTo(0f, tween(450)) } else yawn.snapTo(0f)
        }
        LaunchedEffect(mood) {
            if (mood == Mood.Sleepy) { lid.snapTo(1f); return@LaunchedEffect }
            while (true) {
                delay(Random.nextLong(2_600, 6_500))
                repeat(if (Random.nextInt(5) == 0) 2 else 1) { lid.animateTo(0.08f, tween(70)); lid.animateTo(1f, tween(120)) }
                if (mood == Mood.Calm && Random.nextInt(3) == 0) launch { lookX.animateTo(if (Random.nextBoolean()) 0.8f else -0.8f, tween(180)); delay(700); lookX.animateTo(0f, tween(220)) }
            }
        }
        // A few beats when the music starts, not for the whole song.
        LaunchedEffect(mood) { if (mood == Mood.Music) repeat(8) { sway.animateTo(if (it % 2 == 0) 7f else -7f, tween(300)) }; sway.animateTo(0f, tween(250)) }
        // A little hand comes up from its side, waves, and goes down again.
        LaunchedEffect(mood) {
            if (mood != Mood.Waving) { if (hand.value > 0f) { shake.animateTo(0f, tween(120)); hand.animateTo(0f, tween(180)) }; return@LaunchedEffect }
            launch { hand.animateTo(1f, spring(0.5f, Spring.StiffnessMedium)) }
            repeat(7) { shake.animateTo(if (it % 2 == 0) 26f else -20f, tween(150)) }; shake.animateTo(0f, tween(150))
        }
        // Its eyes go round after a rough landing.
        LaunchedEffect(mood) { roll.snapTo(0f); if (mood == Mood.Dizzy) roll.animateTo(12.6f, tween(1_500)) }
        LaunchedEffect(mood) { if (mood == Mood.Talking) while (true) talk.animateTo(Random.nextFloat() * 0.8f + 0.2f, tween(110)) else talk.animateTo(0f, tween(120)) }
    }
    Canvas(modifier.semantics { contentDescription = "Helper, ${mood.words}" }) {
        val d = this.size.minDimension; val c = center
        // On the move it stretches the way it goes, looks there, and its eyes and mouth open wide. Against a wall it goes flat.
        val vx = move?.vx ?: 0f; val vy = move?.vy ?: 0f; val fast = kotlin.math.hypot(vx, vy).coerceAtMost(1f); val hit = move?.hit ?: 0f; val flatX = hit * (move?.side ?: 0f); val flatY = hit - flatX
        val way = if (fast > 0.02f) Math.toDegrees(kotlin.math.atan2(vy, vx).toDouble()).toFloat() else 0f
        cloth.tick; val pose = act?.pose() ?: Pose.NONE; val round = kotlin.math.cos((spin.value + pose.spin) * 0.017453f); val behind = round < 0f
        val reel = if (mood == Mood.Dizzy && roll.value > 0f) (1f - roll.value / 12.6f) * 1.5f else 0f
        withTransform({ translate(pose.x * d, pose.y * d); rotate(pose.lean, c + Offset(0f, d * 0.4f)); scale(kotlin.math.abs(round).coerceAtLeast(0.06f), 1f, c); rotate(way, c); scale(1f + 0.13f * fast, 1f - 0.17f * fast, c); rotate(-way, c); scale(1f - 0.28f * flatX + 0.12f * flatY, 1f - 0.28f * flatY + 0.12f * flatX, c)
            // Low on power it sags a little; a fresh charge puffs it up for a moment.
            scale(1f + 0.03f * (1f - vigor) + 0.06f * (charge - 1f).coerceAtLeast(0f), 1f - 0.06f * (1f - vigor) + 0.06f * (charge - 1f).coerceAtLeast(0f), c + Offset(0f, d * 0.45f)) }) {
            if (body && lamp > 0f) glow(d, c, lamp)
            if (body && charge > 0f) aura(d, c, pep.colors, charge.coerceIn(0f, 1f), clock.floatValue)
            // Its head turns to you. Asleep, dizzy or flat on a wall it doesn't, flying it looks where it goes, and thinking it looks away a bit.
            val heed = when (mood) { Mood.Sleepy, Mood.Dizzy, Mood.Splat -> 0f; Mood.Thinking -> 0.5f; else -> 1f } * (1f - fast) * (if (look == BuddyLook.Bot) 0.42f else 1f) * if (body) 1f else 0f
            val yaw = turned.headX * Turned.FAR * heed; val pitch = turned.headY * Turned.FAR * heed
            if (body) { aura(wear.made.aura, d, c, cloth.whirl, wear.high, wear.low, false); heaven?.let { heavenLight(it, d, c, cloth.whirl * 0.05f) }; back(wear.neck, d, c, cloth.whirl + pose.y * 4_000f, cloth.rush, maxOf(pose.flame, pose.blow)); if (!behind) cape(wear.neck, d, c, cloth.blowX, cloth.blowY - 0.7f * pose.blow); if (heaven != null) heavenBall(heaven, d, c, Offset(yaw, pitch) * (d * 0.10f)) else body(look, d, c, 1f - vigor, Offset(yaw, pitch), wear); aura(wear.made.aura, d, c, cloth.whirl, wear.high, wear.low, true) }
            if (body && charge > 0f) charged(look, d, c, pep.colors, charge.coerceIn(0f, 1f), pep.level ?: 100, clock.floatValue)
            // The moods that show nothing else show how tired it is.
            val slump = if (mood == Mood.Calm || mood == Mood.Peeking || mood == Mood.Curious || mood == Mood.Working) 1f - vigor else 0f
            val f = Face(maxOf(open * lid.value * (1f - 0.5f * slump), fast), bend * (1f - fast), gx + lookX.value + turned.eyeX * 0.6f * heed + vx.coerceIn(-1f, 1f) * 1.5f + reel * kotlin.math.cos(roll.value), gy + 0.55f * slump + turned.eyeY * 0.6f * heed + vy.coerceIn(-1f, 1f) * 1.5f + reel * kotlin.math.sin(roll.value),
                size * (1f + 0.35f * fast + 0.12f * if (mood == Mood.Listening) level() else 0f), quirk, smile - 0.65f * slump, maxOf(mouth, fast, yawn.value), cross = to.cross)
            if (!behind) rotate(tilt + sway.value, c) { face(look, d, c, f, made = wear.made, eye = if (wear.made.eye >= 0) Color(0xFF000000 or wear.made.eye.toLong()) else if (heaven != null && body) INK else null, wink = pose.wink, yaw = yaw, pitch = pitch, talk = maxOf(talk.value, to.gasp, yawn.value * 1.5f, if (fast > 0.3f) fast else 0f, if (mood == Mood.Talking) level() else 0f))
                val turn = Offset(yaw, pitch) * (d * 0.36f)
                // The sun wins from other glasses, and your own hat from the day's.
                if (cool > 0.01f) shades(d, c + turn, cool) else if (wear.specs != Specs.None) withTransform({ translate(0f, -(1f - faceOn.value) * d * 0.5f) }) { specs(wear.specs, d, c + turn) }
                if (body) {
                    withTransform({ rotate(if (wear.neck.hangs) cloth.hang + pose.hang else 0f, c + Offset(0f, d * 0.2f)); scale(neckOn.value.coerceAtLeast(0f), neckOn.value.coerceAtLeast(0f), c + Offset(0f, d * 0.36f)) }) { neck(wear.neck, d, c + turn * 0.2f) }
                    // Asleep he has his nightcap on, whatever he wears by day.
                    val at = c + turn * 0.35f; val top = if (mood == Mood.Sleepy && wear.top != Topper.Space) Topper.Nightcap else wear.top
                    withTransform({ translate(0f, -(cloth.lift + pose.hatLift + 0.55f * (1f - hatOn.value)) * d); if (top != Topper.Space) rotate(cloth.hat + pose.hatTurn, at + Offset(0f, -d * 0.28f)) }) { if (top != Topper.None) topper(top, d, at, cloth.whirl) else if (outfit.hat != Hat.None) hat(outfit.hat, d, at) }
                }
                if (hide > 0.01f) hiding(look, d, c + turn, hide) }
            // From behind you only see the back of his hat.
            else if (body && wear.top != Topper.None) topper(wear.top, d, c, cloth.whirl)
        }
        if (puff.value < 1f) sparks(d, c, puff.value, 1f - puff.value, puff.value * 70f)
        if (pose.sparks > 0.02f) sparks(d, c, 0.5f + 0.3f * pose.sparks, pose.sparks, (act?.t?.value ?: 0f) * 240f)
        if (mood == Mood.Sleepy) for (k in 0..1) z(c + Offset(d * (0.22f + k * 0.11f), -d * (0.24f + k * 0.11f)), d * (0.07f + k * 0.03f))
        if (mood == Mood.Music) phones(d, c)
        if (hand.value > 0.01f) hand(look, d, c, hand.value, shake.value)
    }
}

/** In the dark it is a little lamp. Steady: nothing is drawn again for it. */
private fun DrawScope.glow(d: Float, c: Offset, a: Float) = drawCircle(Brush.radialGradient(0.7f to Bits.LAMP.copy(alpha = 0.95f * a), 0.86f to Bits.LAMP.copy(alpha = 0.4f * a), 1f to Color.Transparent, center = c, radius = d * 0.62f), d * 0.62f, c)

/** Sunglasses, which come down onto its nose. */
private fun DrawScope.shades(d: Float, c: Offset, on: Float) {
    val y = c.y - d * 0.035f - d * 0.5f * (1f - on); val a = on.coerceIn(0f, 1f); val frame = Color(0xFFFFC857)
    drawLine(frame, Offset(c.x - d * 0.36f, y - d * 0.06f), Offset(c.x + d * 0.36f, y - d * 0.06f), d * 0.035f, StrokeCap.Round, alpha = a)
    for (s in intArrayOf(-1, 1)) { val x = c.x + s * d * 0.165f; val lens = Path().apply { moveTo(x - d * 0.135f, y - d * 0.07f); lineTo(x + d * 0.135f, y - d * 0.07f); quadraticTo(x + d * 0.135f, y + d * 0.1f, x, y + d * 0.1f); quadraticTo(x - d * 0.135f, y + d * 0.1f, x - d * 0.135f, y - d * 0.07f); close() }
        drawPath(lens, Brush.verticalGradient(listOf(Color(0xFF05070C), Color(0xFF34406B)), y - d * 0.07f, y + d * 0.1f), alpha = a); drawPath(lens, frame, alpha = a, style = Stroke(d * 0.022f)); drawLine(Color.White, Offset(x - d * 0.07f, y + d * 0.01f), Offset(x - d * 0.02f, y - d * 0.045f), d * 0.022f, StrokeCap.Round, alpha = 0.7f * a) }
}

/** Both mittens over its eyes, thumbs in. Tinted, or they would look like eyes themselves. */
private fun DrawScope.hiding(look: BuddyLook, d: Float, c: Offset, up: Float) {
    val a = up.coerceIn(0f, 1f); val skin = if (look == BuddyLook.Bot) Color(0xFFB9C2FF) else Color(0xFFCFC6FF); val s = d * 0.3f
    for (side in intArrayOf(-1, 1)) { val at = c + Offset(side * d * 0.15f, d * (0.42f - 0.44f * up))
        rotate(side * -14f, at) {
            fun mitt(grow: Float, ink: Color) {
                rotate(side * -48f, at + Offset(-side * s * 0.28f, s * 0.28f)) { drawRoundRect(ink, at + Offset(-side * s * 0.28f - s * 0.15f - grow, -s * 0.28f - grow), Size(s * 0.3f + 2 * grow, s * 0.6f + 2 * grow), CornerRadius(s * 0.15f + grow), alpha = a) }
                drawRoundRect(ink, at + Offset(-s * 0.45f - grow, -s * 0.62f - grow), Size(s * 0.9f + 2 * grow, s * 1.24f + 2 * grow), CornerRadius(s * 0.42f + grow), alpha = a)
            }
            mitt(d * 0.022f, INK); mitt(0f, skin)
            for (k in intArrayOf(-1, 1)) drawLine(INK, at + Offset(k * s * 0.15f, -s * 0.5f), at + Offset(k * s * 0.15f, -s * 0.08f), d * 0.016f, StrokeCap.Round, alpha = 0.45f * a)
        } }
}

private fun DrawScope.hat(h: Hat, d: Float, c: Offset) {
    val top = c + Offset(0f, -d * 0.33f); val w = d * 0.3f
    rotate(-10f, top) { when (h) {
        Hat.Santa -> { drawPath(Path().apply { moveTo(top.x - w, top.y); quadraticTo(top.x - w * 0.5f, top.y - d * 0.22f, top.x + w * 0.5f, top.y - d * 0.17f); quadraticTo(top.x + w * 1.25f, top.y - d * 0.13f, top.x + w * 1.2f, top.y + d * 0.03f); lineTo(top.x + w, top.y); close() }, Brush.verticalGradient(listOf(Color(0xFFFF4B4B), Color(0xFFC61F2E)), top.y - d * 0.2f, top.y))
            drawRoundRect(Color.White, Offset(top.x - w * 1.08f, top.y - d * 0.035f), Size(w * 2.16f, d * 0.085f), CornerRadius(d * 0.045f)); drawCircle(Color.White, d * 0.055f, Offset(top.x + w * 1.22f, top.y + d * 0.05f)) }
        Hat.Party -> { val cone = Path().apply { moveTo(top.x - w * 0.6f, top.y + d * 0.02f); lineTo(top.x, top.y - d * 0.2f); lineTo(top.x + w * 0.6f, top.y + d * 0.02f); close() }; drawPath(cone, Brush.linearGradient(listOf(Color(0xFF7DF3E6), Color(0xFFB7A6FF)), top - Offset(w, 0f), top + Offset(w, 0f)))
            for ((x, y) in listOf(-0.25f to -0.02f, 0.18f to -0.04f, 0f to -0.1f)) drawCircle(Color(0xFFFFE066), d * 0.02f, top + Offset(x * w, y * d)); drawPath(Bits.star(top - Offset(0f, d * 0.19f), d * 0.05f), Color(0xFFFFE066)) }
        Hat.Witch -> { drawPath(Path().apply { moveTo(top.x - w * 0.7f, top.y); lineTo(top.x + w * 0.15f, top.y - d * 0.2f); lineTo(top.x + w * 0.7f, top.y); close() }, Color(0xFF43307A)); drawRoundRect(Color(0xFFFF9F45), Offset(top.x - w * 0.62f, top.y - d * 0.045f), Size(w * 1.24f, d * 0.04f), CornerRadius(d * 0.01f)); drawOval(Color(0xFF35265F), Offset(top.x - w * 1.25f, top.y - d * 0.015f), Size(w * 2.5f, d * 0.07f)) }
        Hat.None -> Unit
    } }
}

/** Its own light, breathing, while it charges. */
private fun DrawScope.aura(d: Float, c: Offset, colors: List<Color>, a: Float, s: Float) {
    val glow = colors[colors.size / 2]; val b = 0.65f + 0.35f * GlowMath.breath(s * 1.2f)
    drawCircle(Brush.radialGradient(0.72f to glow.copy(alpha = 0.75f * a * b), 1f to Color.Transparent, center = c, radius = d * 0.58f), d * 0.58f, c)
}

/** The battery inside it, as full as the phone's, and sparks running round the outside. */
private fun DrawScope.charged(look: BuddyLook, d: Float, c: Offset, colors: List<Color>, a: Float, level: Int, s: Float) {
    val room = Path().apply { if (look == BuddyLook.Bot) addRoundRect(androidx.compose.ui.geometry.RoundRect(c.x - d * 0.35f, c.y - d * 0.25f, c.x + d * 0.35f, c.y + d * 0.31f, CornerRadius(d * 0.2f))) else addOval(androidx.compose.ui.geometry.Rect(c, d * (if (look == BuddyLook.Dots) 0.435f else 0.47f))) }
    val box = room.getBounds(); val y = box.bottom - box.height * (level / 100f) * a
    clipPath(room) { for (k in 0..1) {
        val wave = Path().apply { moveTo(box.left, box.bottom); for (i in 0..12) { val q = i / 12f; lineTo(box.left + box.width * q, y + d * 0.02f * k + d * 0.022f * kotlin.math.sin(q * 6.28f * (1.1f + 0.3f * k) + s * (2.4f + k) + k * 2f)) }; lineTo(box.right, box.bottom); close() }
        drawPath(wave, Brush.verticalGradient(listOf(colors.first().copy(alpha = 0.55f), colors.last().copy(alpha = 0.35f)), y, box.bottom.coerceAtLeast(y + 1f)), alpha = a * (0.8f - 0.3f * k))
    } }
    val beat = (s * 9f).toInt()
    for (k in 0..3) {
        val live = GlowMath.smooth(0.7f + 1.2f * kotlin.math.sin(s * (1.9f + k * 0.5f) + k * 2.1f)); if (live < 0.05f) continue
        val from = s * (1.1f + 0.3f * k) * (if (k % 2 == 1) -1 else 1) + k * 1.9f; val p = Path()
        for (i in 0..9) { val t = from + i * 0.085f; val r = d * (0.505f + 0.035f * GlowMath.jag(i, beat, k) * minOf(1f, i / 2f, (9 - i) / 2f)); val x = c.x + r * kotlin.math.cos(t); val yy = c.y + r * kotlin.math.sin(t); if (i == 0) p.moveTo(x, yy) else p.lineTo(x, yy) }
        drawPath(p, colors[k % colors.size], alpha = 0.6f * a * live, style = Stroke(d * 0.05f, cap = StrokeCap.Round)); drawPath(p, Color.White, alpha = 0.95f * a * live, style = Stroke(d * 0.018f, cap = StrokeCap.Round))
    }
}

/** [worn] is how far down its battery is, 0..1: its colours go dull, and then red. */
private fun DrawScope.body(look: BuddyLook, d: Float, c: Offset, worn: Float, to: Offset = Offset.Zero, style: Style = Style()) {
    // Turned, more of its side shows on the far side of the black, and the shine moves over the ball.
    val dark = c + to * (d * 0.024f); val shine = to * (d * 0.10f)
    val high = lerp(style.high, Color(0xFFB04A5C), worn * 0.85f); val low = lerp(style.low, Color(0xFF7A5566), worn * 0.85f); val m = style.made
    // His own round body stays as it always was until you change more than its colour.
    if (m.shape != Shape.Own || m.skin != Skin.None || m.art.lines.isNotEmpty()) { madeBody(if (m.shape == Shape.Own && look == BuddyLook.Bot) m.copy(shape = Shape.Cube) else m, look == BuddyLook.Dots || look == BuddyLook.Bot, high, low, d, c, to); return }
    val all = Brush.linearGradient(listOf(high, low), c - Offset(d / 2, d / 2), c + Offset(d / 2, d / 2))
    when (look) {
        BuddyLook.Dots -> { drawCircle(all, d * 0.47f, c); drawCircle(INK, d * 0.435f, dark); drawCircle(Color.White.copy(alpha = 0.10f), d * 0.16f, c + shine + Offset(-d * 0.17f, -d * 0.24f)) }
        BuddyLook.Bot -> {
            drawLine(Color(0xFFB9C2FF), c + Offset(0f, -d * 0.36f), c + Offset(0f, -d * 0.45f), d * 0.035f, StrokeCap.Round); drawCircle(GLOW, d * 0.045f, c + Offset(0f, -d * 0.45f))
            drawRoundRect(all, c + Offset(-d * 0.44f, -d * 0.36f), Size(d * 0.88f, d * 0.80f), CornerRadius(d * 0.28f))
            drawRoundRect(INK, c + to * (d * 0.07f) + Offset(-d * 0.35f, -d * 0.25f), Size(d * 0.70f, d * 0.56f), CornerRadius(d * 0.2f))
        }
        else -> { drawCircle(all, d * 0.47f, c); drawCircle(Color.White.copy(alpha = 0.22f), d * 0.12f, c + shine + Offset(-d * 0.2f, -d * 0.25f)) }
    }
}

private fun DrawScope.face(look: BuddyLook, d: Float, c: Offset, f: Face, talk: Float, made: Making = Making.NONE, eye: Color? = null, wink: Float = 0f, yaw: Float = 0f, pitch: Float = 0f) {
    // Every part of the face lies on a ball: as that turns, it slides round and gets narrower towards the edge.
    val ball = d * 0.47f; val turns = yaw != 0f || pitch != 0f
    fun on(at: Offset, draw: DrawScope.() -> Unit) { if (!turns) { draw(); return }; val p = (at - c) / ball; val s = Ball.at(p.x, p.y, yaw, pitch)
        withTransform({ translate((s.x - p.x) * ball, (s.y - p.y) * ball); scale(s.wide, s.high, at) }) { draw() } }
    val eye = eye ?: if (look == BuddyLook.Bot) GLOW else Color.White; val r = d * 0.085f * f.size; val apart = d * 0.155f
    val mid = c + Offset(f.gazeX * d * 0.05f, f.gazeY * d * 0.05f - d * 0.035f)
    if (made.eyes == Eyes.Visor && !f.cross && kotlin.math.abs(f.bend) < 0.6f) on(mid) { madeEye(Eyes.Visor, mid, d * 0.12f * f.size, d * 0.10f * f.size * f.open, 0f, Offset(f.gazeX, f.gazeY), eye); drawCircle(Color.White.copy(alpha = 0.9f), d * 0.024f, mid + Offset(f.gazeX * d * 0.09f, 0f)) }
    else for (seat in made.eyes.seats()) { val side = if (seat < 0) -1 else 1; val one = seat == 0f; val r = r * made.eyes.grow
        val at = mid + Offset(seat * apart, (if (one) 0f else -side * f.quirk * d * 0.05f) + if (made.eyes == Eyes.Three && one) -d * 0.05f else 0f); val tall = r * (if (look == BuddyLook.Drop) 1.25f else 1.15f) * (1 + side * f.quirk * 0.3f)
        val curve = kotlin.math.abs(f.bend)
        // Between a round eye and a curve, the round one closes while the curve grows out of it.
        on(at) { if (f.cross) for (k in intArrayOf(-1, 1)) drawLine(eye, at + Offset(-r, -r * k), at + Offset(r, r * k), d * 0.045f, StrokeCap.Round)
        else if (curve < 0.6f) {
            val h = (tall * f.open * (if (side == 1) 1f - wink else 1f) * (1 - curve)).coerceAtLeast(r * 0.16f)
            if (made.eyes != Eyes.Own) { madeEye(made.eyes, at, r, h, seat, Offset(f.gazeX, f.gazeY), eye); return@on }
            drawRoundRect(eye, at - Offset(r, h), Size(2 * r, 2 * h), CornerRadius(minOf(r, h)))
            if (look == BuddyLook.Drop && f.open > 0.4f) { drawCircle(INK, r * 0.58f, at + Offset(f.gazeX * r * 0.35f, f.gazeY * r * 0.35f)); drawCircle(Color.White, r * 0.2f, at + Offset(r * 0.2f, -r * 0.25f)) }
        } else {
            val up = -kotlin.math.sign(f.bend) * r * 1.1f * curve
            drawPath(Path().apply { moveTo(at.x - r, at.y - up / 2); quadraticTo(at.x, at.y + up * 1.3f, at.x + r, at.y - up / 2) }, eye, style = Stroke(d * 0.045f, cap = StrokeCap.Round))
        } }
    }
    if (look == BuddyLook.Drop && f.smile > 0.3f) for (side in intArrayOf(-1, 1)) (mid + Offset(side * d * 0.27f, d * 0.12f)).let { at -> on(at) { drawCircle(Color(0xFFFF9EC4).copy(alpha = 0.55f), d * 0.05f, at) } }
    if (f.mouth > 0.05f) {
        val m = mid + Offset(0f, d * 0.165f); val w = d * 0.075f * f.mouth
        on(m) { if (talk > 0.12f) drawOval(eye, m - Offset(w * 0.75f, d * 0.05f * talk), Size(w * 1.5f, d * 0.1f * talk))
        else if (made.mouth != Mouth.Own) madeMouth(made.mouth, m, w, f.smile, d, eye)
        else drawPath(Path().apply { moveTo(m.x - w, m.y - f.smile * d * 0.015f); quadraticTo(m.x, m.y + f.smile * d * 0.06f, m.x + w, m.y - f.smile * d * 0.015f) }, eye, style = Stroke(d * 0.03f, cap = StrokeCap.Round)) }
    }
}

/** What of him doesn't move by itself, [d] wide round [c], for a place that only gets pictures of him: his body and what hangs behind it. */
fun DrawScope.alfieBack(look: BuddyLook, style: Style, d: Float, c: Offset) { back(style.neck, d, c, 0f, 0f, 0f); cape(style.neck, d, c); aura(style.made.aura, d, c, 0f, style.high, style.low, false); body(look, d, c, 0f, style = style); aura(style.made.aura, d, c, 0f, style.high, style.low, true) }
/** The rest of his clothes, which go over his face. */
fun DrawScope.alfieFront(style: Style, d: Float, c: Offset) { if (style.specs == Specs.Shades) shades(d, c, 1f) else specs(style.specs, d, c); neck(style.neck, d, c); topper(style.top, d, c) }

/** A mitten at its side, up by [out] and turned by [turn] degrees about the wrist. */
private fun DrawScope.hand(look: BuddyLook, d: Float, c: Offset, out: Float, turn: Float) {
    val wrist = c + Offset(d * 0.33f, d * (0.42f - 0.10f * out)); val s = d * 0.24f * out.coerceIn(0f, 1.15f)
    rotate(18f + turn, wrist) {
        fun mitt(grow: Float, colour: Color) {
            drawRoundRect(colour, Offset(wrist.x - s * 0.42f - grow, wrist.y - s * 1.12f - grow), Size(s * 0.84f + 2 * grow, s * 1.18f + 2 * grow), CornerRadius(s * 0.42f + grow))
            rotate(-42f, wrist + Offset(-s * 0.2f, -s * 0.35f)) { drawRoundRect(colour, Offset(wrist.x - s * 0.36f - grow, wrist.y - s * 0.95f - grow), Size(s * 0.34f + 2 * grow, s * 0.7f + 2 * grow), CornerRadius(s * 0.17f + grow)) }
        }
        // Dark round it, so it stands out from the body and from whatever is behind.
        mitt(d * 0.022f, INK); mitt(0f, if (look == BuddyLook.Bot) GLOW else Color.White)
    }
}

private fun DrawScope.z(at: Offset, s: Float) = drawPath(Path().apply { moveTo(at.x - s / 2, at.y - s / 2); lineTo(at.x + s / 2, at.y - s / 2); lineTo(at.x - s / 2, at.y + s / 2); lineTo(at.x + s / 2, at.y + s / 2) }, Color.White.copy(alpha = 0.85f), style = Stroke(s * 0.2f, cap = StrokeCap.Round))

private fun DrawScope.phones(d: Float, c: Offset) {
    val band = Color(0xFFFFC857)
    drawArc(band, 200f, 140f, false, c - Offset(d * 0.42f, d * 0.42f), Size(d * 0.84f, d * 0.84f), style = Stroke(d * 0.05f, cap = StrokeCap.Round))
    for (side in intArrayOf(-1, 1)) drawRoundRect(band, c + Offset(side * d * 0.42f - d * 0.055f, -d * 0.12f), Size(d * 0.11f, d * 0.24f), CornerRadius(d * 0.05f))
}
