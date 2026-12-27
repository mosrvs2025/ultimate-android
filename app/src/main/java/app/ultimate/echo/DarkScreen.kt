package app.ultimate.echo

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.AliveColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What the screen says, worked out without Android so it can be tested. */
object DarkWords {
    fun metres(m: Double) = String.format(Locale.US, "%.1f m", m)
    fun now(on: Boolean, picture: DarkPicture?, turned: Float, fast: Boolean, done: Boolean): String = when {
        done -> { val walls = picture?.found().orEmpty().filter { !it.corner }
            if (walls.isEmpty()) "I couldn't hear any walls. Try the middle of the room, volume up, turning slower" else
                (if (walls.size == 1) "1 thing" else "${walls.size} things") + " sent the sound back. The nearest is " + metres(walls.minOf { it.metres }) + " away" }
        !on -> "Stand in the middle of the room. Hold the phone out in front of you and turn slowly, all the way round"
        fast -> "A little slower"
        turned < 0.05f -> "Turn slowly on the spot, phone out in front of you"
        turned < 0.75f -> "Keep turning"
        else -> "Nearly there"
    }
}

/** Which way the phone points on the ground, however it is tilted between flat and upright: radians, growing to the left. */
internal fun wayOf(r: FloatArray): Double {
    fun flat(x: Float, y: Float): Pair<Double, Double> = x.toDouble() to y.toDouble()
    val (ax, ay) = flat(r[1], r[4]); val (bx, by) = flat(-r[2], -r[5]) // the top edge, and the back of the phone
    return atan2(ay + by, ax + bx)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DarkScreen(sonar: SonarEngine, before: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current; val view = LocalView.current; val haptic = LocalHapticFeedback.current
    val state by sonar.state.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf(false) }; var done by remember { mutableStateOf(false) }
    var sight by remember { mutableStateOf(DarkSight()) }; var picture by remember { mutableStateOf<DarkPicture?>(null) }
    var yaw by remember { mutableDoubleStateOf(PI / 2) }; var rate by remember { mutableFloatStateOf(0f) }; var turned by remember { mutableFloatStateOf(0f) }
    fun end() { on = false; sonar.onProfile = null; sonar.busy = false; sonar.stop() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) {
        before(); sonar.stop(); sight = DarkSight(); picture = null; turned = 0f; done = false; on = true
    } }
    LifecycleStartEffect(Unit) { onStopOrDispose { if (on) end() } }
    if (on) LifecycleStartEffect(sight) {
        view.keepScreenOn = true
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager; val m = FloatArray(9); val mine = sight
        var last = 0L; var way = 0.0; var known = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(m, e.values); val w = wayOf(m)
                if (known && last > 0) { val dt = (e.timestamp - last) / 1e9f; if (dt > 0) rate += (((DarkSight.apart(w, way)) / dt).toFloat() - rate) * 0.1f }
                last = e.timestamp; synchronized(mine) { way = w; known = true }; yaw = w
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensor != null) sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        sonar.busy = true; sonar.onProfile = { re, im -> synchronized(mine) { if (known) mine.add(way, re, im) } }; sonar.start()
        onStopOrDispose { view.keepScreenOn = false; sm?.unregisterListener(listener); sonar.onProfile = null; sonar.busy = false }
    }
    LaunchedEffect(on, sight) {
        while (on) {
            delay(450); val s = sight
            val all = synchronized(s) { turned = s.turned; s.turned >= 0.99f }
            // The quick look uses a usual arm's length; the last one works out yours.
            picture = withContext(Dispatchers.Default) { synchronized(s) { s.look(if (all) null else picture?.arm ?: 0.4) } } ?: picture
            if (all) { end(); done = true; app.ultimate.orb.Fresh.did(context, "dark"); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        }
    }
    LaunchedEffect(state) { if (on && state is SonarState.Failed) on = false }
    Scaffold(topBar = { TopAppBar(title = { Text("See in the dark") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DarkMap(picture, yaw, turned, Modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(1f))
            Text((state as? SonarState.Failed)?.why ?: DarkWords.now(on, picture, turned, rate > 0.9f, done), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (on) FilledTonalButton({ end() }, Modifier.fillMaxWidth().height(54.dp)) { Text("Stop") }
            else Button({ ask.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.fillMaxWidth().height(54.dp)) { Text(if (done) "Look again" else "Start") }
            Text("Camera off. Only sound you can't hear, and which way the phone points. It hears flat, hard things best, from about 1 to 6 metres. Soft or slanted things may not show, so don't walk by it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val SIDE = 260
/** The picture as light: every lit dot is an echo that came back from there, and dark means nothing did. North of the bitmap is [DarkPicture]'s quarter turn. */
internal fun paint(p: DarkPicture): ImageBitmap {
    val far = p.nearM + p.rows * p.cell; val px = IntArray(SIDE * SIDE); val mid = SIDE / 2f
    for (y in 0 until SIDE) for (x in 0 until SIDE) {
        val dx = (x + 0.5f - mid) / mid * far; val dy = (mid - y - 0.5f) / mid * far; val d = hypot(dx, dy)
        val row = (d - p.nearM) / p.cell; if (row < 0 || row >= p.rows - 1) continue
        val way = DarkSight.wrap(atan2(dy, dx)) / (2 * PI) * p.ways; val w0 = way.toInt() % p.ways; val w1 = (w0 + 1) % p.ways; val fw = way - way.toInt(); val r0 = row.toInt(); val fr = row - r0
        val v = (p.at(r0, w0) * (1 - fw) + p.at(r0, w1) * fw) * (1 - fr) + (p.at(r0 + 1, w0) * (1 - fw) + p.at(r0 + 1, w1) * fw) * fr
        val a = ((v - 4) / 16).coerceIn(0.0, 1.0).toFloat(); if (a <= 0f) continue
        px[y * SIDE + x] = lerp(lerp(AliveColors.teal, AliveColors.violet, (d / far).toFloat().coerceIn(0f, 1f)), Color.White, a * a * 0.7f).copy(alpha = a).toArgb()
    }
    return android.graphics.Bitmap.createBitmap(px, SIDE, SIDE, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** You in the middle, what is ahead of you at the top. */
@Composable
fun DarkMap(picture: DarkPicture?, yaw: Double, turned: Float, modifier: Modifier = Modifier) {
    val light = remember(picture) { picture?.let(::paint) }; val found = remember(picture) { picture?.found().orEmpty() }; val text = rememberTextMeasurer()
    val say = if (found.isEmpty()) "Nothing heard yet" else found.filter { !it.corner }.joinToString { DarkWords.metres(it.metres) + " away" }
    Canvas(modifier.semantics { contentDescription = say }) {
        val c = Offset(size.width / 2, size.height / 2); val whole = size.minDimension / 2; val r = whole - 14.dp.toPx(); val far = picture?.let { it.nearM + it.rows * it.cell } ?: 6.0
        drawCircle(Color(0xFF05070F), whole, c)
        for (m in 2..6 step 2) { val q = (m / far * r).toFloat(); if (q <= r) { drawCircle(Color.White.copy(alpha = 0.08f), q, c, style = Stroke(1.dp.toPx())); if (q < r) drawText(text.measure("$m m", TextStyle(color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp)), topLeft = Offset(c.x + 4.dp.toPx(), c.y + q - 16.dp.toPx())) } }
        // The bitmap has direction 0 to the right and grows to the left (anticlockwise); ahead goes to the top.
        if (light != null) rotate(Math.toDegrees(yaw).toFloat() - 90f, c) { drawImage(light, dstOffset = IntOffset((c.x - r).toInt(), (c.y - r).toInt()), dstSize = IntSize((r * 2).toInt(), (r * 2).toInt()), blendMode = BlendMode.Plus, filterQuality = FilterQuality.Medium) }
        for (f in found) { val a = f.way - yaw + PI / 2; val q = (f.metres / far * r).toFloat(); val at = Offset(c.x + q * cos(a).toFloat(), c.y - q * sin(a).toFloat())
            if (f.corner) { drawCircle(Color.White.copy(alpha = 0.7f), 2.5.dp.toPx(), at); continue }
            // A short line across the way it lies: the part of a wall that sends the sound straight back to you.
            val half = 22.dp.toPx(); val along = Offset(sin(a).toFloat() * half, cos(a).toFloat() * half)
            drawLine(Color.White, at - along, at + along, 3.dp.toPx(), StrokeCap.Round)
            val t = text.measure(DarkWords.metres(f.metres), TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)); val o = q + 20.dp.toPx()
            drawText(t, topLeft = Offset(c.x + o * cos(a).toFloat() - t.size.width / 2, c.y - o * sin(a).toFloat() - t.size.height / 2)) }
        drawCircle(AliveColors.teal.copy(alpha = 0.25f), 11.dp.toPx(), c); drawCircle(Color.White, 4.dp.toPx(), c)
        drawLine(Color.White.copy(alpha = 0.7f), Offset(c.x, c.y - 9.dp.toPx()), Offset(c.x, c.y - 17.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
        val edge = whole - 5.dp.toPx(); drawArc(Color.White.copy(alpha = 0.10f), 0f, 360f, false, Offset(c.x - edge, c.y - edge), Size(edge * 2, edge * 2), style = Stroke(4.dp.toPx()))
        if (turned > 0f) drawArc(AliveColors.teal, -90f, 360f * turned, false, Offset(c.x - edge, c.y - edge), Size(edge * 2, edge * 2), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
    }
}
