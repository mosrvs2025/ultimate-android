package app.ultimate.orb

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.ultimate.core.motionOn
import app.ultimate.glow.GlowMath
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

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

object Buddy {
    private fun prefs(c: Context) = c.getSharedPreferences("orb", Context.MODE_PRIVATE)
    fun look(c: Context): BuddyLook = runCatching { BuddyLook.valueOf(prefs(c).getString("look", null)!!) }.getOrDefault(BuddyLook.Dots)
    fun setLook(c: Context, l: BuddyLook) { prefs(c).edit().putString("look", l.name).apply(); looks.value = l }
    /** A tap talks, and holding opens the tools; or the other way round. */
    fun tapTalks(c: Context) = prefs(c).getBoolean("tapTalks", true)
    fun setTapTalks(c: Context, on: Boolean) { prefs(c).edit().putBoolean("tapTalks", on).apply() }

    /** It bumped into something, at this place on the screen: home makes ripples there. */
    data class Bump(val x: Float, val y: Float, val strength: Float)
    val bumps = kotlinx.coroutines.flow.MutableSharedFlow<Bump>(extraBufferCapacity = 8)

    /** What it wears because of the light and the day. */
    val outfit = MutableStateFlow(Outfit())
    /** Whether it dresses up on the days people do. */
    fun dresses(c: Context) = prefs(c).getBoolean("dresses", true)
    fun setDresses(c: Context, on: Boolean) { prefs(c).edit().putBoolean("dresses", on).apply(); dress(c) }
    fun dress(c: Context) { outfit.value = outfit.value.copy(hat = if (dresses(c)) Hat.of(java.time.LocalDate.now()) else Hat.None) }

    /** What you dressed him in, and how he talks. */
    val style = MutableStateFlow<Style?>(null)
    fun style(c: Context): Style = style.value ?: Style.decode(prefs(c).getString("style", null)).also { style.value = it }
    fun setStyle(c: Context, s: Style) { prefs(c).edit().putString("style", s.encode()).apply(); style.value = s }

    /** He waved back just now. */
    val waved = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** What the voice card is doing right now, for the one floating outside it. */
    val voice = MutableStateFlow<Mood?>(null)
    /** Whether letting go fast throws it. */
    /** A game is on screen, and he is in it: then he isn't over it as well. */
    val playing = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Ultimate's shade is down, with his face in it. */
    val shade = MutableStateFlow(false)
    /** Offers a game when you keep throwing him. */
    fun games(c: Context) = prefs(c).getBoolean("games", true)
    fun setGames(c: Context, on: Boolean) { prefs(c).edit().putBoolean("games", on).apply() }
    fun tosses(c: Context) = prefs(c).getBoolean("toss", true)
    fun setTosses(c: Context, on: Boolean) { prefs(c).edit().putBoolean("toss", on).apply() }
    /** Whether it has something to say when you play with it, and whether it says it out loud too. */
    fun banter(c: Context) = prefs(c).getBoolean("banter", true)
    fun setBanter(c: Context, on: Boolean) { prefs(c).edit().putBoolean("banter", on).apply() }
    fun aloud(c: Context) = prefs(c).getBoolean("aloud", true)
    fun setAloud(c: Context, on: Boolean) { prefs(c).edit().putBoolean("aloud", on).apply() }
    /** Whether it feels the phone move: jerks, turns and falls. */
    fun senses(c: Context) = prefs(c).getBoolean("senses", true)
    fun setSenses(c: Context, on: Boolean) { prefs(c).edit().putBoolean("senses", on).apply(); sensing.value = on }
    val sensing = MutableStateFlow<Boolean?>(null)
    /** Whether it keeps looking at you when the phone tilts. */
    fun watches(c: Context) = prefs(c).getBoolean("watches", true)
    fun setWatches(c: Context, on: Boolean) { prefs(c).edit().putBoolean("watches", on).apply(); watching.value = on }
    val watching = MutableStateFlow<Boolean?>(null)
    /** False while the floating one is out of sight. */
    val shown = MutableStateFlow(true)
    /** Whether it has a word about the phone: plugged in, running low, Wi-Fi. */
    fun vibes(c: Context) = prefs(c).getBoolean("vibes", true)
    fun setVibes(c: Context, on: Boolean) { prefs(c).edit().putBoolean("vibes", on).apply() }
    /** The battery, which is how much life is in it. */
    val pep = MutableStateFlow(Pep())
    /** False while the screen is off: then nothing moves. */
    val awake = MutableStateFlow(true)
    /** Up to when you have seen what is waiting; the number counts from here. */
    fun seen(c: Context) = prefs(c).getLong("seen", 0L).let { if (it > 0) it else System.currentTimeMillis().also { t -> prefs(c).edit().putLong("seen", t).apply() } }
    fun see(c: Context) { prefs(c).edit().putLong("seen", System.currentTimeMillis()).apply(); news.value = 0 }
    /** How many notifications are waiting that you haven't looked at. */
    val news = MutableStateFlow(0)
    /** Set when the look is changed, so a floating one changes with it. */
    val looks = MutableStateFlow<BuddyLook?>(null)
}

