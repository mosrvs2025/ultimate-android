package app.ultimate.core

import android.content.Context
import android.os.PowerManager
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.exp

/*
 * Alive: the look of the whole app. Deep night colours, moving light behind every screen, glass on top of it, and water that answers
 * the finger. Every tool follows the theme, so it is all decided here. The parts that Material draws flat (screens, bars, cards and
 * main buttons) have a living version in core/alive with the same name and the same parameters.
 */

/** Which look the app wears. [Phone] is how it was before: Material, in the phone's own colours, light or dark. */
enum class AppLook(val label: String, val sub: String) {
    Alive("Alive", "Deep colours, moving light and water under your finger"),
    Phone("Match my phone", "Your phone's own colours, light or dark, and nothing moving");

    companion object {
        private const val FILE = "app_look"; private const val KEY = "look"
        private val now = MutableStateFlow<AppLook?>(null)
        fun of(name: String?): AppLook = entries.firstOrNull { it.name == name } ?: Alive
        fun flow(c: Context): StateFlow<AppLook?> { if (now.value == null) now.value = read(c); return now }
        fun read(c: Context): AppLook = of(c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))
        fun set(c: Context, look: AppLook) { c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, look.name).apply(); now.value = look }
    }
}

object AliveColors {
    val teal = Color(0xFF7DF3E6); val blue = Color(0xFF4FC3F7); val violet = Color(0xFF8E7CFF); val ink = Color(0xFF04121C)
    val night = Color(0xFF060912)

    internal val scheme = darkColorScheme(
        primary = teal, onPrimary = Color(0xFF03201E), primaryContainer = Color(0xFF143B4E), onPrimaryContainer = Color(0xFFC5F8F2), inversePrimary = Color(0xFF00695F),
        secondary = Color(0xFFB3A7FF), onSecondary = Color(0xFF160C48), secondaryContainer = Color(0xFF2B2862), onSecondaryContainer = Color(0xFFE2DDFF),
        tertiary = Color(0xFF7CCBFF), onTertiary = Color(0xFF00243A), tertiaryContainer = Color(0xFF103D5E), onTertiaryContainer = Color(0xFFCFEBFF),
        error = Color(0xFFFF8F98), onError = Color(0xFF3B0009), errorContainer = Color(0xFF5C1826), onErrorContainer = Color(0xFFFFDADD),
        background = night, onBackground = Color(0xFFEEF3FF), surface = Color(0xFF0A0F1B), onSurface = Color(0xFFEEF3FF),
        surfaceVariant = Color(0xFF1A2440), onSurfaceVariant = Color(0xFFB0BDDA), surfaceTint = violet,
        inverseSurface = Color(0xFFE6ECFB), inverseOnSurface = Color(0xFF141B2C), outline = Color(0xFF7C8CB2), outlineVariant = Color(0xFF2B3958), scrim = Color.Black,
        surfaceBright = Color(0xFF24304D), surfaceDim = night, surfaceContainerLowest = Color(0xFF080C16), surfaceContainerLow = Color(0xFF101829),
        surfaceContainer = Color(0xFF131C30), surfaceContainerHigh = Color(0xFF19243B), surfaceContainerHighest = Color(0xFF212E4A),
    )

    /** The surfaces that are glass in this look. Used to tell them from a plain colour, so the phone's own colours are left alone. */
    internal val glass = setOf(scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh, scheme.surfaceContainerHighest, scheme.surfaceVariant)

    /** Cards in one of the app's own colours: coloured glass. */ internal val lit = setOf(scheme.primaryContainer, scheme.secondaryContainer, scheme.tertiaryContainer)

    /** The light that runs through main buttons, the bar and everything that is on. */
    val flow = Brush.linearGradient(listOf(teal, blue, violet))

    /** Every tool its own light: two colours a step apart, picked by its place among the tools. */
    fun of(id: String): Pair<Color, Color> {
        val h = (165 + (id.hashCode() and 0x7fffffff) % 122).toFloat()
        return Color.hsl(h, 0.74f, 0.64f) to Color.hsl(h + 32f, 0.66f, 0.48f)
    }
}

private val Outfit = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal), Font(R.font.outfit_medium, FontWeight.Medium), Font(R.font.outfit_semibold, FontWeight.SemiBold), Font(R.font.outfit_bold, FontWeight.Bold),
)

/** Outfit for everything that speaks up: titles, buttons and labels. Long text stays in the phone's own letters, which read best small. */
internal val AliveType: Typography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold), displayMedium = displayMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        displaySmall = displaySmall.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold), headlineLarge = headlineLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        headlineMedium = headlineMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold), headlineSmall = headlineSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold), titleMedium = titleMedium.copy(fontFamily = Outfit), titleSmall = titleSmall.copy(fontFamily = Outfit),
        labelLarge = labelLarge.copy(fontFamily = Outfit),
    )
}
internal val AliveShapes = Shapes(extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp))

