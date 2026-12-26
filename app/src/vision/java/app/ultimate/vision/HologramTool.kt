package app.ultimate.vision

import androidx.lifecycle.compose.LifecycleStartEffect
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.holo.EyeSmoother
import app.ultimate.holo.HoloMath
import app.ultimate.holo.HoloRenderer
import app.ultimate.holo.HoloWords
import app.ultimate.holo.InkMind
import app.ultimate.holo.SqueezeBox
import app.ultimate.echo.EchoTool
import app.ultimate.echo.SonarState
import app.ultimate.health.LiveHeart
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PanTool
import app.ultimate.holo.V3
import app.ultimate.holo.ease
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.cos
import kotlin.math.sin

/**
 * A 3D hologram on a folding phone. Stand the phone half open like a tiny laptop: the bottom half becomes a floor,
 * the top half a wall, and a little octopus stands where they meet, drawn for where your eyes are (from the front
 * camera, only on a tap) so it looks solid as you move your head. Open flat, it sits in a well under the glass.
 * Works on any phone; on one without a fold sensor it is shown open flat.
 */
class HologramTool(private val app: UltimateApp) : Tool {
    override val id = "hologram"
    override val title = "Hologram"
    override val tagline = "Ink, a 3D octopus on your half-folded phone: follows your eyes, feels your hand, plays the squeeze-box"
    override val icon = Icons.Rounded.ViewInAr
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Fold it half open · Follows your eyes")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        BackHandler(onBack = onExit)
        val context = LocalContext.current
        val view = LocalView.current
        val renderer = remember { HoloRenderer() }
        val hinge by rememberHinge(context)
        var manualHinge by remember { mutableFloatStateOf(180f) }
        val angle = hinge ?: manualHinge
        val pose = HoloWords.pose(hinge)

