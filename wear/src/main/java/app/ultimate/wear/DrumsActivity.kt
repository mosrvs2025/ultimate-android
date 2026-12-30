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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.strings.*

/** Drums without drums: the wrist is the stick, and how it is turned says which one. */
internal object WristDrums { val at = listOf(Spot(0.5f, 0.66f) to 0.21f, Spot(0.27f, 0.33f) to 0.14f, Spot(0.73f, 0.33f) to 0.14f)
    fun set() = AirHarp().apply { restore("wide:1.0\n" + WristStick.Pad.entries.joinToString("\n") { p -> val (c, r) = at[p.ordinal]; val way = if (p.shape == Shape.Drum) Sketch.circle(c, r) else listOf(Spot(c.x, c.y - r), Spot(c.x + r * 0.95f, c.y + r * 0.7f), Spot(c.x - r * 0.95f, c.y + r * 0.7f)); "${p.shape.name}:" + way.joinToString(";") { "${(it.x * 1000).toInt()},${(it.y * 1000).toInt()}" } }, 1f) }
    fun hit(set: AirHarp, s: WristStick.Stroke) = Pluck(set.things[s.pad.ordinal].id, s.pad.hz, s.power, 0.5f, 1f, at[s.pad.ordinal].first.x, shape = s.pad.shape) }

class DrumsActivity : ComponentActivity(), SensorEventListener { private val out = PluckOut(); private val stick = WristStick(); private val set = WristDrums.set(); private val scene = StringScene(); private val vib by lazy { getSystemService(Vibrator::class.java) }; private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private var pad by mutableStateOf(WristStick.Pad.Boom); private var go by mutableIntStateOf(0); private var able by mutableStateOf(true)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { var frame by remember { mutableLongStateOf(0L) }
            LaunchedEffect(go) { var before = 0L; while (scene.moving) { val t = withFrameNanos { it }; if (before != 0L) scene.advance(((t - before) / 1e9f).coerceIn(0.001f, 0.05f)); before = t; frame = t } }
            DrumsPage(set, scene, frame, pad, able, go < 6) { play(WristStick.Stroke(it, 0.7f)) } } }
    private fun play(s: WristStick.Stroke) { val p = WristDrums.hit(set, s); out.pluck(p, 1f, Sound.Harp); scene.struck(p, set.things[s.pad.ordinal]); go++; runCatching { vib?.vibrate(VibrationEffect.createOneShot(if (s.pad == WristStick.Pad.Boom) 28 else 12, (90 + 160 * s.power).toInt())) } }
    override fun onSensorChanged(e: SensorEvent) { val v = e.values; if (e.sensor.type == Sensor.TYPE_GRAVITY) { stick.gravity(v[0], v[1], v[2]); if (stick.pad != pad) pad = stick.pad } else stick.push(v[0], v[1], v[2], e.timestamp / 1_000_000)?.let(::play) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    override fun onResume() { super.onResume(); out.start(); val a = sensors?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION); val g = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY); able = a != null && g != null; if (a != null && g != null) { sensors?.registerListener(this, a, 10_000); sensors?.registerListener(this, g, 20_000) } }
    override fun onPause() { sensors?.unregisterListener(this); out.stop(); super.onPause() } }

@Composable internal fun DrumsPage(set: AirHarp, scene: StringScene, frame: Long, pad: WristStick.Pad, able: Boolean, hint: Boolean, onTap: (WristStick.Pad) -> Unit) { val tap by rememberUpdatedState(onTap)
    Box(Modifier.fillMaxSize().semantics { contentDescription = "Drums. Swing your wrist down to hit, turn it for another drum, or tap one" }.pointerInput(Unit) { detectTapGestures(onPress = { o -> val p = Spot(o.x / size.width, o.y / size.height); set.things.indexOfFirst { it.inside(p) }.takeIf { it >= 0 }?.let { tap(WristStick.Pad.entries[it]) } }) }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { @Suppress("UNUSED_EXPRESSION") frame; val (c, r) = WristDrums.at[pad.ordinal]; if (able) drawCircle(Color.White.copy(alpha = 0.16f), (r + 0.035f) * size.width, Offset(c.x * size.width, c.y * size.height)); with(scene) { things(set.things, emptyList(), density * 0.8f) { Offset(it.x * size.width, it.y * size.height) }; draw(emptyList(), density * 0.8f) { Offset(it.x * size.width, it.y * size.height) } } }
        WristStick.Pad.entries.forEach { p -> val c = WristDrums.at[p.ordinal].first; BoxWithConstraints(Modifier.fillMaxSize()) { Text(p.label, Modifier.offset(maxWidth * c.x - 30.dp, maxHeight * (c.y + if (p == WristStick.Pad.Ding) 0.015f else 0f) - 9.dp).width(60.dp), fontSize = 13.sp, color = Color.White, textAlign = TextAlign.Center) } }
        if (hint) Text(if (!able) "Tap a drum" else "Swing down · turn wrist", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).width(120.dp), fontSize = 11.sp, color = Color.White, textAlign = TextAlign.Center) } }
