package app.ultimate.sensors

import androidx.lifecycle.compose.LifecycleStartEffect
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import app.ultimate.core.alive.houseBackdrop
import app.ultimate.core.alive.houseContainer
import app.ultimate.core.alive.houseLook
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.CriticallyDamped
import app.ultimate.core.DampedState
import app.ultimate.core.HudMotion
import app.ultimate.core.PulseTempo
import app.ultimate.core.ShellActions
import app.ultimate.core.ToolBackButton
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.sin

/** Pure snapshot of one sensor's live or silent state, shared by hardware listeners and screenshot tests. */
data class SensorFeed(
    val key: String,
    val type: Int,
    val title: String,
    val hardwareName: String,
    val onChangeOnly: Boolean = false,
    val values: FloatArray = FloatArray(0),
    val history: List<Float> = emptyList(),
    val accuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
    val vendor: String = "",
    val maximumRange: Float = 0f,
    val resolution: Float = 0f,
    val powerMa: Float = 0f,
    val minDelayUs: Int = 0,
    val wakeUp: Boolean = false,
) {
    val silent: Boolean get() = values.isEmpty()
}

/** The latest values and a short history for one hardware sensor. */
private class Live(val sensor: Sensor) {
    var values by mutableStateOf(FloatArray(0))
    /** SensorManager.SENSOR_STATUS_*; low means the reading needs calibrating. */
    var accuracy by mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
    val history = ArrayDeque<Float>()
    var tick by mutableIntStateOf(0)

    fun toFeed(): SensorFeed {
        @Suppress("UNUSED_EXPRESSION") tick
        return SensorFeed(
            key = sensor.type.toString() + sensor.name,
            type = sensor.type,
            title = typeName(sensor),
            hardwareName = sensor.name,
            onChangeOnly = sensor.reportingMode == Sensor.REPORTING_MODE_ON_CHANGE,
            values = values,
            history = history.toList(),
            accuracy = accuracy,
            vendor = sensor.vendor,
            maximumRange = sensor.maximumRange,
            resolution = sensor.resolution,
            powerMa = sensor.power,
            minDelayUs = sensor.minDelay,
            wakeUp = sensor.isWakeUpSensor,
        )
    }
}

private const val HISTORY = 120

/** Writes every reading to CSV while on; capped so a forgotten recording cannot fill the phone. */
private class Recorder {
    var on by mutableStateOf(false)
    var rows by mutableIntStateOf(0)
    private var started = 0L
    private val out = StringBuilder()
    fun start() { out.clear(); out.append("ms,sensor,v1,v2,v3,v4,v5,v6\n"); rows = 0; started = android.os.SystemClock.elapsedRealtime(); on = true }
    fun add(name: String, v: FloatArray) {
        if (!on) return
        if (out.length > 8_000_000) { on = false; return }
        out.append(SensorMath.csvRow(android.os.SystemClock.elapsedRealtime() - started, name, v)).append('\n'); rows++
    }
    fun stop(): String { on = false; return out.toString() }
}

/** Listens to every continuous sensor while the screen is visible, at UI rate, and stops when it leaves. */
@Composable
private fun rememberSensors(recorder: Recorder? = null): List<Live> {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val live = remember {
        sm.getSensorList(Sensor.TYPE_ALL)
            .filter { it.reportingMode != Sensor.REPORTING_MODE_ONE_SHOT }
            .distinctBy { it.type to it.name }
            .map { Live(it) }
    }
    // Only while you can see it, or while a recording you started is running.
    var shown by remember { mutableStateOf(true) }
    LifecycleStartEffect(Unit) { shown = true; onStopOrDispose { shown = false } }
    val listening = shown || recorder?.on == true
    if (listening) DisposableEffect(Unit) {
        val listeners = live.map { l ->
            object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    l.values = e.values.copyOf()
                    l.history.addLast(if (e.values.size >= 3 && l.sensor.type != Sensor.TYPE_ROTATION_VECTOR) SensorMath.magnitude(e.values.copyOf(3)) else e.values.firstOrNull() ?: 0f)
                    while (l.history.size > HISTORY) l.history.removeFirst()
                    l.tick++
                    recorder?.add(typeName(l.sensor), e.values)
                }
                override fun onAccuracyChanged(s: Sensor, a: Int) { l.accuracy = a }
            }.also { runCatching { sm.registerListener(it, l.sensor, SensorManager.SENSOR_DELAY_UI) } }
        }
        onDispose { listeners.forEach { sm.unregisterListener(it) } }
    }
    return live
}