/** The arithmetic of the light and the water, apart from drawing. Pure. */
object AliveMath {
    /** How long it keeps moving after the last touch, and how long it takes to come to rest, in seconds. */
    const val STAYS = 7f; const val SETTLES = 2.5f
    /** At rest with somewhere to drift: how fast time still runs, and how long a picture stays, in milliseconds. A twelfth of what a 120 Hz screen can show. */
    const val DRIFT = 0.7f; const val DRIFT_MS = 100L
    /** Whether a shooting star is crossing at [clock]: it needs quicker pictures. The seventeen seconds are GalaxyShader's. */
    fun streak(clock: Float): Boolean = clock % 17f < 1f
    /** A whirl of the sky: how fast it starts in radians a second, how long until it has mostly died down, and how much its speed winds up the middle. */
    const val WHIRL = 4.2f; const val WHIRL_FADES = 1.1f; const val WIND = 0.55f
    const val RINGS = 4; const val RING_LIFE = 1.8f
    /** How fast time runs with [left] seconds to go: full speed, then gently to a stop. */
    fun pace(left: Float): Float = (left / SETTLES).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    /** Part of the way towards a target after [dt] seconds, the same at any frame rate. */
    fun ease(dt: Float, speed: Float): Float = 1f - exp(-speed * dt.coerceAtLeast(0f))
    /** The radius that covers a [size] seen from [from], so an opening circle ends past the furthest corner. */
    fun reach(from: Offset, size: Size): Float = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height)).maxOf { (it - from).getDistance() }
}

/**
 * The light and the water behind the screens, shared by all of them. It follows the finger, moves for a few seconds after a touch and
 * then rests, so a screen you only look at costs nothing. Read while drawing: a step redraws the backdrop and lays nothing out again.
 */
@Stable
class AliveField {
    /** The window, in pixels. */ var room by mutableStateOf(Size.Zero)
    /** Where the last touch began. Screens open from here. */ var began: Offset = Offset.Unspecified; private set
    /** The light, on its way to the finger. */ var light by mutableStateOf(Offset.Unspecified); private set
    /** How bright the light under the finger is. */ var glow by mutableFloatStateOf(0f); private set
    /** Seconds it has been moving, all together. */ var clock by mutableFloatStateOf(0f); private set
    /** The two lights of the sky. Home has the app's own; a tool brings its own. */ var tintA by mutableStateOf(AliveColors.teal); private set
    var tintB by mutableStateOf(AliveColors.violet); private set
    private var toA = tintA; private var toB = tintB
    var awake by mutableStateOf(false); private set
    /** x, y, age in seconds and strength of each ring of water. */ val rings = FloatArray(AliveMath.RINGS * 4)
    /** Two panes of glass the sky is seen through: x and y of the middle, half the width and height, and the round of the corners. None while the width is 0. */
    val panes = FloatArray(PANES * 5); /** Read while drawing, so a pane that moves is drawn again. */ var paneTurn by mutableIntStateOf(0); private set
    fun pane(i: Int, x: Float, y: Float, halfW: Float, halfH: Float, round: Float) {
        val k = i * 5; if (panes[k] == x && panes[k + 1] == y && panes[k + 2] == halfW && panes[k + 3] == halfH && panes[k + 4] == round) return
        panes[k] = x; panes[k + 1] = y; panes[k + 2] = halfW; panes[k + 3] = halfH; panes[k + 4] = round; paneTurn++
    }
    companion object { const val PANES = 2 }
    /** Whether something is moving it along. Without that (animations off, saving battery) nothing may start, or it would hang half way. */ internal var beating = false
    private var next = 0; private var left = 0f; private var finger: Offset = Offset.Unspecified; private var held = false

    fun wake(seconds: Float = AliveMath.STAYS) { if (!beating) return; left = maxOf(left, seconds); awake = true }
    fun press(at: Offset, ring: Boolean = true) { began = at; if (!beating) return; finger = at; held = true; if (!light.isSpecified) light = at; if (ring) drop(at); wake() }
    fun move(at: Offset) { if (beating) { finger = at; wake() } }
    fun release() { held = false; wake() }
    /** The light of the tool with this [id], or the app's own for null. It changes slowly; at once if nothing [moves]. */
    fun mood(id: String?, moves: Boolean) {
        val (a, b) = if (id == null) AliveColors.teal to AliveColors.violet else AliveColors.of(id); toA = a; toB = lerp(b, AliveColors.violet, 0.35f)
        if (moves && beating) wake() else { tintA = toA; tintB = toB }
    }
    /** A ring of water at [at]. */
    fun drop(at: Offset, strength: Float = 1f) { if (!beating) return; val i = next * 4; rings[i] = at.x; rings[i + 1] = at.y; rings[i + 2] = 0f; rings[i + 3] = strength; next = (next + 1) % AliveMath.RINGS; wake() }