        // Full screen while it runs, so the two halves of the picture are the two halves of the glass.
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            val window = context.findActivity()?.window
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose { view.keepScreenOn = false; bars?.show(WindowInsetsCompat.Type.systemBars()) }
        }

        var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
        var tracking by remember { mutableStateOf(false) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; tracking = it }
        val faceAt = remember { AtomicLong(0L) }
        var faceSeen by remember { mutableStateOf(false) }
        val dark by CameraLight.dark.collectAsState()
        // Dragging moves a stand-in eye around the octopus when the camera isn't following you.
        var az by remember { mutableFloatStateOf(0f) }
        var el by remember { mutableFloatStateOf(0.67f) }
        var tipShownAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val dm = context.resources.displayMetrics
        val xdpi = dm.xdpi.takeIf { it > 100f } ?: dm.densityDpi.toFloat()
        val ydpi = dm.ydpi.takeIf { it > 100f } ?: dm.densityDpi.toFloat()
        var screenH by remember { mutableIntStateOf(0) }

        LaunchedEffect(angle) { renderer.hingeDeg = angle }

        // Ink: hand sensing by sound (Echo), light, the fold, the watch's heart rate and the squeeze-box.
        val mind = remember { InkMind() }
        val box = remember { SqueezeBox() }
        val sonar = remember { (app.tools.firstOrNull { it is EchoTool } as? EchoTool)?.sonar }
        val sonarState by (sonar?.state ?: remember { MutableStateFlow<SonarState>(SonarState.Off) }).collectAsState()
        var micAllowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
        var handOn by remember { mutableStateOf(false) }
        val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micAllowed = it; if (it) { handOn = true; sonar?.start() } }
        LifecycleStartEffect(Unit) { onStopOrDispose { if (handOn) { handOn = false; sonar?.stop() } } }
        var breathe by remember { mutableStateOf(false) }
        var squeeze by remember { mutableStateOf(false) }
        var mood by remember { mutableStateOf(InkMind.Mood.CALM) }
        val lux = rememberLux(context)
        val heart by LiveHeart.bpm.collectAsState()
        val vibrator = remember { context.getSystemService(Vibrator::class.java) }
        LaunchedEffect(Unit) {
            var last = System.currentTimeMillis()
            var lastPurr = 0L
            var wasInhaling = false
            while (true) {
                delay(16)
                val t = System.currentTimeMillis()
                box.hinge(renderer.hingeDeg, t)
                val frame = (sonarState as? SonarState.Running)?.frame?.takeIf { handOn && !it.phoneMoving }
                val side = frame?.lean?.toFloat() ?: frame?.bearingDeg?.let { (it / 45.0).coerceIn(-1.0, 1.0).toFloat() } ?: 0f
                val hb = heart
                val p = mind.step(InkMind.Senses(
                    handM = frame?.fix?.rangeM, handConfidence = frame?.fix?.confidence ?: 0.0, handSide = side,
                    lux = lux.value, hingeDeg = renderer.hingeDeg, heartBpm = hb?.first, heartAgeMs = hb?.let { t - it.second } ?: Long.MAX_VALUE,
                    bellows = if (squeeze && box.chord != null) box.pressure else 0f, breatheGuide = breathe,
                ), t - last)
                renderer.ink = p
                mood = p.mood
                // A purr is a quick run of soft taps; the breathing guide taps once at the start of each breath in.
                if (p.purr > 0.3f && t - lastPurr > 90) {
                    lastPurr = t
                    runCatching { vibrator?.vibrate(VibrationEffect.createOneShot(18, (40 + 120 * p.purr).toInt().coerceIn(1, 255))) }
                }
                val inhaling = InkMind.inhaling(mind.breathPhase)
                if (breathe && inhaling && !wasInhaling) runCatching { vibrator?.vibrate(VibrationEffect.createOneShot(70, 90)) }
                wasInhaling = inhaling
                last = t
            }
        }
        // The squeeze-box plays only while its mode is on.
        DisposableEffect(squeeze) {
            if (!squeeze) return@DisposableEffect onDispose { }
            val rate = 44100
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(maxOf(min, 4096)).setTransferMode(AudioTrack.MODE_STREAM).build()
            }.getOrNull()
            val playing = java.util.concurrent.atomic.AtomicBoolean(true)
            val thread = Thread {
                val buf = FloatArray(512)
                runCatching { track?.play() }
                while (playing.get() && track != null) { box.render(buf); track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING) }
            }.apply { name = "squeeze-box"; start() }
            onDispose { playing.set(false); box.chord = null; runCatching { thread.join(300) }; runCatching { track?.stop() }; runCatching { track?.release() } }
        }
        val glView = remember { arrayOfNulls<GLSurfaceView>(1) }
        // Without a face to follow, ease the eye toward the dragged view point.
        LaunchedEffect(Unit) {
            var last = System.currentTimeMillis()
            while (true) {
                delay(16)
                val t = System.currentTimeMillis()
                now = t
                faceSeen = tracking && t - faceAt.get() < 1500
                if (!faceSeen) {
                    val d = 420f
                    val target = V3(d * cos(el) * sin(az), d * sin(el), d * cos(el) * cos(az))
                    renderer.eye = ease(renderer.eye, target, t - last, 250f)
                }
                last = t
            }
        }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    glView[0] = this
                    setEGLContextClientVersion(2)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        val loc = IntArray(2); v.getLocationOnScreen(loc)
                        val h = v.rootView.height.takeIf { it > 0 } ?: v.height
                        screenH = h
                        // The fold is across the middle of the whole screen, wherever this view starts.
                        renderer.creaseFromTop = (h / 2 - loc[1]).coerceIn(1, (v.height - 1).coerceAtLeast(1))
                    }
                }
            }, modifier = Modifier.fillMaxSize().pointerInput(tracking) {
                detectDragGestures { _, d ->
                    az = (az - d.x / 400f).coerceIn(-1.2f, 1.2f)
                    el = (el + d.y / 500f).coerceIn(0.15f, 1.45f)
                }
            }.pointerInput(Unit) { detectTapGestures { tipShownAt = System.currentTimeMillis() } })
            GlLifecycle(glView)

            if (tracking && allowed) {
                Column(Modifier.align(Alignment.TopStart).padding(12.dp).width(84.dp)) {
                    Box(Modifier.size(84.dp, 112.dp).clip(RoundedCornerShape(10.dp))) {
                        EyeTracker(onEye = { e, t ->
                            faceAt.set(t)
                            renderer.eye = smoother.filter(e, t)
                        }, cameraFromFold = { (screenH / 2f / ydpi * 25.4f - 7f).coerceAtLeast(20f) }, hinge = { renderer.hingeDeg })
                    }
                    Text("Camera on · eyes only", color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }

            Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sonar != null) RoundButton(Icons.Rounded.PanTool, if (handOn) "Stop sensing my hand" else "Sense my hand with sound, so Ink can feel it", on = handOn) {
                    tipShownAt = System.currentTimeMillis()
                    when {
                        handOn -> { handOn = false; sonar.stop() }
                        micAllowed -> { handOn = true; sonar.start() }
                        else -> askMic.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                RoundButton(Icons.Rounded.Air, if (breathe) "Stop breathing with Ink" else "Breathe with Ink", on = breathe) { breathe = !breathe; tipShownAt = System.currentTimeMillis() }
                RoundButton(Icons.Rounded.MusicNote, if (squeeze) "Put the squeeze-box away" else "Play the squeeze-box", on = squeeze) { squeeze = !squeeze; tipShownAt = System.currentTimeMillis() }
                RoundButton(if (tracking) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    if (tracking) "Stop following my eyes" else "Follow my eyes with the front camera", on = tracking) {
                    tipShownAt = System.currentTimeMillis()
                    when {
                        tracking -> { tracking = false; smoother.reset() }
                        allowed -> tracking = true
                        else -> ask.launch(Manifest.permission.CAMERA)
                    }
                }
                RoundButton(Icons.Rounded.Close, "Close hologram", on = false, onClick = onExit)
            }

            val showTip = now - tipShownAt < TIP_MS
            if (showTip || pose == HoloWords.Pose.OTHER) {
                Column(Modifier.align(Alignment.TopCenter).padding(top = 64.dp, start = 16.dp, end = 16.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp)).background(Color(0xCC101820)).padding(12.dp)) {
                    Text(HoloWords.tip(pose, tracking && allowed, faceSeen, dark), color = Color.White, fontSize = 14.sp)
                    HoloWords.inkTip(handOn = handOn && sonarState !is SonarState.Failed, breathe = breathe, squeeze = squeeze, hasHinge = hinge != null, heartBpm = heart?.takeIf { now - it.second <= InkMind.HEART_FRESH_MS }?.first)?.let {
                        Text(it, color = Color(0xFFB0C4D0), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    (sonarState as? SonarState.Failed)?.takeIf { handOn }?.let { Text(it.why, color = Color(0xFFFFB4A8), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                    if (tracking && allowed) Text(HoloWords.CAMERA_NOTE, color = Color(0xFFB0C4D0), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (squeeze) ChordPads(box, hasHinge = hinge != null, modifier = Modifier.align(Alignment.BottomCenter))
            else if (mood != InkMind.Mood.CALM) Text(InkMind.caption(mood), color = Color(0xFFCFE8F0), fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp, start = 16.dp, end = 16.dp))

            if (pose == HoloWords.Pose.NO_SENSOR && showTip && !squeeze) {
                Column(Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp)).background(Color(0xCC101820)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("Fold angle ${manualHinge.toInt()}° (pretend)", color = Color.White, fontSize = 13.sp)
                    Slider(value = manualHinge, onValueChange = { manualHinge = it; tipShownAt = System.currentTimeMillis() }, valueRange = 80f..180f)
                }
            }
        }
    }

    private val smoother = EyeSmoother()

    @Composable
    private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
        IconButton(onClick = onClick, modifier = Modifier.size(44.dp).clip(CircleShape).background(if (on) Color(0xCC2E7D9A) else Color(0x99101820))) {
            Icon(icon, contentDescription = label, tint = Color.White)
        }
    }

    /** Pauses and resumes the drawing thread with the screen, so nothing is drawn in the background. */
    @Composable
    private fun GlLifecycle(view: Array<GLSurfaceView?>) {
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val obs = LifecycleEventObserver { _, e ->
                when (e) {
                    Lifecycle.Event.ON_PAUSE -> view[0]?.onPause()
                    Lifecycle.Event.ON_RESUME -> view[0]?.onResume()
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
        }
    }

    companion object {
        const val TIP_MS = 7000L
    }
}

/** Six chord buttons along the bottom: hold one and pump the fold to play it. */
@Composable
private fun ChordPads(box: SqueezeBox, hasHinge: Boolean, modifier: Modifier) {
    var held by remember { mutableStateOf<SqueezeBox.Chord?>(null) }
    Column(modifier.fillMaxWidth().padding(10.dp)) {
        Text(if (hasHinge) "Hold a chord and open and close the phone to pump the bellows" else "Hold a chord to play it",
            color = Color(0xFFCFE8F0), fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
        for (row in SqueezeBox.Chord.entries.chunked(3)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in row) {
                    Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (held == c) Color(0xEE2E7D9A) else Color(0xAA1C2A36))
                        .pointerInput(c) {
                            detectTapGestures(onPress = {
                                held = c; box.chord = c; if (!hasHinge) box.steady(true)
                                tryAwaitRelease()
                                if (held == c) { held = null; box.chord = null; if (!hasHinge) box.steady(false) }
                            })
                        }, contentAlignment = Alignment.Center) {
                        Text(c.label, color = Color.White, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}

/** The ambient light in lux, or null on a phone without a light sensor. */
@Composable
internal fun rememberLux(context: Context): androidx.compose.runtime.State<Float?> {
    val state = remember { mutableStateOf<Float?>(null) }
    LifecycleStartEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { state.value = e.values.firstOrNull() }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onStopOrDispose { sm?.unregisterListener(listener) }
    }
    return state
}

/** The live hinge angle in degrees (0 closed, 180 flat), or null on a phone without a fold sensor. */
@Composable
internal fun rememberHinge(context: Context): androidx.compose.runtime.State<Float?> {
    val state = remember { mutableStateOf<Float?>(null) }
    LifecycleStartEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { state.value = e.values.firstOrNull() }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (sensor != null) { state.value = 90f; sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI) }
        onStopOrDispose { sm?.unregisterListener(listener) }
    }
    return state
}

/**
 * Finds the point between your eyes with the front camera and MediaPipe's face landmarks, on the phone, and hands it
 * over in world millimetres. Frames are looked at and dropped; nothing is kept.
 */
@Composable
internal fun EyeTracker(onEye: (V3, Long) -> Unit, cameraFromFold: () -> Float, hinge: () -> Float) {
    val context = LocalContext.current
    val focal = remember { frontFocal(context) }
    val size = remember { java.util.concurrent.atomic.AtomicReference(0 to 0) }
    val landmarker = remember {
        runCatching {
            FaceLandmarker.createFromOptions(context, FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM).setNumFaces(1)
                .setResultListener { result, _ ->
                    val lm = result.faceLandmarks().firstOrNull() ?: return@setResultListener
                    val (w, h) = size.get()
                    if (w == 0) return@setResultListener
                    // Pupil centres when the model gives irises (478 points), else the middle of each eye's corners.
                    val (ax, ay) = if (lm.size >= 478) lm[468].x() to lm[468].y() else (lm[33].x() + lm[133].x()) / 2 to (lm[33].y() + lm[133].y()) / 2
                    val (bx, by) = if (lm.size >= 478) lm[473].x() to lm[473].y() else (lm[362].x() + lm[263].x()) / 2 to (lm[362].y() + lm[263].y()) / 2
                    val f = focal?.let { HoloMath.focalPx(it.first, it.second, maxOf(w, h)) } ?: HoloMath.focalPxFallback(maxOf(w, h))
                    HoloMath.eyeFromPupils(ax, ay, bx, by, w, h, f, hinge(), cameraFromFold())?.let { onEye(it, System.currentTimeMillis()) }
                }.setErrorListener { }.build())
        }.getOrNull()
    }
    DisposableEffect(Unit) { onDispose { runCatching { landmarker?.close() } } }
    AnalysedCamera(front = true) { bmp, t ->
        size.set(bmp.width to bmp.height)
        landmarker?.detectAsync(BitmapImageBuilder(bmp).build(), t)
    }
}

/** The front lens's focal length and the sensor's long side, in mm, or null if the camera doesn't say. */
private fun frontFocal(context: Context): Pair<Float, Float>? = runCatching {
    val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT }
    val ch = cm.getCameraCharacteristics(id)
    val f = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
    val s = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!
    f to maxOf(s.width, s.height)
}.getOrNull()

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