/**
 * Critically damped follower driven by the screen's single shared [frameMs] clock (~30 fps max).
 * Live readings follow smoothly without overshooting or shimmering, and snap immediately under reduced motion.
 */
@Composable
private fun rememberDamped(target: Float, frameMs: Long, motion: Boolean, omega: Float = CriticallyDamped.DEFAULT_OMEGA): Float {
    val state = remember { mutableStateOf(DampedState(target, 0f)) }
    val lastMs = remember { mutableLongStateOf(frameMs) }
    if (!motion) {
        state.value = DampedState(target, 0f)
        lastMs.longValue = frameMs
    } else if (frameMs != lastMs.longValue) {
        val dt = ((frameMs - lastMs.longValue).coerceAtLeast(0L)) / 1000f
        lastMs.longValue = frameMs
        state.value = CriticallyDamped.step(state.value, target, dt, omega, reducedMotion = false)
    }
    return state.value.value
}

@Composable
fun SensorsScreen(onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val recorder = remember { Recorder() }
    val live = rememberSensors(recorder)
    val context = LocalContext.current
    val openedAt = remember { android.os.SystemClock.elapsedRealtime() }
    var now by remember { mutableLongStateOf(openedAt) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); now = android.os.SystemClock.elapsedRealtime() } }
    val feeds = live.map { it.toFeed() }
    // Pulse is the default HUD surface for Sensors when no outer look overrides LocalLook.
    val look = houseLook()
    CompositionLocalProvider(LocalLook provides look) {
        SensorsHudContent(
            feeds = feeds,
            waitedMs = now - openedAt,
            recording = recorder.on,
            recordedRows = recorder.rows,
            onToggleRecord = {
                if (recorder.on) saveCsv(context, recorder.stop()) else recorder.start()
            },
            onExit = onExit,
        )
    }
}

