package app.ultimate.orb

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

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

/**
 * Where you are, as seen from the phone. You hardly move when the phone tilts: so it is the phone that turned, and you are where you were. Kept
 * that way, you'd be left behind when you turn round yourself, so that place slowly goes back to where people usually are. For a phone held up
 * that is right in front of the screen, however high it is held; for one lying flatter, it is above its bottom edge, because nobody hangs over
 * their phone. Pure; no camera, so it is a good guess and not a measurement.
 */
class Facing {
    private var ux = 0f; private var uy = 0f; private var uz = 0f; private var known = false
    fun forget() { known = false }

    /** The phone is turned as [q] says (x, y, z, w, from its own axes to the room's), and ([downX], [downY]) is the way to the bottom of its screen. Gives the way to you in the phone's axes, y up, as a share of [Turned.FAR]. */
    fun step(q: FloatArray, dt: Float, downX: Float = 0f, downY: Float = -1f): Offset {
        val (fx, fy, fz) = turn(q, 0f, 0f, 1f); val lean = lean(fz); val s0 = sin(lean); val c0 = cos(lean); val (bx, by, bz) = turn(q, downX, downY, 0f)
        val nx = fx * c0 + bx * s0; val ny = fy * c0 + by * s0; val nz = fz * c0 + bz * s0
        if (!known) { ux = nx; uy = ny; uz = nz; known = true }
        var a = angle(nx, ny, nz)
        // Nobody is above the top of their phone for long: looking up there is over soonest.
        val (tx, ty, tz) = turn(q, -downX, -downY, 0f); val up = if (a > 0.001f) ((ux * tx + uy * ty + uz * tz) / sin(a).coerceAtLeast(0.001f)).coerceIn(0f, 1f) else 0f; val back = BACK - (BACK - UP) * up
        if (a > 0.001f) { val to = minOf(a * exp(-dt / back), MOST); towards(nx, ny, nz, a, 1f - to / a); a = to }
        val (x, y, z) = turn(floatArrayOf(-q[0], -q[1], -q[2], q[3]), ux, uy, uz); val l = hypot(x, y); if (l < 0.0001f) return Offset.Zero
        // As far as you are from straight in front of the screen, and never past where its face would be gone.
        val s = tanh(atan2(l, z) * GAIN / Turned.FAR) / l; return Offset(x * s, y * s)
    }
    private fun angle(x: Float, y: Float, z: Float) = acos((ux * x + uy * y + uz * z).coerceIn(-1f, 1f))
    private fun towards(x: Float, y: Float, z: Float, a: Float, part: Float) {
        val s = sin(a); var i = 1f - part; var j = part; if (s > 0.01f) { i = sin((1f - part) * a) / s; j = sin(part * a) / s }
        ux = ux * i + x * j; uy = uy * i + y * j; uz = uz * i + z * j; val l = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(0.0001f); ux /= l; uy /= l; uz /= l
    }
    companion object {
        /** In seconds: how slowly "in front" follows the phone. */ const val BACK = 5f; const val UP = 1.2f
        /** Further round than this you can't see the screen anyway. */ const val MOST = 1f
        const val GAIN = 1f
        /** How far below the middle of the screen you are, in radians, when that faces up by [up] (1 is straight up). */
        fun lean(up: Float) = (asin(up.coerceIn(-1f, 1f)) - STEEP).coerceAtLeast(0f) * 0.75f
        private const val STEEP = 0.87f
        fun turn(q: FloatArray, x: Float, y: Float, z: Float): Triple<Float, Float, Float> {
            val (a, b, c, w) = q; val tx = 2 * (b * z - c * y); val ty = 2 * (c * x - a * z); val tz = 2 * (a * y - b * x)
            return Triple(x + w * tx + b * tz - c * ty, y + w * ty + c * tx - a * tz, z + w * tz + a * ty - b * tx)
        }
    }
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

/** Listens to how the phone is turned while a face that looks at you is on the screen, and not a moment longer. */
object Gaze : SensorEventListener {
    val now = Turned()
    private val facing = Facing(); private var held = 0; private var last = 0L; private var turn = 0; private var turnAt = 0L; private var sensors: SensorManager? = null; private var displays: DisplayManager? = null
    private val q = FloatArray(4)

    fun hold(c: Context) {
        if (held++ > 0) return
        val a = c.applicationContext; displays = a.getSystemService(DisplayManager::class.java); val m = a.getSystemService(SensorManager::class.java) ?: return
        val s = m.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: return
        last = 0L; turnAt = 0L; facing.forget(); sensors = m; m.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }
    fun drop() { if (held == 0 || --held > 0) return; sensors?.unregisterListener(this); sensors = null; now.front() }

    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    override fun onSensorChanged(e: SensorEvent) {
        val dt = if (last == 0L) 0.02f else ((e.timestamp - last) / 1e9f); last = e.timestamp; if (dt !in 0f..1f) { facing.forget(); return }
        if (e.timestamp - turnAt > 300_000_000L) { turnAt = e.timestamp; turn = runCatching { displays!!.getDisplay(Display.DEFAULT_DISPLAY).rotation }.getOrDefault(0) }
        SensorManager.getQuaternionFromVector(q, e.values) // w comes first here
        val (dx, dy) = when (turn) { 1 -> -1f to 0f; 2 -> 0f to 1f; 3 -> 1f to 0f; else -> 0f to -1f }; val at = facing.step(floatArrayOf(q[1], q[2], q[3], q[0]), dt, dx, dy); val (x, y) = Feel.across(at.x, at.y, turn); now.step(x, y, dt)
    }
}
