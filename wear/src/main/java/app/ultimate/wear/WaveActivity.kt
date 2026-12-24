package app.ultimate.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.wear.WristPointer.Training
import java.util.Locale

/**
 * Wave: point your arm and the phone's cursor goes there. Twist the wrist quickly to tap, turn the bezel to scroll, let the
 * arm hang to rest. The first time, three short moves teach it your arm. It speaks to the phone the way the trackpad does,
 * so the phone asks for nothing new. Everything stops when this screen closes.
 */
class WaveActivity : ComponentActivity() {
    private lateinit var link: PhoneLink
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        link = PhoneLink(this)
        setContent { Wave(link) }
    }
    override fun onStart() { super.onStart(); link.send(PadActivity.ON) }
    override fun onStop() { link.send(PadActivity.OFF); super.onStop() }
}

private val Teal = Color(0xFF39D0C3)
private val Violet = Color(0xFF8E7CFF)

@Composable
private fun Wave(link: PhoneLink) {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("wave", Context.MODE_PRIVATE) }
    val vib = remember { c.getSystemService(Vibrator::class.java) }
    fun feel(effect: Int) { runCatching { vib?.vibrate(VibrationEffect.createPredefined(effect)) } }
    val saved = remember { WristPointer.Fit.read(prefs.getString("fit", null)) }
    val pointer = remember { WristPointer(saved ?: WristPointer.Fit()) }
    var training by remember { mutableStateOf(if (saved == null) Training() else null) }
    var step by remember { mutableStateOf(Training.Step.Hang) }
    var hint by remember { mutableStateOf<String?>(null) }
    var x by remember { mutableFloatStateOf(0.5f) }
    var y by remember { mutableFloatStateOf(0.5f) }
    var resting by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf("Connecting to your phone…") }
    var taps by remember { mutableIntStateOf(0) }
    val ring = remember { Animatable(1f) }
    val focus = remember { FocusRequester() }
    fun tap() { link.send("pad:tap"); feel(VibrationEffect.EFFECT_CLICK); taps++ }

    LaunchedEffect(taps) { if (taps > 0) { ring.snapTo(0f); ring.animateTo(1f, tween(450)) } }
    LaunchedEffect(Unit) { focus.requestFocus(); kotlinx.coroutines.delay(4_000); if (trouble.startsWith("Connecting")) trouble = "No answer from the phone. Is it close by?" }
    DisposableEffect(Unit) {
        val stop = link.listen { m ->
            when (m) {
                "pad:ready", "pad:hit" -> trouble = ""
                "pad:need:enable" -> trouble = "On your phone: Ultimate+, Watch, turn on Watch controls the phone"
                "pad:need:access" -> trouble = "On your phone: Settings, Accessibility, turn on Ultimate Air mode"
            }
        }
        onDispose { stop() }
    }
    DisposableEffect(Unit) {
        val sm = c.getSystemService(SensorManager::class.java)
        val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE); val grav = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val listener = object : SensorEventListener {
            private val g = FloatArray(3)
            private var last = 0L
            private var sentAt = 0L
            private var sentX = -1f
            private var sentY = -1f
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(e: SensorEvent) {
                if (e.sensor.type == Sensor.TYPE_GRAVITY) { e.values.copyInto(g, 0, 0, 3); return }
                val before = last; last = e.timestamp
                val dt = (e.timestamp - before) / 1e9f
                // The first reading, or one after a gap: there is nothing to measure from.
                if (before == 0L || dt !in 0.0005f..0.2f) return
                val now = e.timestamp / 1_000_000; val w = e.values.copyOf(3)
                training?.let { t ->
                    if (t.feed(w, g, now, dt)) {
                        feel(VibrationEffect.EFFECT_DOUBLE_CLICK)
                        if (t.step == Training.Step.Done) { prefs.edit().putString("fit", t.fit.save()).apply(); pointer.fit = t.fit; pointer.centre(); training = null }
                    }
                    step = t.step; hint = t.hint
                    return
                }
                if (pointer.feed(w, g, now, dt)) tap()
                if (resting != pointer.resting) { resting = pointer.resting; if (resting) feel(VibrationEffect.EFFECT_TICK) }
                x = pointer.x; y = pointer.y
                // About 30 places a second, and none while the arm is still.
                if (now - sentAt >= 32 && (kotlin.math.abs(x - sentX) > 0.0008f || kotlin.math.abs(y - sentY) > 0.0008f)) {
                    link.stream("pad:p:%.4f:%.4f:%d".format(Locale.US, x, y, (now - sentAt).coerceIn(1, 1_000))); sentAt = now; sentX = x; sentY = y
                }
            }
        }
        if (gyro == null || grav == null) trouble = "This watch has no motion sensor for this."
        else { sm.registerListener(listener, grav, SensorManager.SENSOR_DELAY_GAME); sm.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { sm?.unregisterListener(listener) }
    }

    var turned by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(90); if (kotlin.math.abs(turned) >= 1f) { link.stream("pad:scroll:%.1f".format(Locale.US, turned)); turned = 0f } } }

    WaveFace(if (training != null) step else null, hint, x, y, resting, trouble, ring.value, Modifier
        .onRotaryScrollEvent { turned += it.verticalScrollPixels / 48f; feel(VibrationEffect.EFFECT_TICK); true }
        .focusRequester(focus).focusable()
        .pointerInput(Unit) {
            detectTapGestures(
                onLongPress = { p -> if (p.y < size.height * 0.24f) { training = Training(); step = Training.Step.Hang; hint = null; feel(VibrationEffect.EFFECT_HEAVY_CLICK) } else if (training == null) { link.send("pad:long"); feel(VibrationEffect.EFFECT_HEAVY_CLICK) } },
                onTap = { p ->
                    if (training != null) return@detectTapGestures
                    if (p.y > size.height * 0.78f) { link.send(when { p.x < size.width * 0.38f -> "pad:back"; p.x > size.width * 0.62f -> "pad:recents"; else -> "pad:home" }); feel(VibrationEffect.EFFECT_CLICK) }
                    else if (p.y < size.height * 0.24f) { pointer.centre(); x = 0.5f; y = 0.5f; link.send("pad:p:0.5:0.5:33"); feel(VibrationEffect.EFFECT_CLICK) }
                    else tap()
                })
        })
}