/**
 * Sensors HUD surface: glowing live sensor traces (Canvas / drawWithCache polylines), one shared
 * ~30 fps frame clock, critically damped follow, honest silence, and TalkBack descriptions.
 * Reads [LocalLook] tokens only — zero hardcoded one-off colours.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SensorsHudContent(
    feeds: List<SensorFeed>,
    waitedMs: Long,
    recording: Boolean,
    recordedRows: Int,
    onToggleRecord: () -> Unit,
    onExit: () -> Unit,
    showShellActions: Boolean = true,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val lightTick = rememberLightTick()
    val hasActive = feeds.any { !it.silent } || recording
    // One shared frame clock (~30 fps max) for every live visualiser on the screen; frozen when backgrounded or reduced motion is on.
    val frameMs by rememberHudFrameClock(active = hasActive, motion = motion)
    val recScale by animateFloatAsState(if (recording) 1.04f else 1f, HudMotion.overshootSpring(motion), label = "rec")
    fun of(type: Int) = feeds.firstOrNull { it.type == type }

    Scaffold(
        containerColor = houseContainer(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = look.fg,
                    navigationIconContentColor = look.fg,
                    actionIconContentColor = look.fg,
                ),
                title = { Text("Sensors", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Medium) },
                navigationIcon = { ToolBackButton(onExit) },
                actions = {
                    if (showShellActions) {
                        val ctx = LocalContext.current
                        val idTool = remember(ctx) { (ctx.applicationContext as? app.ultimate.UltimateApp)?.tools?.firstOrNull { it.id == "identities" } }
                        if (idTool != null) {
                            TextButton(onClick = { lightTick(); (ctx.applicationContext as? app.ultimate.UltimateApp)?.shell?.open(idTool) }) {
                                Text("Places", color = look.pulse, fontFamily = look.face)
                            }
                        }
                    }
                    val recAlpha = if (recording) 0.45f + 0.55f * PulseTempo.level(frameMs, PulseTempo.DEFAULT_CPM, !motion) else 1f
                    TextButton(
                        onClick = { lightTick(); onToggleRecord() },
                        modifier = Modifier.scale(recScale),
                    ) {
                        if (recording) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(look.hazard.copy(alpha = recAlpha)))
                            Spacer(Modifier.width(8.dp))
                            Text("Stop · $recordedRows", color = look.hazard, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                        } else {
                            Text("Record", color = look.pulse, fontFamily = look.face)
                        }
                    }
                    if (showShellActions) ShellActions()
                },
            )
        },
        modifier = Modifier.houseBackdrop(look),
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    (of(Sensor.TYPE_ROTATION_VECTOR) ?: of(Sensor.TYPE_GAME_ROTATION_VECTOR))?.let { item { CompassHud(it, frameMs, motion) } }
                    of(Sensor.TYPE_ACCELEROMETER)?.let {
                        item { LevelHud(it, frameMs, motion) }
                        item { SteadyHandHud(it, frameMs, motion) }
                        item { GForceHud(it, frameMs, motion) }
                    }
                    of(Sensor.TYPE_LIGHT)?.let { item { LightHud(it, frameMs, motion, waitedMs) } }
                    of(Sensor.TYPE_PRESSURE)?.let { item { BarometerHud(it, waitedMs) } }
                    of(Sensor.TYPE_MAGNETIC_FIELD)?.let { item { MetalHud(it, waitedMs) } }
                }
            }
            item {
                val activeCount = feeds.count { !it.silent }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${feeds.size} sensors", color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                    Text("$activeCount live · ${feeds.size - activeCount} quiet", color = look.dim, fontSize = 12.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                }
            }
            items(feeds, key = { it.key }) { feed -> SensorHudCard(feed, waitedMs, frameMs, motion) }
        }
    }
}

@Composable
private fun HudHeroCard(
    title: String,
    value: String,
    sub: String,
    statusLabel: String,
    statusAccent: Color,
    silent: Boolean,
    talkBack: String,
    content: @Composable () -> Unit,
) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(22.dp)
    val surface = if (look.light) look.fg.copy(alpha = 0.04f) else look.sheet.copy(alpha = 0.86f)
    Column(
        Modifier.width(204.dp).clip(shape).background(surface)
            .border(BorderStroke(1.dp, if (silent) look.grid else look.pulse.copy(alpha = 0.36f)), shape)
            .semantics(mergeDescendants = true) { contentDescription = talkBack }
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title.uppercase(Locale.US), color = look.dim, fontSize = 11.sp, letterSpacing = 1.5.sp, fontFamily = look.face)
            HudStatusBadge(statusLabel, statusAccent, filled = !silent)
        }
        Box(Modifier.size(138.dp).padding(vertical = 8.dp), contentAlignment = Alignment.Center) { content() }
        Text(
            value,
            color = if (silent) look.dim else look.fg,
            fontSize = 22.sp,
            fontWeight = FontWeight.Light,
            fontFamily = look.face,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(sub, color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 2)
    }
}

/** Never encodes state in colour alone: pairs filled vs hollow indicator shape with explicit short text. */
@Composable
private fun HudStatusBadge(label: String, color: Color, filled: Boolean) {
    val look = LocalLook.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            Modifier.size(7.dp).clip(CircleShape)
                .then(if (filled) Modifier.background(color) else Modifier.border(1.dp, look.dim, CircleShape)),
        )
        Text(label, color = if (filled) color else look.dim, fontSize = 10.sp, letterSpacing = 0.8.sp, fontFamily = look.face)
    }
}

