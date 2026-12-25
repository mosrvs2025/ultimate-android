package app.ultimate.vision

import app.ultimate.core.orSay
import app.ultimate.core.glassFill
import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.AudioManager
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BackHand
import app.ultimate.core.alive.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Info
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.air.AirActions
import app.ultimate.air.AirGestures
import app.ultimate.air.FaceExpressions
import app.ultimate.air.PhoneActions
import app.ultimate.air.HandPose
import app.ultimate.health.LiveHeart
import app.ultimate.air.FingerShapes
import app.ultimate.core.LibraryItem
import app.ultimate.core.Signal
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.echo.EchoTool
import app.ultimate.echo.GestureBrain
import app.ultimate.echo.GestureModel
import app.ultimate.echo.LearnedNames
import app.ultimate.echo.SonarHistory
import app.ultimate.echo.Truth
import app.ultimate.echo.TruthTag
import app.ultimate.home.QuickActions
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

/**
 * Air control: the camera watches your hand from across the room (about 2-3 m) and turns gestures into actions: swipe
 * to skip a track, thumbs up for louder, an open palm to pause, a pinch for the flashlight, and anything else through
 * Rules, since every gesture is also a signal. It can also watch your face: eyebrows up or down, smile, mouth open,
 * pucker, puffed cheeks, wink and blink. On the phone only; frames are looked at and dropped.
 *
 * It always opens watching only: you see the tracking and what each gesture would do, and nothing happens on the phone
 * until you turn on "Gestures do things" for that visit.
 */
class AirTool(private val app: UltimateApp) : Tool {
    override val id = "air"
    override val title = "Air control"
    override val tagline = "Control your phone with hand gestures, from across the room"
    override val icon = Icons.Rounded.BackHand
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Gestures, through the camera")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    private val pose = MutableStateFlow<HandPose?>(null)
    private val gesture = MutableStateFlow<Pair<AirGestures.Gesture, Long>?>(null)
    private val face = MutableStateFlow<FacePose?>(null)
    /** Retrains Echo after a visit without holding up the screen; lives as long as the app. */
    private val learnScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    /** How many sonar examples this visit gave Echo, for the chip. */
    private val learnedThisVisit = MutableStateFlow(0)

    /** A face as the landmarker saw it: its points (0..1 of the picture) and its blendshape scores. */
    data class FacePose(val points: List<Pair<Float, Float>>, val scores: Map<String, Float>, val at: Long)

    private fun actionsPrefs(c: Context) = c.getSharedPreferences("air_actions", Context.MODE_PRIVATE)
    private fun action(c: Context, kind: String) = actionsPrefs(c).getString(kind, AirActions.DEFAULTS[kind] ?: "none") ?: "none"

