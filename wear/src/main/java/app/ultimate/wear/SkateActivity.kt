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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.orb.*
import app.ultimate.skate.*
import kotlin.math.roundToInt

/** The same board on the wrist: lean your arm to steer, flick it for a trick, tap to jump. A run is shorter, for the arm's sake. */
class SkateActivity : ComponentActivity(), SensorEventListener {
    private val grip = Grip(); private val out = RideOut(); private var ride by mutableStateOf(Ride(limit = RUN)); private var scene = RideScene(); private var phase by mutableStateOf(Ride.Phase.Ready); private var best by mutableIntStateOf(0); private var turnAt = 0L; private var here by mutableStateOf(false)
    private val sensors by lazy { getSystemService(SensorManager::class.java) }; private val vib by lazy { getSystemService(Vibrator::class.java) }; private val prefs by lazy { getSharedPreferences("skate", Context.MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); best = prefs.getInt("best", 0)
        setContent { var frame by remember { mutableLongStateOf(0L) }
            LaunchedEffect(here) { var before = 0L; while (here) { val t = withFrameNanos { it }; val dt = if (before == 0L) 0.016f else ((t - before) / 1e9f).coerceIn(0.001f, 0.05f); before = t; val r = ride; r.step(dt, grip.lean, grip.nose)
                while (r.beats.isNotEmpty()) { val b = r.beats.removeFirst(); scene.beat(b, r); out.mix.beat(b); feel(b); if (b == Beat.Over && r.score > best) { best = r.score; prefs.edit().putInt("best", best).apply() } }
                val moving = r.phase == Ride.Phase.Go || r.phase == Ride.Phase.Over && r.speed > 0.3f; out.mix.speed = r.speed; out.mix.rolling = moving && !r.air; out.mix.grinding = r.grinding; scene.advance(dt, r); phase = r.phase; frame = t } }
            SkatePage(ride, scene, frame, phase, best, ::tap) } }
    private fun tap() { when (phase) { Ride.Phase.Ready -> { grip.level(); ride.start() }; Ride.Phase.Over -> { if (ride.speed < 1f) { ride = Ride(limit = RUN); scene = RideScene(); grip.level(); ride.start() } }; else -> ride.jump() } }
    private fun feel(b: Beat) { val (ms, a) = when (b) { Beat.Pop -> 18L to 160; Beat.Land -> 24L to 255; Beat.Grind -> 40L to 120; Beat.Bail -> 140L to 255; Beat.Bank -> 30L to 200; Beat.Over -> 120L to 160; Beat.Star -> 8L to 80; Beat.Push -> return }; runCatching { vib?.vibrate(VibrationEffect.createOneShot(ms, a)) } }
    override fun onSensorChanged(e: SensorEvent) { val v = e.values; if (e.sensor.type == Sensor.TYPE_GRAVITY) grip.gravity(v[0], v[1], v[2]) else { val dt = (e.timestamp - turnAt) / 1e9f; turnAt = e.timestamp; if (dt in 0.0005f..0.1f) grip.turn(v[0], v[1], v[2], dt)?.let { ride.trick(it) } } }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    override fun onResume() { super.onResume(); here = true; out.start(); grip.level(); for (t in listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_GYROSCOPE)) sensors?.getDefaultSensor(t)?.let { sensors?.registerListener(this, it, 10_000) } }
    override fun onPause() { here = false; sensors?.unregisterListener(this); out.stop(); super.onPause() }
    private companion object { const val RUN = 60f }
}

@Composable internal fun SkatePage(r: Ride, scene: RideScene, frame: Long, phase: Ride.Phase, best: Int, onTap: () -> Unit) { val tap by rememberUpdatedState(onTap); val me by Alfie.me.collectAsState(); val riding = phase == Ride.Phase.Go || phase == Ride.Phase.Down
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onPress = { tap() }) }.semantics { contentDescription = "Skate. Lean your arm to steer, flick it for a trick, tap to jump"; onClick { tap(); true } }) {
        Canvas(Modifier.fillMaxSize()) { @Suppress("UNUSED_EXPRESSION") frame; with(scene) { ride(r, density) } }
        val base = 60.dp; val px = with(LocalDensity.current) { base.toPx() }; val where = scene.rider(r, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), LocalDensity.current.density)
        val soft = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xE6070613), Offset.Zero, 14f))
        AlfieFace(me.look, when { phase == Ride.Phase.Down -> Mood.Dizzy; phase == Ride.Phase.Over || r.worth > 400 -> Mood.Happy; r.hop > 0.15f -> Mood.Whoa; else -> Mood.Calm }, Modifier.offset { IntOffset((where.at.x - px / 2).roundToInt(), (where.at.y - px / 2).roundToInt()) }.size(base).graphicsLayer { scaleX = where.size / px; scaleY = where.size / px; rotationZ = where.tilt }, style = me.style, dressing = false)
        Column(Modifier.fillMaxWidth().padding(top = 18.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) { @Suppress("UNUSED_EXPRESSION") frame
            Text(when (phase) { Ride.Phase.Ready -> "Skate"; Ride.Phase.Over -> "%,d".format(r.score); else -> "%,d · %d".format(r.score, kotlin.math.ceil(r.left).toInt()) }, color = Color.White, style = soft, fontSize = if (riding) 16.sp else 24.sp, fontWeight = FontWeight.Bold)
            Text(when { phase == Ride.Phase.Ready -> "Lean to steer, flick for tricks\nTap to start"; phase == Ride.Phase.Over -> "Best %,d\nTap for another".format(best); r.saidFor > 0 -> r.said; else -> "" }, color = if (phase == Ride.Phase.Down) Color(0xFFFF9BB5) else if (r.said.startsWith("+") && riding) RideScene.MINT else Color.White, style = soft, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, maxLines = 2) } }
}