@Composable
private fun CompassHud(f: SensorFeed, frameMs: Long, motion: Boolean) {
    val look = LocalLook.current
    val v = f.values
    var azimuth = 0f
    if (v.size >= 3) {
        val m = FloatArray(9); val o = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(m, v.copyOf(min(v.size, 5)))
        SensorManager.getOrientation(m, o)
        azimuth = ((Math.toDegrees(o[0].toDouble()).toFloat()) + 360) % 360
    }
    val damped = rememberDamped(-azimuth, frameMs, motion, omega = 10f)
    val needsCalibration = !f.silent && f.accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
    val valueText = if (f.silent) "—" else "${azimuth.toInt()}° ${SensorMath.compassPoint(azimuth)}"
    val subText = when {
        f.silent -> "Waiting for heading"
        needsCalibration -> "Wave in a figure 8 to calibrate"
        else -> "Hold the phone flat"
    }
    val statusColor = when {
        f.silent -> look.dim
        needsCalibration -> look.hazard
        else -> look.pulse
    }
    val statusLabel = when {
        f.silent -> "QUIET"
        needsCalibration -> "CALIB"
        else -> "LIVE"
    }
    HudHeroCard(
        title = "Compass",
        value = valueText,
        sub = subText,
        statusLabel = statusLabel,
        statusAccent = statusColor,
        silent = f.silent,
        talkBack = SensorMath.gaugeDescription("Compass", valueText, subText, f.silent),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(look.grid, r, style = Stroke(1.dp.toPx()))
            if (!f.silent) drawCircle(look.glow, r, style = Stroke(4.dp.toPx()))
            val rotRad = Math.toRadians(damped.toDouble())
            for (i in 0 until 72) {
                val a = Math.toRadians(i * 5.0) + rotRad
                val len = if (i % 18 == 0) 12.dp.toPx() else if (i % 2 == 0) 6.dp.toPx() else 3.dp.toPx()
                val stroke = if (i % 18 == 0) 1.6.dp.toPx() else 1.dp.toPx()
                val c = if (i == 0 && !f.silent) look.hazard else look.dim.copy(alpha = if (i % 18 == 0) 0.9f else 0.45f)
                drawLine(c, Offset(center.x + (r - len) * sin(a).toFloat(), center.y - (r - len) * cos(a).toFloat()),
                    Offset(center.x + r * sin(a).toFloat(), center.y - r * cos(a).toFloat()), stroke)
            }
            if (!f.silent) {
                val na = rotRad
                val tip = Offset(center.x + r * 0.72f * sin(na).toFloat(), center.y - r * 0.72f * cos(na).toFloat())
                val left = Offset(center.x + 6.dp.toPx() * cos(na).toFloat(), center.y + 6.dp.toPx() * sin(na).toFloat())
                val right = Offset(center.x - 6.dp.toPx() * cos(na).toFloat(), center.y - 6.dp.toPx() * sin(na).toFloat())
                val needle = Path().apply { moveTo(tip.x, tip.y); lineTo(left.x, left.y); lineTo(right.x, right.y); close() }
                drawPath(needle, look.hazard)
                drawCircle(look.pulse, 3.dp.toPx(), center)
            }
        }
    }
}