    /** Carries out what [kind] is set to do. */
    private fun perform(c: Context, kind: String) {
        // "Hands-free call" opens Playground's calling, where the face picks who to call.
        if (action(c, kind) == "call") { app.tools.firstOrNull { it.id == "playground" }?.let { app.shell.open(it, ToolLaunch(query = "call")) }; return }
        PhoneActions.perform(c, action(c, kind)) { app.shell.exitTool() }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        BackHandler(onBack = onExit)
        val context = LocalContext.current
        val haptics = LocalHapticFeedback.current
        var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
        var front by remember { mutableStateOf(true) }
        val hand by pose.collectAsStateWithLifecycle()
        val last by gesture.collectAsStateWithLifecycle()
        val chosen = remember { mutableStateMapOf<String, String>().apply { (AirGestures.ALL + FaceExpressions.ALL).forEach { (k, _) -> put(k, action(context, k)) } } }
        val trail = remember { ArrayDeque<Pair<Float, Float>>() }
        val detector = remember(front) { AirGestures(mirrored = front) }
        val shapes = remember { FingerShapes() }
        // Off on every visit: watching shows what would happen, and only this switch lets gestures act.
        var acting by remember { mutableStateOf(false) }
        var faceMode by remember { mutableStateOf(false) }
        // Both: hand and face tracked together from the same camera.
        var both by remember { mutableStateOf(false) }
        val seenFace by face.collectAsStateWithLifecycle()
        val expressions = remember { FaceExpressions() }
        var levels by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
        // Echo learns in the background: the sonar runs alongside the camera, and every hand gesture the camera confirms
        // becomes an example of what that gesture sounds like. Saved, and Echo retrained, when you leave.
        val echo = app.tools.firstOrNull { it.id == "echo" } as? EchoTool
        val learnPrefs = remember { context.getSharedPreferences("air", Context.MODE_PRIVATE) }
        var learning by remember { mutableStateOf(learnPrefs.getBoolean("echo_learns", true)) }
        val history = remember { SonarHistory() }
        val fresh = remember { mutableListOf<GestureModel.Sample>() }
        val newCount by learnedThisVisit.collectAsStateWithLifecycle()
        var lastHandGesture by remember { mutableStateOf(0L) }
        val teachable = remember { LearnedNames.TEACHABLE.map { it.first }.toSet() }
        DisposableEffect(allowed, faceMode, learning) {
            var startedHere = false
            val on = allowed && !faceMode && learning && echo != null
            if (on) {
                echo!!.sonar.onFeatures = { t, f -> history.add(t, f) }
                if (!echo.sonar.running) { echo.sonar.start(); startedHere = true }
            }
            onDispose {
                if (on) { echo!!.sonar.onFeatures = null; if (startedHere) echo.sonar.stop() }
                val batch = synchronized(fresh) { fresh.toList().also { fresh.clear() } }
                if (echo != null && batch.any { it.label != GestureModel.NONE }) learnScope.launch {
                    val merged = GestureBrain.merge(echo.sonar.learned?.examples, batch)
                    val brain = GestureBrain.build(merged)
                    GestureBrain.save(context, brain); echo.sonar.learned = brain
                }
            }
        }
        LaunchedEffect(learning, faceMode) {
            learnedThisVisit.value = 0
            // Quiet moments teach "nothing", about one for every gesture, so a still room stays still.
            while (learning && !faceMode) {
                kotlinx.coroutines.delay(2_000)
                val now = System.currentTimeMillis()
                val gestures = synchronized(fresh) { fresh.count { it.label != GestureModel.NONE } }
                val quiet = synchronized(fresh) { fresh.count { it.label == GestureModel.NONE } }
                if (now - lastHandGesture > 1_500 && quiet < gestures + 5) history.window(now)?.let { x -> synchronized(fresh) { fresh += GestureModel.Sample(GestureModel.NONE, x) } }
            }
        }
        fun fire(kind: String, label: String, now: Long) {
            if (learning && !faceMode && kind in teachable) {
                lastHandGesture = now
                learnScope.launch {
                    kotlinx.coroutines.delay(150) // the sound of the gesture's end arrives just after the camera sees it
                    history.window(System.currentTimeMillis())?.let { x -> synchronized(fresh) { fresh += GestureModel.Sample(kind, x) }; learnedThisVisit.value++ }
                }
            }
            gesture.value = AirGestures.Gesture(kind, label) to now
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (!acting) return
            app.senses.publish(Signal("air", kind, "You gestured: $label"))
            perform(context, kind)
        }
        // Keep the screen on while it watches, and show it under Live now with Stop.
        val view = LocalView.current
        DisposableEffect(allowed) {
            if (allowed) { view.keepScreenOn = true; app.senses.begin("air", "air", "Air control is watching your hand", sensitive = true) { onExit() } }
            onDispose { view.keepScreenOn = false; app.senses.end("air") }
        }
        LaunchedEffect(hand) {
            val now = System.currentTimeMillis()
            hand?.let { trail.addLast(it.palm); while (trail.size > 24) trail.removeFirst() } ?: run { if (trail.isNotEmpty()) trail.removeFirst() }
            detector.feed(hand, now)?.let { g -> fire(g.kind, g.label, now) }
            hand?.let { h -> shapes.feed(h.points, now)?.let { k -> fire(k, FingerShapes.LABELS.getValue(k), now) } }
        }
        LaunchedEffect(seenFace) {
            val f = seenFace ?: return@LaunchedEffect
            val reading = expressions.feed(f.scores, f.at)
            levels = reading.levels
            reading.fired?.let { fire("face_${it.kind}", it.label, f.at) }
        }

        var ring by remember { mutableStateOf(false) }
        androidx.compose.foundation.layout.Box {
        Scaffold(topBar = { TopAppBar(title = { Text("Air control") }, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!allowed) {
                    Text("Prop the phone up facing you. The camera watches your hand and turns gestures into actions, from up to about 2-3 metres. Everything runs on the phone; frames are looked at and dropped, never saved.", style = MaterialTheme.typography.bodyLarge)
                    Button({ ask.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") }
                    return@Column
                }
                // Air mode uses the camera from a service, so while it runs this screen leaves the camera to it.
                val airRunning by AirBridge.running.collectAsStateWithLifecycle()
                var practicing by remember { mutableStateOf(false) }
                val startAir = { onExit(); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ AirBridge.start(context) }, 400); Unit }
                if (practicing) {
                    AirPractice(pose, onDone = { AirBridge.setPracticed(context); practicing = false; startAir() }, onCancel = { practicing = false })
                    return@Column
                }
                var info by remember { mutableStateOf(false) }
                val tryStart = { if (!AirBridge.accessibilityOn(context)) info = true else if (AirBridge.practiced(context)) startAir() else practicing = true }
                if (airRunning) {
                    AirModeCard(true, onStart = tryStart, onPractice = { practicing = true }, onStop = { AirBridge.stop(context) })
                    return@Column
                }
                // One compact bar instead of stacked cards: start Air mode, let gestures act, and (i) for the how-to.
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 6.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.FilledTonalButton(tryStart) { Text(if (AirBridge.practiced(context)) "Start Air mode" else "Learn Air mode") }
                    Box(Modifier.weight(1f))
                    Text(if (acting) "Gestures act" else "Watching", style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable { acting = !acting })
                    Switch(acting, { acting = it }, Modifier.padding(horizontal = 6.dp).graphicsLayer { scaleX = 0.85f; scaleY = 0.85f })
                    app.tools.firstOrNull { it.id == "playground" }?.let { pg -> androidx.compose.material3.TextButton({ app.shell.open(pg) }) { Text("✨ Playground") } }
                    IconButton({ info = true }) { Icon(androidx.compose.material.icons.Icons.Rounded.Info, "How Air control works") }
                }
                DarkHint(ring) { ring = !ring }
                if (info) androidx.compose.material3.ModalBottomSheet({ info = false }) {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AirModeCard(false, onStart = { info = false; tryStart() }, onPractice = { info = false; practicing = true }, onStop = { AirBridge.stop(context) })
                        Text("Gestures act: off, this screen only shows what each gesture would do. On, gestures control the phone and trigger Rules (\"When I give a thumbs up, …\") until you leave.",
                            style = MaterialTheme.typography.bodyMedium)
                        RecordForTraining()
                        Text("Works best in good light with your whole hand in view, up to about 2-3 m. Frames are looked at and dropped, never saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // Phones: camera on top, the rest scrolls below. Tablets and wide screens: side by side.
                val cfg = androidx.compose.ui.platform.LocalConfiguration.current
                SplitIfWide(cfg.screenWidthDp >= 720, (cfg.screenHeightDp * 0.42f).dp, { camMod ->
                // The camera stays at the top; everything below scrolls under it.
                Box(camMod.clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
                    key(front, faceMode, both) { if (both) HolisticCamera(front, pose, face) else if (faceMode) FaceCamera(front, face) else GestureCamera(front, pose) }
                    val now = System.currentTimeMillis()
                    if (faceMode || both) seenFace?.takeIf { now - it.at < 400 }?.let { f ->
                        Canvas(Modifier.fillMaxSize()) {
                            val c = Color(0xFF7FD3FF).copy(alpha = 0.75f)
                            f.points.forEach { p -> drawCircle(c, 1.2.dp.toPx(), Offset((if (front) 1 - p.first else p.first) * size.width, p.second * size.height)) }
                        }
                    }
                    if (!faceMode || both) hand?.takeIf { now - it.at < 400 }?.let { h ->
                        Canvas(Modifier.fillMaxSize()) {
                            fun o(p: Pair<Float, Float>) = Offset((if (front) 1 - p.first else p.first) * size.width, p.second * size.height)
                            // The palm's trail, fading, then the hand's bones and joints, then the air pointer on the index tip.
                            trail.forEachIndexed { i, p -> drawCircle(Color(0xFF7FD3FF).copy(alpha = i / 24f), (3 + i * 0.4f).dp.toPx(), o(p)) }
                            BONES.forEach { (a, b) -> drawLine(Color.White.copy(alpha = 0.8f), o(h.points[a]), o(h.points[b]), strokeWidth = 3.dp.toPx()) }
                            h.points.forEach { drawCircle(Color(0xFF3DDC97), 4.dp.toPx(), o(it)) }
                            // Your watch's heart rate, on your wrist, while the watch is sending it.
                            LiveHeart.bpm.value?.takeIf { System.currentTimeMillis() - it.second < 15_000 }?.let { (bpm, _) ->
                                val w = o(h.points[0])
                                drawRoundRect(Color.Black.copy(alpha = 0.6f), Offset(w.x - 34.dp.toPx(), w.y + 8.dp.toPx()), androidx.compose.ui.geometry.Size(68.dp.toPx(), 26.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(13.dp.toPx()))
                                drawContext.canvas.nativeCanvas.drawText("❤️ $bpm", w.x, w.y + 27.dp.toPx(), android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 14.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true })
                            }
                            // Every fingertip lights up: thumb and index (the pinch pair) warm, the others cool.
                            listOf(4 to 0xFFFFC857, 8 to 0xFFFF8A5C, 12 to 0xFF3DDC97, 16 to 0xFF7FD3FF, 20 to 0xFFB98CFF).forEach { (tip, c) ->
                                drawCircle(Color(c), (if (tip == 8) 12 else 9).dp.toPx(), o(h.points[tip]))
                            }
                        }
                    }
                    TruthTag(Truth.Estimate, Modifier.align(Alignment.TopStart).padding(10.dp))
                    // The watch's motion along the bottom, so camera and wrist can be read together.
                    WatchRibbon(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp))
                    // Hand / Face and the camera flip float on the picture, so they never scroll away.
                    Row(Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        listOf(0 to "Hand", 1 to "Face", 2 to "Both").forEach { (m, label) ->
                            val sel = if (both) m == 2 else if (faceMode) m == 1 else m == 0
                            Text(label, Modifier.clip(RoundedCornerShape(14.dp)).background(if (sel) Color.White.copy(alpha = 0.9f) else Color.Transparent)
                                .clickable { both = m == 2; faceMode = m == 1; pose.value = null; face.value = null; expressions.reset() }.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = if (sel) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                        IconButton({ front = !front }, Modifier.size(36.dp))  { Icon(androidx.compose.material.icons.Icons.Rounded.Cameraswitch, if (front) "Use the back camera" else "Use the front camera", tint = Color.White) }
                    }
                    val pop = last?.takeIf { now - it.second < 1_200 }
                    val scale by animateFloatAsState(if (pop != null) 1f else 0.6f, spring(0.45f, 300f), label = "pop")
                    pop?.let { (g, _) ->
                        Column(Modifier.align(Alignment.Center).graphicsLayer { scaleX = scale; scaleY = scale }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(g.label, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
                            AirActions.CHOICES.firstOrNull { it.first == chosen[g.kind] }?.second?.takeIf { chosen[g.kind] != "none" }?.let {
                                Text(if (acting) "→ $it" else "would: $it (watching only)", color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp)
                            }
                        }
                    }
                    Text(if (faceMode) (if (seenFace == null) "Look at the camera" else "Tracking your face") else if (hand == null) "Show the camera your hand" else hand?.sign?.takeIf { it != "None" }?.let { AirGestures.signLabel(it) } ?: "Tracking your hand",
                        Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White)
                }
                }, { restMod ->
                Column(restMod.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (faceMode || both) {
                    // Live levels against your own resting face, so you can see what the camera reads as you move.
                    Text("Your expressions, live", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    FaceExpressions.LABELS.forEach { (kind, label) ->
                        val level = levels[kind] ?: 0f
                        val on = FaceExpressions.THRESHOLDS.getValue(kind).first
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.fillMaxWidth(0.34f), style = MaterialTheme.typography.labelLarge, fontWeight = if (level >= on) FontWeight.Bold else null)
                            LinearProgressIndicator({ level }, Modifier.weight(1f).padding(start = 8.dp),
                                color = if (level >= on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        }
                    }
                    Text("Each bar is measured against your face at rest, which it learns in the first seconds; it counts once a bar passes about halfway.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!faceMode && echo != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { learning = !learning; learnPrefs.edit().putBoolean("echo_learns", learning).apply() }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Echo learns from this", fontWeight = FontWeight.SemiBold)
                        Text(if (learning) "Echo's sonar listens too; each gesture the camera sees teaches it, so gestures work later with the camera off. $newCount new this visit."
                            else "Off: only the camera is used.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(learning, { learning = it; learnPrefs.edit().putBoolean("echo_learns", it).apply() })
                }
                if (!faceMode) app.tools.firstOrNull { it.id == "echo-teach" }?.let { teach ->
                    androidx.compose.material3.OutlinedButton({ app.shell.open(teach) }, Modifier.fillMaxWidth()) { Text("Teach Echo these gestures, to use them with the camera off") }
                }
                GestureMappings(if (both) HAND_GROUPS + ("Face expressions" to FaceExpressions.ALL) else if (faceMode) listOf("Expressions" to FaceExpressions.ALL) else HAND_GROUPS, chosen) { kind, next ->
                    chosen[kind] = next; actionsPrefs(context).edit().putString(kind, next).apply()
                }
                }
                })
            }
        }
        RingLight(ring)
        }
    }

    companion object {
        /** The hand's bones, as pairs of MediaPipe landmark numbers. */
        val BONES = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12, 9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 0 to 17, 17 to 18, 18 to 19, 19 to 20)
    }
}

/**
 * Recording for training your own model: a switch, how much is kept, and Export to send it as one zip. Only hand
 * points, the pinch, the watch's motion and what you did are kept; never pictures.
 */
@Composable
private fun RecordForTraining() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(AirBridge.recordOn(context)) }
    val rec = remember { AirBridge.recorder(context) }
    var size by remember { mutableStateOf(rec.bytes()) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Record for training", fontWeight = FontWeight.SemiBold)
                Text("While Air mode runs, keep your hand points, pinches, watch motion and what you did (no pictures), to train a model made for you. Stays on the phone until you export it.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(on, { on = it; AirBridge.setRecord(context, it) })
        }
        if (size > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("%.1f MB recorded, %d sessions".format(size / 1e6, rec.sessions().size), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            androidx.compose.material3.FilledTonalButton({
                val out = java.io.File(context.cacheDir, "senses").apply { mkdirs() }.let { java.io.File(it, "ultimate-senses-${System.currentTimeMillis()}.zip") }
                rec.export(out)?.let { f ->
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), "Send recordings").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text("Export") }
            androidx.compose.material3.TextButton({ rec.deleteAll(); size = 0 }) { Text("Delete") }
        }
    }
}

/** Two parts stacked (phones) or side by side (tablets, landscape): the camera first, the controls second. */
@Composable
internal fun ColumnScope.SplitIfWide(wide: Boolean, camHeight: androidx.compose.ui.unit.Dp, first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (wide) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        first(Modifier.weight(1.2f).fillMaxHeight()); second(Modifier.weight(1f).fillMaxHeight())
    } else { first(Modifier.fillMaxWidth().height(camHeight)); second(Modifier.weight(1f)) }
}

/** The hand gestures in groups, so the list reads at a glance: moves, hand shapes that are media keys, and the rest. */
private val HAND_GROUPS: List<Pair<String, List<Pair<String, String>>>> = run {
    val all = AirGestures.ALL.toMap()
    fun g(vararg k: String) = k.mapNotNull { id -> all[id]?.let { id to it } }
    listOf(
        "Navigation · swipes and moves" to g("swipe_left", "swipe_right", "swipe_up", "swipe_down", "push", "pull"),
        "Media · thumbs and palm" to g("thumb_up", "thumb_down", "open_palm", "hold"),
        "System · pinch, fist and signs" to g("pinch", "fist", "victory", "pointing_up", "i_love_you"),
        "Finger shapes" to g("middle_finger", "rock_on", "call_me", "three", "four"),
    )
}

/**
 * What each gesture does, as tidy rows in collapsible groups: the gesture on the left, its action on the right; tap a
 * row to pick a different action from a menu.
 */
@Composable
private fun GestureMappings(groups: List<Pair<String, List<Pair<String, String>>>>, chosen: Map<String, String>, onChange: (String, String) -> Unit) {
    val open = remember { mutableStateMapOf<String, Boolean>() }
    groups.forEach { (title, items) ->
        val isOpen = open[title] ?: (groups.size == 1)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow)) {
            Row(Modifier.fillMaxWidth().clickable { open[title] = !isOpen }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("${items.count { (chosen[it.first] ?: "none") != "none" }} of ${items.size} set", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(if (isOpen) androidx.compose.material.icons.Icons.Rounded.ExpandLess else androidx.compose.material.icons.Icons.Rounded.ExpandMore, null)
            }
            if (isOpen) items.forEach { (kind, label) ->
                var menu by remember { mutableStateOf(false) }
                val act = chosen[kind] ?: "none"
                Box {
                    Row(Modifier.fillMaxWidth().clickable { menu = true }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        Text(AirActions.CHOICES.firstOrNull { it.first == act }?.second ?: "Nothing", style = MaterialTheme.typography.labelLarge,
                            color = if (act == "none") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                    }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        AirActions.CHOICES.forEach { (id, name) -> androidx.compose.material3.DropdownMenuItem({ Text(name + if (id == act) "  ✓" else "") }, { menu = false; onChange(kind, id) }) }
                    }
                }
            }
        }
    }
}

/** A camera analysed by MediaPipe's gesture recognizer on its own thread; hand poses go to [out]. */
@Composable
internal fun GestureCamera(front: Boolean, out: MutableStateFlow<HandPose?>) {
    val context = LocalContext.current
    var problem by remember { mutableStateOf<String?>(null) }
    val recognizer = remember {
        runCatching {
            GestureRecognizer.createFromOptions(context, GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM).setNumHands(1)
                .setResultListener { result, _ ->
                    val lm = result.landmarks().firstOrNull()
                    if (lm == null || lm.size < 21) { out.value = null; return@setResultListener }
                    val top = result.gestures().firstOrNull()?.firstOrNull()
                    out.value = HandPose(lm.map { it.x() to it.y() }, top?.categoryName(), top?.score() ?: 0f, System.currentTimeMillis())
                }
                .setErrorListener { e -> out.value = null; problem = e.message }.build())
        }.onFailure { e ->
            // Show the cause underneath wrappers like ExceptionInInitializerError, so a report says what really failed.
            val root = generateSequence(e) { it.cause }.last()
            problem = "${root.javaClass.simpleName}: ${root.message ?: e.message ?: ""}".trim().trimEnd(':')
        }.getOrNull()
    }
    DisposableEffect(Unit) { onDispose { runCatching { recognizer?.close() }; out.value = null } }
    AnalysedCamera(front) { bmp, t -> recognizer?.recognizeAsync(BitmapImageBuilder(bmp).build(), t) }
    // The camera shows even when the gesture model can't start, and the reason is on screen, so it can be reported.
    problem?.let { Text("Gesture tracking couldn't start: $it", Modifier.padding(16.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(10.dp), color = Color(0xFFFFC857)) }
}

/** A camera analysed by MediaPipe's face landmarker (with blendshapes) on its own thread; faces go to [out]. */
@Composable
internal fun FaceCamera(front: Boolean, out: MutableStateFlow<AirTool.FacePose?>) {
    val context = LocalContext.current
    var problem by remember { mutableStateOf<String?>(null) }
    val tongue = remember { app.ultimate.air.TongueDetector() }
    val landmarker = remember {
        runCatching {
            FaceLandmarker.createFromOptions(context, FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM).setNumFaces(1).setOutputFaceBlendshapes(true)
                .setResultListener { result, image ->
                    val lm = result.faceLandmarks().firstOrNull()
                    if (lm == null) { out.value = null; return@setResultListener }
                    var scores = result.faceBlendshapes().orElse(null)?.firstOrNull()?.associate { it.categoryName() to it.score() }.orEmpty()
                    // The tracker has no tongue, so look at the picture for one.
                    runCatching {
                        val bmp = com.google.mediapipe.framework.image.BitmapExtractor.extract(image)
                        val level = tongue.feed(lm.map { it.x() to it.y() }) { x, y -> bmp.getPixel((x * bmp.width).toInt().coerceIn(0, bmp.width - 1), (y * bmp.height).toInt().coerceIn(0, bmp.height - 1)) }
                        scores = scores + ("tongueOut" to level)
                    }
                    out.value = AirTool.FacePose(lm.map { it.x() to it.y() }, scores, System.currentTimeMillis())
                }
                .setErrorListener { e -> out.value = null; problem = e.message }.build())
        }.onFailure { e ->
            val root = generateSequence(e) { it.cause }.last()
            problem = "${root.javaClass.simpleName}: ${root.message ?: e.message ?: ""}".trim().trimEnd(':')
        }.getOrNull()
    }
    DisposableEffect(Unit) { onDispose { runCatching { landmarker?.close() }; out.value = null } }
    AnalysedCamera(front) { bmp, t -> landmarker?.detectAsync(BitmapImageBuilder(bmp).build(), t) }
    problem?.let { Text("Face tracking couldn't start: $it", Modifier.padding(16.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(10.dp), color = Color(0xFFFFC857)) }
}

/** A camera preview whose frames, upright, go to [analyse] on a background thread; the newest frame wins. */
@Composable
internal fun AnalysedCamera(front: Boolean, analyse: (Bitmap, Long) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    AndroidView({ ctx ->
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
                analysis.setAnalyzer(executor) { proxy ->
                    runCatching {
                        val rot = proxy.imageInfo.rotationDegrees
                        val bmp = proxy.toBitmap().let { b -> if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true) }
                        if (CameraLight.tick++ % 15 == 0) CameraLight.check(bmp)
                        analyse(bmp, System.currentTimeMillis())
                    }
                    proxy.close()
                }
                runCatching { provider.unbindAll(); provider.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
            }, ContextCompat.getMainExecutor(ctx))
        }
    }, Modifier.fillMaxSize())
}