/** What is drawn: a small phone with the cursor on it, or the move to make while it learns. */
@Composable
internal fun WaveFace(step: Training.Step?, hint: String?, x: Float, y: Float, resting: Boolean, trouble: String, ring: Float, m: Modifier = Modifier) {
    val go = remember { Animatable(0f) }
    LaunchedEffect(step) { while (step != null) { go.snapTo(0f); go.animateTo(1f, tween(1_300)); kotlinx.coroutines.delay(400) } }
    Box(m.fillMaxSize().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension; val glass = Brush.linearGradient(listOf(Teal, Violet))
            drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.22f), Color.Transparent), center, s * 0.5f), s * 0.5f)
            if (step != null) {
                // The move, shown: a light that goes the way your arm should.
                val mid = Offset(center.x, s * 0.34f); val r = s * 0.16f; val t = go.value
                val (from, to) = when (step) { Training.Step.Hang -> Offset(0f, -r) to Offset(0f, r); Training.Step.Across -> Offset(-r * 1.4f, 0f) to Offset(r * 1.4f, 0f); else -> Offset(0f, r) to Offset(0f, -r) }
                val at = mid + from + (to - from) * t
                drawLine(Color.White.copy(alpha = 0.15f), mid + from, mid + to, s * 0.02f, StrokeCap.Round)
                drawLine(glass, mid + from, at, s * 0.03f, StrokeCap.Round); drawCircle(Color.White, s * 0.035f, at)
            } else if (trouble.isEmpty()) {
                val w = s * 0.32f; val h = s * 0.46f; val tl = Offset(center.x - w / 2, s * 0.26f)
                drawRoundRect(glass, tl, androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(s * 0.05f), style = Stroke(s * 0.008f), alpha = if (resting) 0.35f else 0.9f)
                val p = tl + Offset(w * x, h * y)
                if (ring < 1f) drawCircle(Teal.copy(alpha = 1f - ring), s * (0.04f + 0.16f * ring), p, style = Stroke(s * 0.012f))
                drawCircle(Brush.radialGradient(listOf(Teal.copy(alpha = 0.6f), Color.Transparent), p, s * 0.1f), s * 0.1f, p, alpha = if (resting) 0.3f else 1f)
                drawCircle(Color.White, s * 0.026f, p, alpha = if (resting) 0.4f else 1f)
                // Back, Home, Recents.
                val k = s * 0.03f; val by = s * 0.87f; val ink = Color.White.copy(alpha = 0.6f)
                drawLine(ink, Offset(s * 0.31f + k * 0.5f, by - k), Offset(s * 0.31f - k * 0.5f, by), 3f); drawLine(ink, Offset(s * 0.31f - k * 0.5f, by), Offset(s * 0.31f + k * 0.5f, by + k), 3f)
                drawCircle(ink, k, Offset(s * 0.5f, by), style = Stroke(3f))
                drawRect(ink, Offset(s * 0.69f - k * 0.85f, by - k * 0.85f), androidx.compose.ui.geometry.Size(k * 1.7f, k * 1.7f), style = Stroke(3f))
            }
        }
        if (step != null) Column(Modifier.align(Alignment.BottomCenter).padding(start = 26.dp, end = 26.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(when (step) { Training.Step.Hang -> "Let your arm hang"; Training.Step.Across -> "Point at the left edge"; else -> "Point at the bottom" }, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center, color = Color.White)
            Text(hint ?: when (step) { Training.Step.Hang -> "Hand to the floor, until it buzzes"; Training.Step.Across -> "of your phone. Wait, then sweep to the right edge"; else -> "of your phone. Wait, then sweep to the top" }, fontSize = 13.sp, textAlign = TextAlign.Center, color = if (hint != null) Teal else Color(0xFFB8C0D0))
        }
        else if (trouble.isNotEmpty()) Text(trouble, Modifier.align(Alignment.Center).padding(28.dp), textAlign = TextAlign.Center, fontSize = 14.sp, color = Color.White)
        else Text(if (resting) "Resting" else "Twist to tap", Modifier.align(Alignment.TopCenter).padding(top = 20.dp), fontSize = 13.sp, color = Color(0xFFB8C0D0))
    }
}