@Composable
private fun LevelHud(f: SensorFeed, frameMs: Long, motion: Boolean) {
    val look = LocalLook.current
    val (pitch, roll) = if (f.values.size >= 3) SensorMath.tilt(f.values) else 0f to 0f
    val bx = rememberDamped((-roll / 45f).coerceIn(-1f, 1f), frameMs, motion)
    val by = rememberDamped((pitch / 45f).coerceIn(-1f, 1f), frameMs, motion)
    val flat = !f.silent && abs(pitch) < 1.5f && abs(roll) < 1.5f
    val accent = if (flat) look.ok else look.pulse
    val valueText = if (f.silent) "—" else String.format(Locale.US, "%.1f° · %.1f°", pitch, roll)
    val subText = when {
        f.silent -> "Waiting for tilt"
        flat -> "Level within 1.5°"
        else -> "Tilt to centre the reticle"
    }
    HudHeroCard(
        title = "Level",
        value = valueText,
        sub = subText,
        statusLabel = when { f.silent -> "QUIET"; flat -> "LEVEL"; else -> "TILT" },
        statusAccent = accent,
        silent = f.silent,
        talkBack = SensorMath.gaugeDescription("Level", valueText, subText, f.silent),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(look.grid, r, style = Stroke(1.dp.toPx()))
            drawCircle(look.grid, r * 0.24f, style = Stroke(1.dp.toPx()))
            drawLine(look.grid, Offset(center.x - r, center.y), Offset(center.x + r, center.y), 0.75.dp.toPx())
            drawLine(look.grid, Offset(center.x, center.y - r), Offset(center.x, center.y + r), 0.75.dp.toPx())
            if (!f.silent) {
                val p = Offset(center.x + bx * r * 0.78f, center.y + by * r * 0.78f)
                drawCircle(if (flat) look.ok.copy(alpha = 0.28f) else look.glow, r * 0.22f, p)
                drawCircle(accent, r * 0.12f, p)
            }
        }
    }
}

@Composable
private fun GForceHud(f: SensorFeed, frameMs: Long, motion: Boolean) {
    val look = LocalLook.current
    val g = if (f.values.size >= 3) SensorMath.gForce(f.values) else 0f
    val x = rememberDamped(if (f.values.size >= 3) (f.values[0] / SensorMath.G / 2f).coerceIn(-1f, 1f) else 0f, frameMs, motion)
    val y = rememberDamped(if (f.values.size >= 3) (f.values[1] / SensorMath.G / 2f).coerceIn(-1f, 1f) else 0f, frameMs, motion)
    val valueText = if (f.silent) "—" else String.format(Locale.US, "%.2f g", g)
    val subText = if (f.silent) "Waiting for accelerometer" else "1 g is gravity at rest"
    HudHeroCard(
        title = "G-force",
        value = valueText,
        sub = subText,
        statusLabel = if (f.silent) "QUIET" else "LIVE",
        statusAccent = look.pulse,
        silent = f.silent,
        talkBack = SensorMath.gaugeDescription("G-force", valueText, subText, f.silent),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            listOf(1f, 0.5f).forEach { drawCircle(look.grid, r * it, style = Stroke(1.dp.toPx())) }
            drawLine(look.grid, Offset(0f, center.y), Offset(size.width, center.y), 0.75.dp.toPx())
            drawLine(look.grid, Offset(center.x, 0f), Offset(center.x, size.height), 0.75.dp.toPx())
            if (!f.silent) {
                val pt = Offset(center.x - x * r, center.y + y * r)
                drawLine(look.pulse.copy(alpha = 0.5f), center, pt, 1.5.dp.toPx())
                drawCircle(look.glow, 13.dp.toPx(), pt)
                drawCircle(look.pulse, 6.dp.toPx(), pt)
            }
        }
    }
}

@Composable
private fun LightHud(f: SensorFeed, frameMs: Long, motion: Boolean, waitedMs: Long) {
    val look = LocalLook.current
    val lux = f.values.firstOrNull()
    val frac = rememberDamped(if (lux != null) (log10(lux + 1f) / 5f).coerceIn(0f, 1f) else 0f, frameMs, motion)
    val valueText = if (lux == null) "—" else "${lux.toInt()} lux"
    val subText = if (lux == null) SensorMath.waitingHint(f.type, f.onChangeOnly, waitedMs) else SensorMath.lightDescription(lux)
    HudHeroCard(
        title = "Light",
        value = valueText,
        sub = subText,
        statusLabel = if (lux == null) "QUIET" else "LIVE",
        statusAccent = look.pulse,
        silent = lux == null,
        talkBack = SensorMath.lightGaugeDescription(lux),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 8.dp.toPx()
            val pad = s
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            val topLeft = Offset(pad, pad)
            drawArc(look.grid, 135f, 270f, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            if (lux != null) {
                drawArc(look.glow, 135f, 270f * frac, false, topLeft, arcSize, style = Stroke(s * 1.9f, cap = StrokeCap.Round))
                drawArc(look.pulse, 135f, 270f * frac, false, topLeft, arcSize, style = Stroke(s * 0.7f, cap = StrokeCap.Round))
                drawCircle(look.glow.copy(alpha = (0.20f + 0.55f * frac).coerceIn(0f, 0.85f)), size.minDimension * 0.16f)
                drawCircle(look.pulse, 4.dp.toPx())
            }
        }
    }
}

