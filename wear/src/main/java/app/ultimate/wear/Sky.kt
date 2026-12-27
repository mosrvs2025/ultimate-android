package app.ultimate.wear

import android.content.Context
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material.ChipColors
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.ToggleChipColors
import androidx.wear.compose.material.ToggleChipDefaults
import app.ultimate.sky.GalaxyShader
import kotlinx.coroutines.flow.first

/*
 * The watch in the same sky as the phone: the galaxy behind every screen, glass on top of it, water where you touch.
 */

internal val Teal = Color(0xFF7DF3E6)
internal val Violet = Color(0xFF8E7CFF)
private val night = Color(0xFF060912)

private val colours = Colors(primary = Teal, primaryVariant = Color(0xFF39D0C3), secondary = Color(0xFFB3A7FF), secondaryVariant = Violet, background = night, surface = Color(0xFF19243B),
    error = Color(0xFFFF8F98), onPrimary = Color(0xFF03201E), onSecondary = Color(0xFF160C48), onBackground = Color(0xFFEEF3FF), onSurface = Color(0xFFEEF3FF), onSurfaceVariant = Color(0xFFD5DEF2))

/** The one lit thing on a screen: what you most likely came for. */
@Composable internal fun litChip(): ChipColors = ChipDefaults.gradientBackgroundChipColors(Color(0xE61C7F8C), Color(0xE64A3AA8), contentColor = Color.White, secondaryContentColor = Color(0xFFD3E6FF))
/** Everything else: glass the stars show through. */
@Composable internal fun glassChip(): ChipColors = ChipDefaults.chipColors(backgroundColor = Color(0x8C1C2744), contentColor = Color(0xFFEEF3FF), secondaryContentColor = Color(0xFFB8C4E0), iconColor = Teal)
/** Glass that lights up when it is on. */
@Composable internal fun glassToggle(): ToggleChipColors = ToggleChipDefaults.toggleChipColors(checkedStartBackgroundColor = Color(0x991C2744), checkedEndBackgroundColor = Color(0xB3246E86),
    uncheckedStartBackgroundColor = Color(0x801C2744), uncheckedEndBackgroundColor = Color(0x801C2744), checkedSecondaryContentColor = Color(0xFFC5F8F2), uncheckedSecondaryContentColor = Color(0xFFB8C4E0))

/** What the sky is doing. Pure, apart from the state it draws from. */
internal class WatchSky {
    var clock by mutableFloatStateOf(0f); private set
    var awake by mutableStateOf(false); private set
    var lean by mutableStateOf(Offset.Zero)
    /** Changes with every frame of a ring, so it is drawn. */ var tick by mutableIntStateOf(0); private set
    val rings = FloatArray(16)
    private var left = 0f; private var next = 0
    /** How far it was swung round, in radians, and how fast it goes now. */ var swung = 0f; private set
    var swing = 0f; private set
    private var push = 0f
    /** Swings the whole sky round; it slows down by itself. */
    fun whirl(by: Float) { push = (push - by).coerceIn(-7f, 7f); wake() }

    fun wake(seconds: Float = STAYS) { left = maxOf(left, seconds); awake = true }
    fun drop(at: Offset, strength: Float = 1f) { val i = next * 4; rings[i] = at.x; rings[i + 1] = at.y; rings[i + 2] = 0f; rings[i + 3] = strength; next = (next + 1) % 4; wake() }
    fun step(dt: Float) {
        if (!awake) return
        left -= dt; clock += dt * (left / SETTLES).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }; tick++
        if (push != 0f || swing != 0f) { push *= kotlin.math.exp(-dt * 1.1f); swing += (push - swing) * (1f - kotlin.math.exp(-dt * 6f)); swung += swing * dt; if (kotlin.math.abs(push) < 0.01f && kotlin.math.abs(swing) < 0.01f) { push = 0f; swing = 0f } }
        for (i in 0 until 4) if (rings[i * 4 + 3] > 0f) { rings[i * 4 + 2] += dt; if (rings[i * 4 + 2] > RING) rings[i * 4 + 3] = 0f }
        if (left <= 0f) { left = 0f; awake = false; rings.fill(0f) }
    }
    fun rest() { push = 0f; swing = 0f; left = 0f; awake = false; rings.fill(0f) }

    companion object { const val STAYS = 9f; const val SETTLES = 2.5f; const val RING = 1.8f; const val FRAME = 1f / 26f }
}

@RequiresApi(33)
private class Galaxy {
    private val shader = RuntimeShader(GalaxyShader.TEXT)
    fun draw(s: DrawScope, sky: WatchSky, quiet: Float) = with(s) {
        fun f(n: String, a: Float) = shader.setFloatUniform(n, a)
        fun f(n: String, a: Float, b: Float) = shader.setFloatUniform(n, a, b)
        f("size", size.width, size.height); f("origin", 0f, 0f); f("time", sky.clock + 60f); f("px", density); f("light", -9_999f, -9_999f); f("glow", 0f); f("lean", sky.lean.x, sky.lean.y); f("quiet", quiet)
        shader.setFloatUniform("tintA", 0.24f, 0.86f, 0.82f); shader.setFloatUniform("tintB", 0.56f, 0.49f, 1f)
        shader.setFloatUniform("glass0", 0f, 0f, 0f, 0f); shader.setFloatUniform("glass1", 0f, 0f, 0f, 0f); shader.setFloatUniform("glassR", 0f, 0f); f("spin", sky.swung, sky.swing * 0.55f)
        for (i in 0 until 4) shader.setFloatUniform("r$i", sky.rings[i * 4], sky.rings[i * 4 + 1], sky.rings[i * 4 + 2], sky.rings[i * 4 + 3])
        drawRect(ShaderBrush(shader))
    }
}