/** Air mode, step by step: turn on its accessibility service once, practise once, then start or stop it here. */
@Composable
private fun AirModeCard(running: Boolean, onStart: () -> Unit, onPractice: () -> Unit, onStop: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(AirBridge.accessibilityOn(context)) }
    var shortcuts by remember { mutableStateOf(AirBridge.shortcutsOn(context)) }
    // Coming back from Settings: check again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = AirBridge.accessibilityOn(context) }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (running) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Air mode: control any app", fontWeight = FontWeight.SemiBold)
        Text("☝ Point to move the ring\n🤏 Pinch and let go to tap\n🤏↕ Pinch and move to scroll\n🤏⏳ Hold the pinch for a long press\n⌚ Wearing your watch? It feels each pinch, so clicks land even from across the room.", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { shortcuts = !shortcuts; AirBridge.setShortcuts(context, shortcuts) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Hand-shape shortcuts", fontWeight = FontWeight.Medium)
                Text("Hold still for a second while the ring fills: ✋ open palm Back · ✊ fist Home · ✌ peace sign recent apps. Off, nothing happens by accident.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(shortcuts, { shortcuts = it; AirBridge.setShortcuts(context, it) })
        }
        when {
            running -> {
                Text("Air mode is on. It stays on in other apps until you stop it, here or from its notification.", style = MaterialTheme.typography.bodySmall)
                Button(onStop) { Text("Stop Air mode") }
            }
            !allowed -> {
                Text("Once: in Settings → Accessibility, turn on \"Ultimate Air mode\". It's what lets Ultimate tap and scroll for your hand; it reads nothing on screen.", style = MaterialTheme.typography.bodySmall)
                Button({ runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context) }) { Text("Open Accessibility settings") }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onStart) { Text(if (AirBridge.practiced(context)) "Start Air mode" else "Learn and start") }
                if (AirBridge.practiced(context)) androidx.compose.material3.OutlinedButton(onPractice) { Text("Practise again") }
            }
        }
    }
}