@Composable
private fun BarometerHud(f: SensorFeed, waitedMs: Long) {
    val look = LocalLook.current
    val hPa = f.values.firstOrNull()
    val valueText = if (hPa == null) "—" else String.format(Locale.US, "%.1f hPa", hPa)
    val subText = if (hPa == null) SensorMath.waitingHint(f.type, f.onChangeOnly, waitedMs) else "≈ ${SensorMath.altitude(hPa).toInt()} m above sea level"
    HudHeroCard(
        title = "Barometer",
        value = valueText,
        sub = subText,
        statusLabel = if (hPa == null) "QUIET" else "LIVE",
        statusAccent = look.pulse,
        silent = hPa == null,
        talkBack = SensorMath.gaugeDescription("Barometer", valueText, subText, hPa == null),
    ) {
        HudTraceCanvas(f.history, look.pulse, look.glow, look.grid, f.silent, Modifier.fillMaxSize())
    }
}

@Composable
private fun MetalHud(f: SensorFeed, waitedMs: Long) {
    val look = LocalLook.current
    val ut = if (f.values.size >= 3) SensorMath.magnitude(f.values.copyOf(3)) else null
    val strong = ut != null && ut > 100f
    val valueText = if (ut == null) "—" else "${ut.toInt()} µT"
    val subText = when {
        ut == null -> SensorMath.waitingHint(f.type, f.onChangeOnly, waitedMs)
        strong -> "Strong magnetic field nearby"
        else -> "Earth's field is 25–65 µT"
    }
    val accent = if (strong) look.hazard else look.pulse
    HudHeroCard(
        title = "Magnetometer",
        value = valueText,
        sub = subText,
        statusLabel = when { ut == null -> "QUIET"; strong -> "HIGH"; else -> "LIVE" },
        statusAccent = accent,
        silent = ut == null,
        talkBack = SensorMath.gaugeDescription("Magnetometer", valueText, subText, ut == null),
    ) {
        HudTraceCanvas(f.history, accent, if (strong) look.hazard.copy(alpha = 0.28f) else look.glow, look.grid, ut == null, Modifier.fillMaxSize())
    }
}

/**
 * Glowing HUD sensor trace built via [drawWithCache] polylines: subtle hairline grid,
 * translucent under-glow fill, soft outer halo stroke, crisp core polyline, and a live head dot.
 * Draws an honest flat hairline when [silent] or fewer than two samples are present.
 */
@Composable
internal fun HudTraceCanvas(
    points: List<Float>,
    accent: Color,
    glow: Color,
    grid: Color,
    silent: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val linePath = Path()
            val fillPath = Path()
            var head = Offset.Zero
            val drawable = !silent && points.size >= 2 && w > 0f && h > 0f
            if (drawable) {
                val lo = points.min()
                val hi = points.max()
                val span = (hi - lo).takeIf { it > 1e-6f } ?: 1f
                val denom = maxOf(points.size - 1, 1)
                points.forEachIndexed { i, v ->
                    val x = w * i / denom
                    val y = h - ((v - lo) / span) * h * 0.78f - h * 0.11f
                    if (i == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (i == points.lastIndex) head = Offset(x, y)
                }
                fillPath.lineTo(head.x, h)
                fillPath.close()
            }
            val fillBrush = Brush.verticalGradient(listOf(glow, Color.Transparent))
            onDrawBehind {
                val hairline = 1.dp.toPx()
                drawLine(grid, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), hairline * 0.7f)
                drawLine(grid, Offset(0f, h - hairline / 2f), Offset(w, h - hairline / 2f), hairline)
                if (drawable) {
                    drawPath(fillPath, fillBrush)
                    drawPath(linePath, glow, style = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(linePath, accent, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(glow, 6.dp.toPx(), head)
                    drawCircle(accent, 2.8.dp.toPx(), head)
                }
            }
        },
    )
}