private val INK = Color(0xFF11151F); private val GLOW = Color(0xFF7DF3E6)

/**
 * The helper's face. It blinks and looks about now and then, and holds still in between, so it costs next to nothing while nothing happens.
 * [turned] is where it looks to see you; [follows] false when nobody sees it, and then it doesn't.
 * [level] is how loud you or it are (0..1), for the mouth and the eyes. [body] false draws only the face, for a body that is already there.
 */
@Composable
fun BuddyFace(look: BuddyLook, mood: Mood, modifier: Modifier = Modifier, body: Boolean = true, move: BuddyMove? = null, pep: Pep = Pep(), turned: Turned = Gaze.now, follows: Boolean = true, outfit: Outfit = Outfit(), style: Style? = null, level: () -> Float = { 0f }) {
    val chosen by Buddy.style.collectAsState(); val context = LocalContext.current; val wear = style ?: chosen ?: remember { Buddy.style(context) }
    val to = BuddyMind.face(mood); val soft = spring<Float>(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)
    val open by animateFloatAsState(to.open, soft, label = "open"); val bend by animateFloatAsState(to.bend, soft, label = "bend"); val size by animateFloatAsState(to.size, soft, label = "size")
    val gx by animateFloatAsState(to.gazeX, soft, label = "gx"); val gy by animateFloatAsState(to.gazeY, soft, label = "gy"); val quirk by animateFloatAsState(to.quirk, soft, label = "quirk")
    val smile by animateFloatAsState(to.smile, soft, label = "smile"); val mouth by animateFloatAsState(to.mouth, soft, label = "mouth"); val tilt by animateFloatAsState(to.tilt, soft, label = "tilt")
    val lid = remember { Animatable(1f) }; val lookX = remember { Animatable(0f) }; val sway = remember { Animatable(0f) }; val talk = remember { Animatable(0f) }; val roll = remember { Animatable(0f) }
    val vigor by animateFloatAsState(pep.vigor, tween(900), label = "vigor"); val charge by animateFloatAsState(if (pep.charging) 1f else 0f, spring(0.45f, 200f), label = "charge")
    val lamp by animateFloatAsState(if (outfit.lamp) 1f else 0f, tween(900), label = "lamp"); val cool by animateFloatAsState(if (outfit.shades || wear.specs == Specs.Shades) 1f else 0f, spring(0.55f, 180f), label = "shades"); val hide by animateFloatAsState(if (mood == Mood.Hiding) 1f else 0f, spring(0.6f, 600f), label = "hide")
    val hand = remember { Animatable(if (mood == Mood.Waving) 1f else 0f) }; val shake = remember { Animatable(0f) }
    val yawn = remember { Animatable(0f) }; val clock = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }; val awake by Buddy.awake.collectAsState(); val worn = pep.vigor < 0.6f
    if (motionOn()) {
        if (body && follows && turned === Gaze.now) Follow(awake)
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
        val reel = if (mood == Mood.Dizzy && roll.value > 0f) (1f - roll.value / 12.6f) * 1.5f else 0f
        withTransform({ rotate(way, c); scale(1f + 0.13f * fast, 1f - 0.17f * fast, c); rotate(-way, c); scale(1f - 0.28f * flatX + 0.12f * flatY, 1f - 0.28f * flatY + 0.12f * flatX, c)
            // Low on power it sags a little; a fresh charge puffs it up for a moment.
            scale(1f + 0.03f * (1f - vigor) + 0.06f * (charge - 1f).coerceAtLeast(0f), 1f - 0.06f * (1f - vigor) + 0.06f * (charge - 1f).coerceAtLeast(0f), c + Offset(0f, d * 0.45f)) }) {
            if (body && lamp > 0f) glow(d, c, lamp)
            if (body && charge > 0f) aura(d, c, pep.colors, charge.coerceIn(0f, 1f), clock.floatValue)
            // Its head turns to you. Asleep, dizzy or flat on a wall it doesn't, flying it looks where it goes, and thinking it looks away a bit.
            val heed = when (mood) { Mood.Sleepy, Mood.Dizzy, Mood.Splat -> 0f; Mood.Thinking -> 0.5f; else -> 1f } * (1f - fast) * (if (look == BuddyLook.Bot) 0.42f else 1f) * if (body) 1f else 0f
            val yaw = turned.headX * Turned.FAR * heed; val pitch = turned.headY * Turned.FAR * heed
            if (body) { cape(wear.neck, d, c); body(look, d, c, 1f - vigor, Offset(yaw, pitch), wear.paint) }
            if (body && charge > 0f) charged(look, d, c, pep.colors, charge.coerceIn(0f, 1f), pep.level ?: 100, clock.floatValue)
            // The moods that show nothing else show how tired it is.
            val slump = if (mood == Mood.Calm || mood == Mood.Peeking || mood == Mood.Curious || mood == Mood.Working) 1f - vigor else 0f
            val f = Face(maxOf(open * lid.value * (1f - 0.5f * slump), fast), bend * (1f - fast), gx + lookX.value + turned.eyeX * 0.6f * heed + vx.coerceIn(-1f, 1f) * 1.5f + reel * kotlin.math.cos(roll.value), gy + 0.55f * slump + turned.eyeY * 0.6f * heed + vy.coerceIn(-1f, 1f) * 1.5f + reel * kotlin.math.sin(roll.value),
                size * (1f + 0.35f * fast + 0.12f * if (mood == Mood.Listening) level() else 0f), quirk, smile - 0.65f * slump, maxOf(mouth, fast, yawn.value), cross = to.cross)
            rotate(tilt + sway.value, c) { face(look, d, c, f, yaw = yaw, pitch = pitch, talk = maxOf(talk.value, to.gasp, yawn.value * 1.5f, if (fast > 0.3f) fast else 0f, if (mood == Mood.Talking) level() else 0f))
                val turn = Offset(yaw, pitch) * (d * 0.36f)
                // The sun wins from other glasses, and your own hat from the day's.
                if (cool > 0.01f) shades(d, c + turn, cool) else specs(wear.specs, d, c + turn)
                if (body) { neck(wear.neck, d, c + turn * 0.2f); if (wear.top != Topper.None) topper(wear.top, d, c + turn * 0.35f) else if (outfit.hat != Hat.None) hat(outfit.hat, d, c + turn * 0.35f) }
                if (hide > 0.01f) hiding(look, d, c + turn, hide) }
        }
        if (mood == Mood.Sleepy) for (k in 0..1) z(c + Offset(d * (0.22f + k * 0.11f), -d * (0.24f + k * 0.11f)), d * (0.07f + k * 0.03f))
        if (mood == Mood.Music) phones(d, c)
        if (hand.value > 0.01f) hand(look, d, c, hand.value, shake.value)
    }
}

