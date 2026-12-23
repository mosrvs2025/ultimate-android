package app.ultimate.launcher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * How the phone is held, against how you usually hold it: 0 at rest, up to 1 to a side. "Usual" follows slowly, so lying on your side is soon level too.
 * Pure.
 */
internal class TiltMath {
    private var ux = 0f; private var uy = 0f; private var x = 0f; private var y = 0f; private var last = 0L
    var outX = 0f; private set
    var outY = 0f; private set

    /** Takes gravity in m/s². True when it moved enough to be worth drawing. */
    fun take(atMs: Long, gx: Float, gy: Float, gz: Float): Boolean {
        val n = sqrt(gx * gx + gy * gy + gz * gz)
        if (n < 1f || !n.isFinite()) return false
        val sx = gx / n; val sy = gy / n
        if (last == 0L) { ux = sx; uy = sy; x = sx; y = sy; last = atMs; return false }
        val dt = (atMs - last).coerceIn(1, 200).toFloat(); last = atMs
        val quick = 1 - exp(-dt / 70f); val slow = 1 - exp(-dt / 2_500f)
        x += (sx - x) * quick; y += (sy - y) * quick
        ux += (x - ux) * slow; uy += (y - uy) * slow
        val nx = ((x - ux) / RANGE).coerceIn(-1f, 1f); val ny = ((y - uy) / RANGE).coerceIn(-1f, 1f)
        // A phone lying still must not keep the screen drawing.
        if (abs(nx - outX) < STEP && abs(ny - outY) < STEP) return false
        outX = nx; outY = ny; return true
    }

    companion object { const val RANGE = 0.35f; const val STEP = 0.012f }
}

/** Read only while drawing, so a tilt redraws and never lays anything out again. */
internal class Tilt { var at by mutableStateOf(Offset.Zero) }

internal val LocalTilt = staticCompositionLocalOf<Tilt?> { null }

/** Listens while home is on screen. Null (nothing moves) when it is switched off, with animations off, while saving battery, and without the sensor. */
@Composable
internal fun rememberTilt(on: Boolean): Tilt? {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val tilt = remember { Tilt() }
    val sensors = remember { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember { sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(owner, on, sensor) {
        if (!on || sensor == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            saving = runCatching { context.getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false)
            if (saving) return@repeatOnLifecycle
            val math = TiltMath()
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) { if (math.take(e.timestamp / 1_000_000, e.values[0], e.values[1], e.values[2])) tilt.at = Offset(math.outX, math.outY) }
                override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
            }
            sensors?.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
            try { awaitCancellation() } finally { sensors?.unregisterListener(l); tilt.at = Offset.Zero }
        }
    }
    return tilt.takeIf { on && sensor != null && !saving }
}

/** Light sliding over glass as the phone tilts: a soft band across it, and a brighter edge on the side turned to the light. */
internal fun Modifier.sheen(tilt: Tilt?, corner: Dp, light: Color = Color.White): Modifier = if (tilt == null) this else drawWithContent {
    drawContent()
    val t = tilt.at
    val lit = (abs(t.x) + abs(t.y)).coerceAtMost(1f)
    if (lit < 0.02f) return@drawWithContent
    val r = CornerRadius(corner.toPx()); val w = size.width; val at = w * (0.5f - t.x * 0.9f); val half = w * 0.35f
    drawRoundRect(Brush.linearGradient(listOf(Color.Transparent, light.copy(alpha = 0.13f * lit), Color.Transparent), Offset(at - half, 0f), Offset(at + half, size.height)), cornerRadius = r)
    drawRoundRect(Brush.linearGradient(listOf(light.copy(alpha = 0.55f * lit), Color.Transparent), Offset(if (t.x > 0) 0f else w, if (t.y > 0) size.height else 0f), Offset(w / 2, size.height / 2)), cornerRadius = r, style = Stroke(1.2.dp.toPx()))
}

/** Floats [by] above the page: it shifts a little against the tilt. */
internal fun Modifier.floats(tilt: Tilt?, by: Dp): Modifier = if (tilt == null) this else graphicsLayer { translationX = -tilt.at.x * by.toPx(); translationY = tilt.at.y * by.toPx() }

/** When home was last opened or closed on a folding phone, so its parts glide to their new places instead of jumping. */
internal class Unfold {
    private var width = 0; private var until = 0L
    /** Called with every new size, before the parts are placed. A turn of the phone counts too; the keyboard doesn't change the width. */
    fun sized(w: Int, now: Long) { if (width > 0 && w > 0 && abs(w - width) > width * 0.12f) until = now + 450; if (w > 0) width = w }
    fun moving(now: Long) = now < until
}