private fun typeName(s: Sensor): String = s.stringType.substringAfterLast('.').replace('_', ' ').replaceFirstChar { it.uppercase() }

private fun unit(type: Int) = when (type) {
    Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER_UNCALIBRATED -> "m/s²"
    Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> "rad/s"
    Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> "µT"
    Sensor.TYPE_LIGHT -> "lux"
    Sensor.TYPE_PRESSURE -> "hPa"
    Sensor.TYPE_PROXIMITY -> "cm"
    Sensor.TYPE_AMBIENT_TEMPERATURE -> "°C"
    Sensor.TYPE_RELATIVE_HUMIDITY -> "%"
    Sensor.TYPE_HEART_RATE -> "bpm"
    else -> ""
}

@Composable
private fun SensorHudCard(f: SensorFeed, waitedMs: Long, frameMs: Long, motion: Boolean) {
    val look = LocalLook.current
    val lightTick = rememberLightTick()
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val surface = if (look.light) look.fg.copy(alpha = 0.04f) else look.sheet.copy(alpha = 0.78f)
    val readingText = if (f.silent) {
        SensorMath.waitingHint(f.type, f.onChangeOnly, waitedMs)
    } else {
        (f.values.take(3).joinToString("   ") { String.format(Locale.US, "%.2f", it) } + " " + unit(f.type)).trim()
    }
    val talkBack = SensorMath.gaugeDescription(f.title, if (f.silent) "—" else readingText, if (f.silent) readingText else f.hardwareName, f.silent)
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(surface)
            .border(BorderStroke(1.dp, if (f.silent) look.grid else look.grid.copy(alpha = 0.9f)), shape)
            .clickable { lightTick(); open = !open }
            .semantics(mergeDescendants = true) { contentDescription = talkBack }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(f.title, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                    HudStatusBadge(if (f.silent) "QUIET" else "LIVE", if (f.silent) look.dim else look.ok, filled = !f.silent)
                }
                Text(f.hardwareName, color = look.dim, fontSize = 11.sp, fontFamily = look.face, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            HudTraceCanvas(f.history, look.pulse, look.glow, look.grid, f.silent, Modifier.width(96.dp).height(34.dp))
        }
        Text(
            readingText,
            color = if (f.silent) look.dim else look.fg,
            fontSize = 14.sp,
            fontFamily = if (f.silent) look.face else FontFamily.Monospace,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(top = 6.dp),
        )
        if (f.values.size >= 3 && f.type != Sensor.TYPE_ROTATION_VECTOR && f.type != Sensor.TYPE_GAME_ROTATION_VECTOR) {
            AxisHudBars(f, frameMs, motion)
        }
        if (open) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(look.grid))
            Spacer(Modifier.height(4.dp))
            listOf(
                "Maker" to f.vendor,
                "Range" to "${f.maximumRange} ${unit(f.type)}".trim(),
                "Resolution" to "${f.resolution}",
                "Power" to "${f.powerMa} mA",
                "Fastest rate" to if (f.minDelayUs > 0) "${1_000_000 / f.minDelayUs} Hz" else "on change",
                "Wakes the phone" to if (f.wakeUp) "yes" else "no",
            ).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(k, Modifier.weight(1f), color = look.dim, fontSize = 12.sp, fontFamily = look.face)
                    Text(v, color = look.fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

/** X, Y and Z as damped HUD bars growing from the centre, using look tokens rather than one-off colours. */
@Composable
private fun AxisHudBars(f: SensorFeed, frameMs: Long, motion: Boolean) {
    val look = LocalLook.current
    val peak = remember(f.key) { mutableStateOf(1f) }
    val v = f.values
    peak.value = maxOf(peak.value, abs(v[0]), abs(v[1]), abs(v[2]))
    val barColors = listOf(look.hazard, look.ok, look.pulse)
    val labels = listOf("x", "y", "z")
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, axis ->
            val frac = rememberDamped((v[i] / peak.value).coerceIn(-1f, 1f), frameMs, motion)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(axis, Modifier.width(14.dp), color = look.dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                Canvas(Modifier.weight(1f).height(5.dp)) {
                    drawRoundRect(look.grid, cornerRadius = CornerRadius(2.5.dp.toPx()))
                    val mid = size.width / 2f
                    val w = mid * abs(frac)
                    drawRoundRect(barColors[i], Offset(if (frac < 0) mid - w else mid, 0f), Size(w, size.height), CornerRadius(2.5.dp.toPx()))
                }
            }
        }
    }
}

