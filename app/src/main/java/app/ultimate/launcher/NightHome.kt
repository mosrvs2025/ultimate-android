package app.ultimate.launcher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.orb.Around
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Fireflies: they wander, come to a finger, and go to rest when nobody plays with them. Pure: a screen is 1 wide, and as high as [high]. */
internal class Fireflies(val n: Int = 14, seed: Int = 7) {
    private val r = Random(seed); val x = FloatArray(n) { r.nextFloat() }; val y = FloatArray(n) { r.nextFloat() }; private val vx = FloatArray(n); private val vy = FloatArray(n); private val own = FloatArray(n) { r.nextFloat() * 6.28f }
    private var t = 0f; private var idle = 0f
    /** How many of them can be seen, 0..1. */ var shown = 0f; private set
    val resting get() = idle > PLAY && shown <= 0f
    fun wake() { idle = 0f }
    /** How bright number [i] is now: each blinks at its own pace. */
    fun glow(i: Int) = shown * (0.35f + 0.65f * (0.5f + 0.5f * sin(t * (1.1f + (i % 5) * 0.23f) + own[i])).let { it * it })
    fun step(dt: Float, high: Float, finger: Offset?) {
        t += dt; if (finger != null) idle = 0f else idle += dt
        shown = (shown + if (idle > PLAY) -dt / 3f else dt / 1.5f).coerceIn(0f, 1f)
        for (i in 0 until n) {
            var ax = 0.10f * sin(t * 0.7f + own[i] * 3f); var ay = 0.10f * sin(t * 0.9f + own[i] * 5f)
            if (finger != null) { // Round it, not onto it: each has its own place in the swarm.
                val gx = finger.x + 0.10f * sin(t * 1.7f + own[i]) - x[i]; val gy = finger.y + 0.10f * sin(t * 1.3f + own[i] * 2f) - y[i]; val d = hypot(gx, gy).coerceAtLeast(0.02f); val pull = minOf(d * 6f, 1.6f); ax += gx / d * pull; ay += gy / d * pull }
            // Back in from the edges.
            if (x[i] < 0.05f) ax += 0.4f; if (x[i] > 0.95f) ax -= 0.4f; if (y[i] < 0.05f) ay += 0.4f; if (y[i] > high - 0.05f) ay -= 0.4f
            val keep = exp(-1.6f * dt); vx[i] = (vx[i] + ax * dt) * keep; vy[i] = (vy[i] + ay * dt) * keep; x[i] += vx[i] * dt; y[i] += vy[i] * dt
        }
    }
    /** All over the screen, once it is known how high that is. */
    fun spread(high: Float) { for (i in 0 until n) y[i] = y[i].coerceIn(0f, 1f) * high }
    companion object { /** Seconds without a touch. */ const val PLAY = 20f }
}

/** Where the finger is on home, for the fireflies. It takes nothing from what is under it. */
internal class NightTouch { var at by mutableStateOf<Offset?>(null) }
internal fun Modifier.nightTouch(n: NightTouch, on: Boolean) = if (!on) this else pointerInput(n) { awaitEachGesture {
    n.at = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
    try { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); n.at = e.changes.firstOrNull { it.pressed }?.position ?: break } } finally { n.at = null }
} }

/** True while the room is dark. The light sensor is listened to only with home in front, and needs no permission. */
@Composable
internal fun rememberDark(on: Boolean): Boolean {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; var dark by remember { mutableStateOf(false) }; val around = remember { Around() }; var seen by remember { mutableStateOf(false) }
    DisposableEffect(on, owner) {
        val m = c.getSystemService(Context.SENSOR_SERVICE) as? SensorManager; val s = m?.getDefaultSensor(Sensor.TYPE_LIGHT); var held = false
        val ear = object : SensorEventListener { override fun onAccuracyChanged(x: Sensor?, a: Int) = Unit; override fun onSensorChanged(e: SensorEvent) { around.light(e.values[0]) } }
        fun hold(want: Boolean) { if (want == held || s == null) return; held = want; if (want) m.registerListener(ear, s, SensorManager.SENSOR_DELAY_NORMAL) else { m.unregisterListener(ear); around.forget(); dark = false }; seen = want }
        val eye = LifecycleEventObserver { _, _ -> hold(on && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
        owner.lifecycle.addObserver(eye); onDispose { owner.lifecycle.removeObserver(eye); hold(false) }
    }
    LaunchedEffect(seen) { while (seen) { around.step(SystemClock.elapsedRealtime()); if (dark != around.dark) dark = around.dark; delay(400) } }
    return dark
}

/** Lights off: home turns to stars, and fireflies come to your finger. The stars hold still, and the fireflies go to rest after [Fireflies.PLAY] seconds, so a home left alone draws nothing. */
@Composable
internal fun NightHome(dark: Boolean, touch: NightTouch, fg: Color, motion: Boolean) {
    val on by animateFloatAsState(if (dark) 1f else 0f, tween(if (motion) 1_600 else 0), label = "night"); if (on <= 0f) return
    val flies = remember { Fireflies() }; val tick = remember { mutableFloatStateOf(0f) }; val size = remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }; var up by remember { mutableStateOf(true) }
    val stars = remember { val r = Random(11); List(70) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } }
    LaunchedEffect(touch.at != null, dark) { if (touch.at != null || dark) { flies.wake(); up = true } }
    if (motion && dark && up) LaunchedEffect(Unit) {
        var last = 0L; var spread = flies.shown > 0f
        while (up) { androidx.compose.runtime.withFrameNanos { now -> val s = size.value; if (s.width > 0f) { val high = s.height / s.width; if (!spread) { flies.spread(high); spread = true }
            flies.step(if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f), high, touch.at?.let { it / s.width }); last = now; tick.floatValue += 1f; if (flies.resting) up = false } }; delay(24) }
    }
    // Only a home with light writing can be dimmed without losing the writing.
    val veil = if (fg.luminance() > 0.5f) 0.72f else 0f
    Canvas(Modifier.fillMaxSize().onSizeChanged { size.value = it.toSize() }) {
        val w = this.size.width; val h = this.size.height
        if (veil > 0f) { drawRect(Brush.verticalGradient(listOf(Color(0xFF050818), Color(0xFF0E1236), Color(0xFF1C1440))), alpha = veil * on)
            stars.forEach { (x, y, b) -> drawCircle(Color.White, (0.6f + 1.1f * b * b) * density, Offset(x * w, y * h * 0.92f), alpha = (0.25f + 0.6f * b) * on) } }
        if (motion && tick.floatValue >= 0f) for (i in 0 until flies.n) { val a = flies.glow(i) * on; if (a < 0.02f) continue; val c = Offset(flies.x[i] * w, flies.y[i] * w); val r = (13 + i % 4 * 2) * density
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE28A).copy(alpha = 0.7f * a), Color(0xFFC9FF7A).copy(alpha = 0.18f * a), Color.Transparent), c, r), r, c); drawCircle(Color(0xFFFFF7D1), 1.8f * density, c, alpha = a) }
    }
}
