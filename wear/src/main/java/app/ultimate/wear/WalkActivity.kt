package app.ultimate.wear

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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import kotlin.math.roundToInt

/** Look around inside the photo that is open on your phone by turning your wrist. */
class WalkActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val link = PhoneLink(this)
        setContent { WatchPage(0.3f, rings = false) { WristLook({ link.stream(it) }) { link.send("walk:save") } } }
    }
}

/** What the phone is told for a wrist turned this far since the page opened (in radians). */
internal fun walkMessage(roll: Float, pitch: Float): String {
    fun part(v: Float) = (v / 0.6f * 100).roundToInt().coerceIn(-100, 100)
    return "walk:${part(roll)}:${part(-pitch)}"
}

@Composable
internal fun WristLook(turn: (String) -> Unit, save: () -> Unit) {
    val c = LocalContext.current; val say by rememberUpdatedState(turn)
    var middle by remember { mutableIntStateOf(0) }
    DisposableEffect(middle) {
        val sensors = c.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            private val now = FloatArray(9); private val from = FloatArray(9); private val turned = FloatArray(3); private var have = false; private var last = 0L
            override fun onSensorChanged(e: SensorEvent) {
                if (e.timestamp - last < 100_000_000) return; last = e.timestamp
                SensorManager.getRotationMatrixFromVector(now, e.values)
                if (!have) { now.copyInto(from); have = true; return }
                SensorManager.getAngleChange(turned, now, from)
                say(walkMessage(turned[2], turned[1]))
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { sensors?.unregisterListener(listener) }
    }
    fun tap(then: () -> Unit) { runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) }; then() }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(0.6f).background(Color(0x22FFFFFF)).clickable { tap { middle++ } }.semantics { contentDescription = "This is the middle" }, Alignment.Center) {
            Text("Turn your wrist.\nTap to centre.", Modifier.padding(horizontal = 22.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
        }
        Box(Modifier.fillMaxWidth().weight(0.4f).background(Color(0xFF5B3FA8)).clickable { tap(save) }.semantics { contentDescription = "Save it as a video" }, Alignment.Center) {
            Text("Save video", color = Color.White, fontSize = 15.sp)
        }
    }
}