/** A little game on the level: keep the ball in the centre ring as long as you can. */
@Composable
private fun SteadyHandHud(f: SensorFeed, frameMs: Long, motion: Boolean) {
    val look = LocalLook.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sensors", Context.MODE_PRIVATE) }
    var best by remember { mutableLongStateOf(prefs.getLong("steady", 0)) }
    var since by remember { mutableLongStateOf(0L) }
    var held by remember { mutableLongStateOf(0L) }
    val (pitch, roll) = if (f.values.size >= 3) SensorMath.tilt(f.values) else 0f to 0f
    val x = rememberDamped((-roll / 15f).coerceIn(-1f, 1f), frameMs, motion, omega = 16f)
    val y = rememberDamped((pitch / 15f).coerceIn(-1f, 1f), frameMs, motion, omega = 16f)
    val inside = !f.silent && hypot(x, y) < 0.25f
    LaunchedEffect(inside) {
        if (!inside) { since = 0; return@LaunchedEffect }
        since = android.os.SystemClock.elapsedRealtime()
        while (true) {
            held = android.os.SystemClock.elapsedRealtime() - since
            if (held > best) { best = held; prefs.edit().putLong("steady", best).apply() }
            kotlinx.coroutines.delay(50)
        }
    }
    val ball = if (inside) look.ok else look.pulse
    val valueText = if (f.silent) "—" else String.format(Locale.US, "%.1f s", (if (inside) held else 0) / 1000f)
    val subText = "Best ${String.format(Locale.US, "%.1f", best / 1000f)} s · keep in ring"
    HudHeroCard(
        title = "Steady hand",
        value = valueText,
        sub = subText,
        statusLabel = when { f.silent -> "QUIET"; inside -> "LOCK"; else -> "HOLD" },
        statusAccent = ball,
        silent = f.silent,
        talkBack = SensorMath.gaugeDescription("Steady hand", valueText, subText, f.silent),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(look.grid, r, style = Stroke(1.dp.toPx()))
            drawCircle(if (inside) look.ok.copy(alpha = 0.16f) else look.grid.copy(alpha = 0.35f), r * 0.25f)
            drawCircle(if (inside) look.ok else look.grid, r * 0.25f, style = Stroke(1.2.dp.toPx()))
            if (!f.silent) {
                val p = Offset(center.x + x * r * 0.85f, center.y + y * r * 0.85f)
                drawCircle(if (inside) look.ok.copy(alpha = 0.28f) else look.glow, r * 0.16f, p)
                drawCircle(ball, r * 0.09f, p)
            }
        }
    }
}

private fun saveCsv(context: Context, csv: String) {
    val name = "sensors-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(java.util.Date())}.csv"
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/csv")
        put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/Ultimate")
    }
    val uri = runCatching {
        context.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!.also { u -> context.contentResolver.openOutputStream(u)!!.use { it.write(csv.toByteArray()) } }
    }.getOrNull()
    if (uri == null) { android.widget.Toast.makeText(context, "Couldn't save the recording", android.widget.Toast.LENGTH_SHORT).show(); return }
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    android.widget.Toast.makeText(context, "Saved $name to Downloads/Ultimate", android.widget.Toast.LENGTH_SHORT).show()
    context.startActivity(android.content.Intent.createChooser(send, "Share recording"))
}
