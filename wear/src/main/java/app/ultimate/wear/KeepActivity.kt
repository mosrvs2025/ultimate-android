package app.ultimate.wear

import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlin.math.exp

/** How saving is going, and what your heart is doing meanwhile. */
data class KeepState(val step: Step = Step.Sending, val bpm: Int? = null) {
    enum class Step(val says: String) { Sending("Keeping this moment"), Kept("Kept"), Lost("Your phone didn't answer, so nothing was saved"), Full("Your phone couldn't save it. It may be out of space"); val over get() = this == Lost || this == Full }
    companion object {
        /** The middle of the readings once the sensor has settled; null until there are enough. */
        fun steady(all: List<Int>): Int? = all.filter { it in 25..240 }.takeIf { it.size >= 5 }?.drop(2)?.sorted()?.let { it[it.size / 2] }
        /** One heartbeat over its own length: the two thumps. */
        fun beat(p: Float): Float { fun hump(c: Float, w: Float) = exp(-((p - c) / w) * ((p - c) / w))
            return hump(0.10f, 0.05f) + 0.55f * hump(0.32f, 0.07f) }
    }
}

/**
 * Save this moment: opening it is the asking. It has its own icon in the app list, so a watch button can open it. The phone keeps the time, place and song; this
 * measures your heart for a few seconds, if the watch may, and adds it. It says Kept only after the phone has.
 */
class KeepActivity : ComponentActivity(), SensorEventListener {
    private val state = mutableStateOf(KeepState()); private val main = Handler(Looper.getMainLooper()); private val heard = ArrayList<Int>(); private var stop: (() -> Unit)? = null
    private var told = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); val link = PhoneLink(this)
        stop = link.listen { if (it == "moment:kept" && state.value.step == KeepState.Step.Sending) kept() else if (it == "moment:lost") lost(KeepState.Step.Full) }
        // A turn of the wrist isn't a second moment.
        if (b == null) link.send("moment:save") { ok -> if (!ok) lost() }
        main.postDelayed({ lost() }, 9_000)
        val sm = getSystemService(SensorManager::class.java)
        if (mayMeasure(this)) sm?.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        setContent { WatchPage(0.15f) { KeepFace(state.value) } }
    }
    private fun kept() { state.value = state.value.copy(step = KeepState.Step.Kept); buzz(longArrayOf(0, 40, 110, 28)); heart(); main.postDelayed({ finish() }, 9_000) }
    private fun lost(why: KeepState.Step = KeepState.Step.Lost) { if (state.value.step == KeepState.Step.Sending && !isFinishing) { state.value = state.value.copy(step = why); buzz(longArrayOf(0, 160)); main.postDelayed({ finish() }, 5_000) } }
    private fun heart() { val v = state.value; if (!told && v.step == KeepState.Step.Kept && v.bpm != null) { told = true; PhoneLink(this).send("moment:heart:${v.bpm}") } }
    override fun onSensorChanged(e: SensorEvent) { heard += e.values.firstOrNull()?.toInt() ?: return; if (told) return; KeepState.steady(heard)?.let { state.value = state.value.copy(bpm = it); heart() } }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    private fun buzz(t: LongArray) { runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(t, -1)) } }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }
    override fun onDestroy() { main.removeCallbacksAndMessages(null); getSystemService(SensorManager::class.java)?.unregisterListener(this); stop?.invoke(); super.onDestroy() }

    companion object {
        fun mayMeasure(c: android.content.Context) = listOf(android.Manifest.permission.BODY_SENSORS, "android.permission.health.READ_HEART_RATE").any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}

@Composable
internal fun KeepFace(k: KeepState) {
    var s by remember { mutableFloatStateOf(0f) }; LaunchedEffect(Unit) { var from = 0L; while (true) withFrameNanos { if (from == 0L) from = it; s = (it - from) / 1e9f } }
    val heart = Color(0xFFFF5C7A); val calm = Color(0xFF7FE8FF)
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val p = s * (k.bpm ?: 40) / 60f; val now = p - kotlin.math.floor(p); val beat = KeepState.beat(now); val c = if (k.bpm != null) heart else calm; val mid = Offset(size.width / 2, size.height * 0.36f); val r = size.minDimension * 0.14f * (1 + 0.1f * beat)
            if (!k.step.over) repeat(3) { i -> val g = (now + i) / 3f; val q = if (k.step == KeepState.Step.Sending) 1f - g else g; drawCircle(c.copy(alpha = (1 - q) * 0.55f), r * (1.1f + 2.4f * q), mid, style = Stroke(5f * (1.2f - q))) }
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.55f), c.copy(alpha = 0f)), mid, r * 2.2f), r * 2.2f, mid)
            drawCircle(Brush.radialGradient(listOf(Color.White, c, Color(0xFF3A1230)), mid - Offset(r * 0.3f, r * 0.35f), r * 1.6f), r, mid)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(26.dp, 0.dp, 26.dp, 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(k.step.says, fontSize = if (k.step == KeepState.Step.Kept) 22.sp else 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (k.bpm != null && !k.step.over) Text("\u2665 ${k.bpm}", color = heart, fontSize = 16.sp)
        }
    }
}