/**
 * A one-minute practice before Air mode's first start, with the real pointer: find your hand, point at a circle, pinch
 * three circles, then pinch and drag a dot along a track. Each step says exactly what to do and moves on by itself.
 */
@Composable
private fun AirPractice(pose: MutableStateFlow<HandPose?>, onDone: () -> Unit, onCancel: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var step by remember { mutableIntStateOf(0) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var cursor by remember { mutableStateOf<Offset?>(null) }
    var pinched by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(Offset(0.5f, 0.4f)) }
    var tapped by remember { mutableIntStateOf(0) }
    var knob by remember { mutableFloatStateOf(0.15f) }
    var flash by remember { mutableStateOf(false) }
    val spots = remember { listOf(Offset(0.25f, 0.3f), Offset(0.75f, 0.35f), Offset(0.5f, 0.65f), Offset(0.3f, 0.7f)) }
    val steps = listOf(
        "Raise one hand, palm toward the screen, so the camera sees it.",
        "Point with your index finger. Move the ring onto the circle and stay there.",
        "Pinch: touch thumb and index finger together, then let go. That's a tap. Tap the circle.",
        "Pinch on the dot, keep pinching, and move your hand right. Let go at the end. That's how you scroll.",
    )
    LaunchedEffect(box) {
        if (box.width == 0) return@LaunchedEffect
        val w = box.width.toFloat(); val h = box.height.toFloat()
        val pointer = app.ultimate.air.AirPointer(w, h)
        var seenAt = 0L; var hoverAt = 0L; var dragging = false
        fun near(o: Offset, x: Float, y: Float, r: Float) = kotlin.math.hypot(o.x * w - x, o.y * h - y) < r
        pose.collect { p ->
            if (p == null || p.points.size < 21) { pointer.lost(); cursor = null; pinched = false; seenAt = 0; dragging = false; return@collect }
            val now = p.at; if (seenAt == 0L) seenAt = now
            val pts = p.points
            val size = kotlin.math.hypot(pts[0].first - pts[9].first, pts[0].second - pts[9].second).coerceAtLeast(1e-3f)
            val pinch = kotlin.math.hypot(pts[4].first - pts[8].first, pts[4].second - pts[8].second) / size
            val action = pointer.feed(1f - pts[8].first, pts[8].second, pinch, now)
            cursor = Offset(pointer.x, pointer.y); pinched = pointer.pinched
            val r = 0.09f * minOf(w, h) + 24f
            fun advance() { haptics.performHapticFeedback(HapticFeedbackType.LongPress); flash = true; step++ }
            when (step) {
                0 -> if (now - seenAt > 800) advance()
                1 -> if (near(target, pointer.x, pointer.y, r)) { if (hoverAt == 0L) hoverAt = now; if (now - hoverAt > 700) { target = spots[0]; advance() } } else hoverAt = 0
                2 -> if (action is app.ultimate.air.AirPointer.Action.Tap && near(target, action.x, action.y, r * 1.3f)) {
                    tapped++; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (tapped >= 3) advance() else target = spots[tapped]
                }
                3 -> {
                    val trackY = 0.55f * h
                    if (pointer.pinched && !dragging && kotlin.math.hypot(knob * w - pointer.x, trackY - pointer.y) < r * 1.4f) dragging = true
                    if (dragging) knob = (pointer.x / w).coerceIn(0.1f, 0.9f)
                    if (!pointer.pinched && dragging) { dragging = false; if (knob > 0.8f) advance() else knob = 0.15f }
                }
            }
        }
    }
    LaunchedEffect(flash) { if (flash) { kotlinx.coroutines.delay(500); flash = false } }
    Text(if (step < steps.size) "Practice · step ${step + 1} of ${steps.size}" else "You're ready", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Text(if (step < steps.size) steps[step] + (if (step == 2) "  ($tapped of 3)" else "") else
        "That's all of it: point, pinch to tap, pinch and move to scroll. A tip follows the cursor at first. Stop any time from the notification.",
        style = MaterialTheme.typography.titleMedium)
    if (step < steps.size) Box(Modifier.fillMaxWidth().height(440.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).onSizeChanged { box = it }) {
        GestureCamera(true, pose)
        val accent = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = if (flash) 0.25f else 0.45f))
            val r = 0.09f * size.minDimension
            when (step) {
                1, 2 -> drawCircle(if (flash) Color(0xFF7CFFB2) else accent, r, Offset(target.x * size.width, target.y * size.height), style = androidx.compose.ui.graphics.drawscope.Stroke(6f))
                3 -> {
                    val y = 0.55f * size.height
                    drawLine(Color.White.copy(alpha = 0.5f), Offset(0.1f * size.width, y), Offset(0.9f * size.width, y), 10f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawCircle(Color(0xFF7CFFB2), 18f, Offset(0.9f * size.width, y))
                    drawCircle(accent, r * 0.6f, Offset(knob * size.width, y))
                }
            }
            // The hand, faintly, so you can see the ring rides on your index fingertip.
            pose.value?.takeIf { System.currentTimeMillis() - it.at < 400 }?.let { h ->
                fun o(p: Pair<Float, Float>) = Offset((1 - p.first) * size.width, p.second * size.height)
                AirTool.BONES.forEach { (a, b) -> drawLine(Color.White.copy(alpha = 0.35f), o(h.points[a]), o(h.points[b]), strokeWidth = 4f) }
                drawCircle(Color(0xFFFF8A5C).copy(alpha = 0.6f), 10f, o(h.points[8]))
            }
            cursor?.let { c ->
                if (pinched) drawCircle(Color(0xCC7FD3FF), 36f, c)
                drawCircle(Color.White, 36f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(6f))
            }
        }
        if (cursor == null) Text("No hand yet", Modifier.align(Alignment.BottomCenter).padding(12.dp), color = Color.White)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (step >= steps.size) Button(onDone) { Text("Start Air mode") }
        androidx.compose.material3.TextButton(if (step >= steps.size) onCancel else onDone) { Text(if (step >= steps.size) "Not now" else "Skip practice") }
    }
}
