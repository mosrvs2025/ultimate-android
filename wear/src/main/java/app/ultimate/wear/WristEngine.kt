package app.ultimate.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.air.NowWire
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Flicks and twists, and the live movement the phone's Watch page asks for. Shared by the first screen and Magic; only the one you see listens. */
internal object Wrist {
    val flicks = MutableStateFlow(false)
    /** What was just felt, and when. */
    val last = MutableStateFlow<Pair<String, Long>?>(null)
    /** The phone wants the live movement until then; it asks again every few seconds. */
    val streamUntil = MutableStateFlow(0L)
    /** Counts up when the phone taught it something new. */
    val taught = MutableStateFlow(0)
    fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)
    fun calibrated(c: Context) = prefs(c).getString("calibration", null) != null
    fun fromPhone(c: Context, text: String) { when {
        text == "stream:on" -> streamUntil.value = System.currentTimeMillis() + 8_000
        text == "stream:off" -> streamUntil.value = 0
        text.startsWith("config:") -> if (WristGestures().configure(text)) { prefs(c).edit().putString("calibration", text).apply(); taught.value++; last.value = "Calibrated by your phone" to System.currentTimeMillis(); buzz(c) }
        text == "calibration:reset" -> { prefs(c).edit().remove("calibration").apply(); taught.value++ } } }
    fun buzz(c: Context) = runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(40, 180)) }
}

@Composable
internal fun WristEngine(link: PhoneLink, hears: Boolean) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val flicks by Wrist.flicks.collectAsState(); val until by Wrist.streamUntil.collectAsState(); val taught by Wrist.taught.collectAsState()
    var streaming by remember { mutableStateOf(false) }
    LaunchedEffect(until) { val left = until - System.currentTimeMillis(); streaming = left > 0; if (left > 0) { delay(left); streaming = false } }
    // The screen stays on only while your movement is being read.
    val view = LocalView.current; DisposableEffect(flicks || streaming) { view.keepScreenOn = flicks || streaming; onDispose { view.keepScreenOn = false } }
    // The phone's finger tap lesson is open: its page comes up here by itself.
    DisposableEffect(Unit) { val stop = link.listen { if (it == "taps:hello?" && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) c.startActivity(android.content.Intent(c, TapsActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)) }; onDispose { stop() } }
    if (hears) DisposableEffect(Unit) { val stop = link.listen { Wrist.fromPhone(c, it) }; onDispose { stop() } }
    // The sensors listen only while flicks are on or the phone is watching them, and this screen is showing.
    LaunchedEffect(flicks, streaming, taught) {
        if (!flicks && !streaming) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val detector = WristGestures().apply { Wrist.prefs(c).getString("calibration", null)?.let { configure(it) }; rightWrist = Wrist.prefs(c).getBoolean("right_wrist", false) }
            val sm = c.getSystemService(SensorManager::class.java); val frames = StringBuilder(); var batchStart = 0L; var frameCount = 0; val acc = FloatArray(3)
            val listener = object : SensorEventListener {
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                override fun onSensorChanged(e: SensorEvent) {
                    val now = System.currentTimeMillis()
                    if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) { acc[0] = e.values[0]; acc[1] = e.values[1]; acc[2] = e.values[2] }
                    // The live stream: one frame per gyroscope reading with the latest acceleration, sent in batches of ~50 ms.
                    if (streaming && e.sensor.type == Sensor.TYPE_GYROSCOPE) {
                        if (frameCount == 0) batchStart = now
                        if (frameCount > 0) frames.append('|')
                        frames.append(now - batchStart).append(',').append("%.2f,%.2f,%.2f,%.2f,%.2f,%.2f".format(java.util.Locale.ROOT, e.values[0], e.values[1], e.values[2], acc[0], acc[1], acc[2])); frameCount++
                        if (now - batchStart >= 50) { link.stream("sensors:$frames"); frames.setLength(0); frameCount = 0 }
                    }
                    if (!flicks) return
                    val g = when (e.sensor.type) { Sensor.TYPE_GYROSCOPE -> detector.gyro(e.values[0], e.values[1], e.values[2], now); Sensor.TYPE_LINEAR_ACCELERATION -> detector.accel(e.values[0], e.values[1], e.values[2], now); else -> null } ?: return
                    Wrist.last.value = (WristGestures.LABELS[g] ?: g) to now; Wrist.buzz(c); link.send("gesture:$g")
                }
            }
            sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }; sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            try { awaitCancellation() } finally { sm?.unregisterListener(listener) }
        }
    }
}

/** What the phone plays, asked every few seconds while this is on the screen. [again] asks right away. */
@Composable
internal fun rememberNow(link: PhoneLink, again: Int): NowWire.Now? {
    val owner = LocalLifecycleOwner.current; var now by remember { mutableStateOf<NowWire.Now?>(null) }
    DisposableEffect(Unit) { val stop = link.listen { t -> NowWire.read(t)?.let { now = it } }; onDispose { stop() } }
    LaunchedEffect(again) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { if (again > 0) delay(350); while (true) { link.send(NowWire.ASK); delay(5_000) } } }
    return now
}