private val dots = java.util.Random(7).let { r -> List(70) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.4f + 0.9f * r.nextFloat() * r.nextFloat(), 0.3f + 0.7f * r.nextFloat()) } }

/** The same sky out of gradients and dots, for watches before Wear OS 4. */
private fun DrawScope.plain(sky: WatchSky, quiet: Float) {
    val dim = 1.1f - 0.6f * quiet; val s = size.minDimension; drawRect(night)
    fun glow(x: Float, y: Float, r: Float, c: Color) = drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(x * size.width, y * size.height), s * r), s * r, Offset(x * size.width, y * size.height))
    glow(0.25f, 0.2f, 0.6f, Teal.copy(alpha = 0.26f * dim)); glow(0.8f, 0.75f, 0.65f, Violet.copy(alpha = 0.36f * dim)); glow(0.5f, 0.45f, 0.4f, Color(0xFFB9A8FF).copy(alpha = 0.16f * dim))
    for (d in dots) drawCircle(Color(0xFFDCE8FF), d[2] * density, Offset(d[0] * size.width, d[1] * size.height) + sky.lean * (d[2] * 12f * density), alpha = (d[3] * dim).coerceIn(0f, 1f))
    if (sky.tick >= 0) for (i in 0 until 4) if (sky.rings[i * 4 + 3] > 0f) { val p = sky.rings[i * 4 + 2] / WatchSky.RING
        drawCircle(Teal, 260 * density * sky.rings[i * 4 + 2], Offset(sky.rings[i * 4], sky.rings[i * 4 + 1]), 0.3f * (1 - p) * (1 - p), androidx.compose.ui.graphics.drawscope.Stroke((8 * (1 - p) + 1) * density)) }
}

/**
 * A screen of the watch app: the galaxy behind [content], [quiet] where there is a lot to read. It moves for a few seconds after a touch and then
 * rests; with animations off or while saving battery it is a still picture.
 */
@Composable
internal fun WatchPage(quiet: Float = 0.8f, sky: WatchSky = remember { WatchSky() }, rings: Boolean = true, content: @Composable BoxScope.() -> Unit) = MaterialTheme(colours) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val moves = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f && context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true }
    LaunchedEffect(moves) {
        if (moves) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            sky.wake()
            try { var last = 0L; while (true) { if (!sky.awake) { last = 0L; snapshotFlow { sky.awake }.first { it } }
                withFrameNanos { now -> if (last == 0L) last = now; val dt = (now - last) / 1e9f; if (dt >= WatchSky.FRAME) { sky.step(dt.coerceAtMost(0.1f)); last = now } } } } finally { sky.rest() }
        }
    }
    // Only while it moves: tilting your wrist moves the near stars more than the far ones.
    if (moves && sky.awake) DisposableEffect(Unit) { val stop = leaning(context) { sky.lean = it }; onDispose(stop) }
    val galaxy = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { Galaxy() }.getOrNull() else null }
    Box(Modifier.fillMaxSize().then(if (rings && moves) Modifier.pointerInput(sky) { awaitEachGesture { sky.drop(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position, 0.8f)
        do { val e = awaitPointerEvent(PointerEventPass.Initial); sky.wake() } while (e.changes.any { it.pressed }) } } else Modifier)) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            if (galaxy != null && Build.VERSION.SDK_INT >= 33 && drawContext.canvas.nativeCanvas.isHardwareAccelerated && sky.tick >= 0) galaxy.draw(this, sky, quiet) else plain(sky, quiet)
        }
        content()
    }
}


/** How far the wrist is turned from how it usually is, -1 to 1 each way. Returns what stops it. */
private fun leaning(c: Context, to: (Offset) -> Unit): () -> Unit {
    val sm = c.getSystemService(SensorManager::class.java); val s = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: return {}
    val l = object : SensorEventListener {
        var x = 0f; var y = 0f; var ux = 0f; var uy = 0f; var seen = false
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) {
            val gx = e.values[0] / 9.81f; val gy = e.values[1] / 9.81f
            if (!seen) { x = gx; y = gy; ux = gx; uy = gy; seen = true }
            x += (gx - x) * 0.3f; y += (gy - y) * 0.3f; ux += (x - ux) * 0.02f; uy += (y - uy) * 0.02f
            to(Offset(((x - ux) * 2.5f).coerceIn(-1f, 1f), ((uy - y) * 2.5f).coerceIn(-1f, 1f)))
        }
    }
    sm.registerListener(l, s, SensorManager.SENSOR_DELAY_UI)
    return { sm.unregisterListener(l) }
}