/** The phone's motion is only listened to while this is on the screen, the screen is on, and you want it. */
@Composable
private fun Follow(awake: Boolean) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val set by Buddy.watching.collectAsState(); val on = awake && (set ?: Buddy.watches(c))
    DisposableEffect(on, owner) {
        var held = false
        fun hold(want: Boolean) { if (want != held) { held = want; if (want) Gaze.hold(c) else Gaze.drop() } }
        val eye = LifecycleEventObserver { _, _ -> hold(on && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
        owner.lifecycle.addObserver(eye); onDispose { owner.lifecycle.removeObserver(eye); hold(false) }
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
private fun DrawScope.body(look: BuddyLook, d: Float, c: Offset, worn: Float, to: Offset = Offset.Zero, paint: Paint = Paint.Sky) {
    // Turned, more of its side shows on the far side of the black, and the shine moves over the ball.
    val dark = c + to * (d * 0.024f); val shine = to * (d * 0.10f)
    val all = Brush.linearGradient(listOf(lerp(Color(paint.a), Color(0xFFB04A5C), worn * 0.85f), lerp(Color(paint.b), Color(0xFF7A5566), worn * 0.85f)), c - Offset(d / 2, d / 2), c + Offset(d / 2, d / 2))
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

private fun DrawScope.face(look: BuddyLook, d: Float, c: Offset, f: Face, talk: Float, yaw: Float = 0f, pitch: Float = 0f) {
    // Every part of the face lies on a ball: as that turns, it slides round and gets narrower towards the edge.
    val ball = d * 0.47f; val turns = yaw != 0f || pitch != 0f
    fun on(at: Offset, draw: DrawScope.() -> Unit) { if (!turns) { draw(); return }; val p = (at - c) / ball; val s = Ball.at(p.x, p.y, yaw, pitch)
        withTransform({ translate((s.x - p.x) * ball, (s.y - p.y) * ball); scale(s.wide, s.high, at) }) { draw() } }
    val eye = if (look == BuddyLook.Bot) GLOW else Color.White; val r = d * 0.085f * f.size; val apart = d * 0.155f
    val mid = c + Offset(f.gazeX * d * 0.05f, f.gazeY * d * 0.05f - d * 0.035f)
    for (side in intArrayOf(-1, 1)) {
        val at = mid + Offset(side * apart, -side * f.quirk * d * 0.05f); val tall = r * (if (look == BuddyLook.Drop) 1.25f else 1.15f) * (1 + side * f.quirk * 0.3f)
        val curve = kotlin.math.abs(f.bend)
        // Between a round eye and a curve, the round one closes while the curve grows out of it.
        on(at) { if (f.cross) for (k in intArrayOf(-1, 1)) drawLine(eye, at + Offset(-r, -r * k), at + Offset(r, r * k), d * 0.045f, StrokeCap.Round)
        else if (curve < 0.6f) {
            val h = (tall * f.open * (1 - curve)).coerceAtLeast(r * 0.16f)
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
        else drawPath(Path().apply { moveTo(m.x - w, m.y - f.smile * d * 0.015f); quadraticTo(m.x, m.y + f.smile * d * 0.06f, m.x + w, m.y - f.smile * d * 0.015f) }, eye, style = Stroke(d * 0.03f, cap = StrokeCap.Round)) }
    }
}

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