    /** How far the sky has been swung round, in radians, and how fast it is going now. */ var swung = 0f; private set
    var swing = 0f; private set
    /** Swings the whole sky round, [way] 1 for clockwise or -1. A second one adds to it, up to twice as fast. */
    fun whirl(way: Int) { if (!beating) return; push = (push - way * AliveMath.WHIRL).coerceIn(-2 * AliveMath.WHIRL, 2 * AliveMath.WHIRL); wake() }
    private var push = 0f

    /** Comes to rest at once: the screen is gone, or nothing may move. */
    /** Keeps going slowly when nothing touches it, for a sky you look at. Off, it holds its picture. */
    var drifts by mutableStateOf(false)
    /** One slow frame, [dt] seconds later. */ internal fun drift(dt: Float) { if (!awake && beating) clock += dt * AliveMath.DRIFT }
    internal fun stop() { beating = false; held = false; left = 0f; glow = 0f; awake = false; push = 0f; swing = 0f; rings.fill(0f); tintA = toA; tintB = toB }

    /** One frame, [dt] seconds later. */
    fun step(dt: Float) {
        if (!awake) return
        left -= dt; clock += dt * maxOf(AliveMath.pace(left), if (drifts) AliveMath.DRIFT else 0f)
        if (finger.isSpecified) light = if (light.isSpecified) light + (finger - light) * AliveMath.ease(dt, 9f) else finger
        glow += ((if (held) 1f else 0f) - glow) * AliveMath.ease(dt, if (held) 10f else 2.2f)
        val turn = AliveMath.ease(dt, 2.4f); if (tintA != toA) tintA = lerp(tintA, toA, turn); if (tintB != toB) tintB = lerp(tintB, toB, turn)
        for (i in 0 until AliveMath.RINGS) if (rings[i * 4 + 3] > 0f) { rings[i * 4 + 2] += dt; if (rings[i * 4 + 2] > AliveMath.RING_LIFE) rings[i * 4 + 3] = 0f }
        // The push dies down by itself and the sky follows it softly, so it never starts or stops with a jerk.
        if (push != 0f || swing != 0f) { push -= push * AliveMath.ease(dt, 1f / AliveMath.WHIRL_FADES); swing += (push - swing) * AliveMath.ease(dt, 6f); swung += swing * dt; if (kotlin.math.abs(push) < 0.01f && kotlin.math.abs(swing) < 0.01f) { push = 0f; swing = 0f } }
        if (left <= 0f) { left = 0f; glow = 0f; push = 0f; swing = 0f; awake = false }
    }
}

/** The field of the screen this is in, or null in the plain look. */
val LocalAlive = staticCompositionLocalOf<AliveField?> { null }

/** Keeps the field moving while it is awake and on screen, thirty times a second. Still with animations off and while the phone saves battery. */
@Composable
internal fun AliveHeart(field: AliveField) {
    if (!motionOn()) return
    val context = LocalContext.current.applicationContext; val owner = LocalLifecycleOwner.current
    LaunchedEffect(field, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            fun saving() = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
            if (saving()) return@repeatOnLifecycle
            field.beating = true; field.wake()
            try {
                snapshotFlow { field.awake to field.drifts }.collectLatest { (on, drifts) ->
                    var last = 0L
                    if (on) while (field.awake) withInfiniteAnimationFrameNanos { now -> if (HudFrameCap.shouldEmit(now, last)) { field.step(HudFrameCap.dtSeconds(now, last)); last = now } }
                    // Between two slow pictures nothing asks the screen for a frame, so it can drop to its lowest rate.
                    else while (drifts) { delay(if (AliveMath.streak(field.clock)) 33L else AliveMath.DRIFT_MS); if (saving()) continue
                        withInfiniteAnimationFrameNanos { now -> field.drift(HudFrameCap.dtSeconds(now, last, 0.2f)); last = now } }
                }
            } finally { field.stop() }
        }
    }
}

/** The clock and the bars at the top and bottom of the window stay readable: light on the dark sky, or as the phone has them in the plain look. */
@Composable
fun AliveBars(activity: androidx.activity.ComponentActivity) {
    val look by AppLook.flow(activity).collectAsState()
    LaunchedEffect(look) {
        val clear = android.graphics.Color.TRANSPARENT
        if (look != AppLook.Phone) activity.enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear)) else activity.enableEdgeToEdge()
    }
}

/** Lets the field see every touch in the window. It only watches: buttons, lists and drags work as before. */
fun Modifier.aliveTouch(field: AliveField?, rings: Boolean = true): Modifier = if (field == null) this else onSizeChanged { field.room = Size(it.width.toFloat(), it.height.toFloat()) }.pointerInput(field) {
    awaitEachGesture {
        field.press(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position, rings)
        do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.firstOrNull { it.pressed }?.let { field.move(it.position) } } while (e.changes.any { it.pressed })
        field.release()
    }
}
