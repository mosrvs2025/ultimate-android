package app.ultimate.strings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.air.HAND_BONES
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.orb.Fresh
import app.ultimate.plate.Hue
import app.ultimate.vision.HandModel
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow

/** Instruments in the air: draw a shape with your hand, and it is one. */
class StringsTool : Tool {
    override val id = "air-strings"
    override val title = "Air Band"
    override val tagline = "Draw instruments in the air and play them"
    override val icon = Icons.Rounded.Waves
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Pinch, draw, play")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = StringsApp(onExit)
}

/** Both hands in one picture, mirrored as you see yourself, and how wide the picture is for its height. */
internal class HandsSeen(val hands: List<List<Spot>>, val wide: Float, val at: Long)

/** What the screen shows and what its buttons do. */
internal class StageState(val harp: AirHarp, val scene: StringScene, val frame: Long, val seen: List<List<Spot>>, val wide: Float, val count: Int, val played: Int, val notes: Notes, val sound: Sound, val may: Boolean, val wrong: String?, val front: Boolean, val draws: Boolean, val loop: Looper.State, val turn: Float, val press: Float, val demo: Shape?, val demoAt: Float, val ink: List<Spot>)
internal class StageDo(val exit: () -> Unit = {}, val notes: (Notes) -> Unit = {}, val sound: (Sound) -> Unit = {}, val kit: (Int) -> Unit = {}, val undo: () -> Unit = {}, val clear: () -> Unit = {}, val flip: () -> Unit = {}, val allow: () -> Unit = {}, val finger: (Boolean) -> Unit = {}, val loop: () -> Unit = {}, val show: (Shape) -> Unit = {},
    /** A finger on the glass: down, on its way, and up. */ val down: (Spot, Long) -> Unit = { _, _ -> }, val move: (Spot, Spot, Long, Long) -> Unit = { _, _, _, _ -> }, val up: () -> Unit = {})

/** The loop's button in the air: hold a finger in it for a moment. */
internal object LoopRing { const val R = 0.06f; const val HOLD = 0.55f; val at = Spot(0.02f + R, 0.025f + R) }

@Composable internal fun StringsApp(onExit: () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; BackHandler(onBack = onExit); val p = remember { c.getSharedPreferences("strings", Context.MODE_PRIVATE) }
    val harp = remember { AirHarp(Notes.entries.firstOrNull { it.name == p.getString("notes", null) } ?: Notes.Fits).apply { p.getString("stage", null)?.let { restore(it) } } }; val scene = remember { StringScene() }; val out = remember { PluckOut() }; val loop = out.box.loop
    var notes by remember { mutableStateOf(harp.notes) }; var sound by remember { mutableStateOf(Sound.entries.firstOrNull { it.name == p.getString("sound", null) } ?: Sound.Harp) }
    var may by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }; var front by remember { mutableStateOf(true) }; var wrong by remember { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it; if (!it) wrong = "Without the camera you can draw and play with a finger on the screen." }
    var wide by remember { mutableFloatStateOf(0.75f) }; var seen by remember { mutableStateOf(emptyList<List<Spot>>()) }; var frame by remember { mutableLongStateOf(0L) }; var count by remember { mutableIntStateOf(harp.count) }; var played by remember { mutableIntStateOf(p.getInt("played", 0)) }
    var draws by remember { mutableStateOf(harp.count == 0) }; var press by remember { mutableFloatStateOf(0f) }; var demo by remember { mutableStateOf<Shape?>(null) }; var demoAt by remember { mutableFloatStateOf(0f) }; val ink = remember { mutableStateListOf<Spot>() }; var kept by remember { mutableIntStateOf(harp.changes) }; var sang by remember { mutableStateOf(emptySet<Int>()) }; val finger = remember { arrayOfNulls<Sung>(1) }
    fun show(x: Pluck) { harp.strings.firstOrNull { it.id == x.id }?.let { scene.struck(x, it) }; harp.things.firstOrNull { it.id == x.id }?.let { t -> if (x.part < maxOf(1, t.hz.size)) scene.struck(x, t) } }
    fun sound(all: List<Pluck>) { for (x in all) { out.pluck(x, wide, sound); show(x); if (!x.soft) { if (played < 12) { played++; p.edit().putInt("played", played).apply() }; Fresh.did(c, "strings"); if (x.shape != Shape.Line) Fresh.did(c, "band") } }
        harp.strings.forEach { out.box.bend(it.id, it.hz) }; count = harp.count; if (kept != harp.changes) { kept = harp.changes; p.edit().putString("stage", harp.store()).apply() } }
    fun sing(all: List<Sung>) { for (s in all) { out.sing(s.id, s.hz, s.level, s.at.x / wide); scene.sung(s); Fresh.did(c, "band") }; val now = all.map { it.id }.toSet(); for (id in sang - now) out.sing(id, 220f, 0f, 0.5f); sang = now }
    fun pressLoop() { out.box.press(); out.wakeUp(); if (loop.state == Looper.State.Round) Fresh.did(c, "loop") }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { may = ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; out.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { out.box.hush(); out.stop(); harp.away(); sound(emptyList()); seen = emptyList() }
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { out.stop(); view.keepScreenOn = false } }
    LaunchedEffect(Unit) { var before = 0L; var idle = 0f; var inside = 0f; while (true) { val t = withFrameNanos { it }; val dt = if (before == 0L) 0.016f else ((t - before) / 1e9f).coerceIn(0.001f, 0.05f); scene.advance(dt); before = t; frame = t
        while (true) show(loop.played.poll() ?: break)
        // A finger that rests in the ring presses it once, and has to leave before it can press again.
        val ring = LoopRing.at; if (count > 0 && harp.pointers.any { it.to(ring) < LoopRing.R }) { val was = inside; inside += dt; if (was < LoopRing.HOLD && inside >= LoopRing.HOLD) { pressLoop(); view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } } else inside = 0f; press = (inside / LoopRing.HOLD).coerceAtMost(1f)
        // With nothing there yet, it shows how to draw one shape after the other.
        if (demo != null) { demoAt += dt / 1.9f; if (demoAt > 1.5f) { demo = null; idle = 0f } } else if (count == 0 && ink.isEmpty() && harp.pens.isEmpty() && harp.strings.isEmpty()) { idle += dt; if (idle > 1.1f) { demo = Shape.entries[((p.getInt("demo", -1) + 1) % Shape.entries.size).also { n -> p.edit().putInt("demo", n).apply() }]; demoAt = 0f } } else idle = 0f
        if (demo != null && (ink.isNotEmpty() || harp.pens.any { Sketch.length(it) > 0.05f } || harp.strings.any { it.making })) demo = null } }
    val state = StageState(harp, scene, frame, seen, wide, count, played, notes, sound, may, wrong, front, draws, loop.state, loop.turn, press, demo, demoAt, ink)
    val act = StageDo(onExit, { notes = it; harp.notes = it; p.edit().putString("notes", it.name).apply() }, { sound = it; p.edit().putString("sound", it.name).apply() },
        { k -> when (k) { 0 -> harp.ready(wide); 1 -> harp.drums(wide); else -> harp.band(wide) }; draws = false; demo = null; sound(emptyList()) }, { harp.undo(); sound(emptyList()) }, { harp.clear(); out.box.hush(); draws = true; sound(emptyList()) }, { front = !front; harp.away(); seen = emptyList() }, { ask.launch(Manifest.permission.CAMERA) }, { draws = it }, { pressLoop() }, { demo = it; demoAt = 0f },
        { s, at -> ink.clear(); if (draws) ink += s else { sound(harp.tap(s, at)); finger[0] = harp.sing(s); sing(listOfNotNull(finger[0])) } },
        { a, b, ms, at -> if (draws) { if (ink.size < 900) ink += b } else { sound(harp.touch(a, b, ms, at)); finger[0] = harp.sing(b); sing(listOfNotNull(finger[0])) } },
        { if (draws && ink.isNotEmpty()) { sound(listOfNotNull(harp.draw(ink.toList()))); ink.clear() } else { finger[0] = null; sing(emptyList()) } })
    // A finger that rests on a singing line sends nothing, and still has to be heard.
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(90); finger[0]?.let { sing(listOf(it)) } } }
    StringsFace(state, act) { if (may) key(front, LocalConfiguration.current.orientation) { TwoHands(front, { wrong = it }) { h -> wide = h.wide; harp.wide = h.wide; seen = h.hands; sound(harp.feed(h.hands, h.at)); if (finger[0] == null) sing(harp.singing) } } }
}

private fun loopWord(s: Looper.State) = when (s) { Looper.State.Off -> "Loop"; Looper.State.Waiting -> "Never mind"; Looper.State.Taking -> "Close the loop"; Looper.State.Round -> "Stop the loop" }

private fun hint(s: StageState): String? { val h = s.harp; val pen = h.pens.maxByOrNull { it.size } ?: s.ink
    return when {
        h.strings.any { it.making } -> "Pull apart. Longer is lower. Let go when you like the note."
        pen.size > 6 -> Sketch.read(pen)?.shape?.let { "${it.label}. Let go when it's done." } ?: "Keep drawing."
        s.demo != null -> s.demo.hint
        s.loop == Looper.State.Waiting -> "Play something. The loop starts with your first note."
        s.loop == Looper.State.Taking -> "Close the loop when you come back to the start."
        s.loop == Looper.State.Round && s.played < 12 -> "Round it goes. Play on top and that stays in too."
        h.full -> "That's all that fits. Pinch one and drag it out of the picture to make room."
        s.count == 0 && !s.may -> "Draw a shape with your finger."
        s.count == 0 && s.seen.isEmpty() -> "Lean the phone on something and hold up a hand."
        s.count == 0 -> "Pinch thumb and finger, and draw a shape in the air."
        !s.may && s.draws -> "Draw another, or switch to Finger plays."
        !s.may -> if (s.played < 12) "Tap or stroke. Fast is loud." else null
        s.played < 4 -> "Open your hand and flick a finger through it."
        s.count < 3 && s.played < 12 -> "Pinch in an empty spot and draw another."
        s.played < 12 -> "Pinch one to move it, with both hands to make it bigger. Drag it out and it's gone."
        else -> null } }

@Composable internal fun StringsFace(s: StageState, act: StageDo, camera: @Composable () -> Unit) { val harp = s.harp; val wide = s.wide
    val dim = Color(0xFFB6BFD6); val aside = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }; val doing by rememberUpdatedState(act); val ratio by rememberUpdatedState(wide)
    val stage: @Composable (Modifier) -> Unit = { m -> Box(m, Alignment.Center) { Box(Modifier.aspectRatio(wide, matchHeightConstraintsFirst = aside).clip(RoundedCornerShape(22.dp)).background(Color(0xFF0B0F1C))) { camera(); if (s.may) Box(Modifier.fillMaxSize().background(Color(0x4D05070E)))
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Your instruments, ${s.count}. ${if (s.draws) "Draw a shape to make one" else "Tap or stroke to play"}" }.pointerInput(Unit) { fun spot(o: Offset) = Spot(o.x / size.width * ratio, o.y / size.height)
            awaitEachGesture { val d = awaitFirstDown(); var was = d.position; var at = d.uptimeMillis; d.consume(); doing.down(spot(was), System.currentTimeMillis()); while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; if (e.position != was) { doing.move(spot(was), spot(e.position), (e.uptimeMillis - at).coerceAtLeast(1), System.currentTimeMillis()); was = e.position; at = e.uptimeMillis }; e.consume(); if (!e.pressed) break }; doing.up() } }) {
            @Suppress("UNUSED_EXPRESSION") s.frame; val u = density; fun at(p: Spot) = Offset(p.x / wide * size.width, p.y * size.height)
            val pen = android.graphics.Paint(1).apply { color = android.graphics.Color.WHITE; textSize = 13 * u * fontScale; textAlign = android.graphics.Paint.Align.CENTER; setShadowLayer(5 * u, 0f, 0f, android.graphics.Color.BLACK) }; fun say(t: String, o: Offset, edge: Float = 30f) = drawContext.canvas.nativeCanvas.drawText(t, o.x.coerceIn(edge * u, size.width - edge * u), o.y.coerceIn(16 * u, size.height - 6 * u), pen)
            for (h in s.seen) { for ((a, b) in HAND_BONES) drawLine(Color.White.copy(alpha = 0.28f), at(h[a]), at(h[b]), 2 * u, StrokeCap.Round); for (i in intArrayOf(4, 8, 12, 16, 20)) drawCircle(Color.White.copy(alpha = 0.7f), 3 * u, at(h[i])) }
            with(s.scene) { things(harp.things, harp.singing, u, ::at); draw(harp.strings, u, ::at)
                s.demo?.let { d -> val all = Sketch.example(d, Spot(wide / 2, 0.45f), minOf(wide, 1f) * 0.27f); val n = (all.size * s.demoAt.coerceAtMost(1f)).toInt(); val fade = ((1.5f - s.demoAt) / 0.3f).coerceIn(0f, 1f) * 0.75f; pen(all.take(maxOf(2, n)), u, fade, ::at); if (s.demoAt > 0.75f) say(d.label, at(Spot(wide / 2, 0.45f + minOf(wide, 1f) * 0.36f))) }
                // You see what it becomes before you let go.
                for (p in harp.pens + listOf(s.ink)) if (p.size > 1) { pen(p, u, 1f, ::at); Sketch.read(p)?.let { r -> say(r.shape.label, at(p.last()).let { Offset(it.x, it.y - 24 * u) }) } } }
            for ((q, holds) in harp.pinches) drawCircle(if (holds) Color.White else Color.White.copy(alpha = 0.6f), (if (holds) 13 else 17) * u, at(q), style = Stroke(2 * u))
            for (x in harp.strings) { val m = at(x.a.mix(x.b, 0.5f)); say(if (x.making && x.length < AirHarp.SHORT) "…" else Hue.note(x.hz), Offset(m.x, m.y - 12 * u)) }
            if (s.may && s.count > 0) { val o = at(LoopRing.at); val r = LoopRing.R * size.height; val col = when (s.loop) { Looper.State.Taking -> Color(0xFFFF6B7A); Looper.State.Off -> Color.White; else -> Color(0xFF7DF0D0) }; drawCircle(Color(0x8005070E), r, o); drawCircle(col.copy(alpha = 0.45f), r, o, style = Stroke(2 * u))
                val f = if (s.press > 0f) s.press else if (s.loop == Looper.State.Round) s.turn else 0f; if (f > 0f) drawArc(col, -90f, 360f * f, false, Offset(o.x - r, o.y - r), androidx.compose.ui.geometry.Size(2 * r, 2 * r), style = Stroke(5 * u, cap = StrokeCap.Round)); say(when (s.loop) { Looper.State.Off -> "Loop"; Looper.State.Waiting -> "Play"; Looper.State.Taking -> "Close"; Looper.State.Round -> "Stop" }, Offset(o.x, o.y + 5 * u), 0f) } }
        // The ring can be touched, too, and a screen reader finds it.
        if (s.may && s.count > 0) BoxWithConstraints(Modifier.fillMaxSize()) { val r = maxHeight * LoopRing.R; Box(Modifier.offset(maxHeight * LoopRing.at.x - r, maxHeight * LoopRing.at.y - r).size(r * 2).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = loopWord(s.loop)) { act.loop() }.semantics { contentDescription = loopWord(s.loop) }) }
        if (s.may) IconButton(act.flip, Modifier.align(Alignment.TopEnd).padding(4.dp)) { Icon(Icons.Rounded.Cameraswitch, if (s.front) "Use the back camera" else "Use the front camera", tint = Color.White) } } } }
    val row: @Composable (@Composable RowScope.() -> Unit) -> Unit = { x -> Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically, x) }
    val controls: @Composable (Modifier) -> Unit = { m -> Column(m, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Crossfade(s.wrong ?: hint(s), label = "hint") { Text(it ?: " ", Modifier.fillMaxWidth().heightIn(min = 44.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) }
        if (!s.may) { Button(act.allow, Modifier.fillMaxWidth()) { Text("Draw and play in the air") }; Text("Pictures are looked at on this phone and dropped. Nothing is recorded.", color = dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
        Row(Modifier.fillMaxWidth().widthIn(max = 480.dp), Arrangement.spacedBy(4.dp)) { Shape.entries.forEach { x -> Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Show how to draw it") { act.show(x) }.background(if (s.demo == x) Color(0x335AC8FF) else Color(0xFF121829)).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(30.dp, 22.dp)) { val e = Sketch.example(x, Spot(0.5f, 0.5f), 0.42f); val w = size.height * 1.15f; val way = androidx.compose.ui.graphics.Path(); e.forEachIndexed { i, q -> val o = Offset(size.width / 2 + (q.x - 0.5f) * w, size.height / 2 + (q.y - 0.5f) * w); if (i == 0) way.moveTo(o.x, o.y) else way.lineTo(o.x, o.y) }; drawPath(way, Color(0xFF8FE3FF), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            Text(x.label, color = Color.White, fontSize = 11.sp, maxLines = 1, softWrap = false) } } }
        row { if (s.count > 0 && !s.may) { OutlinedButton(act.loop) { Text(loopWord(s.loop), color = Color.White) } }
            FilterChip(s.draws, { act.finger(!s.draws) }, { Text(if (s.draws) "Finger draws" else "Finger plays", color = Color.White) }); if (harp.undoable) OutlinedButton(act.undo) { Text("Undo", color = Color.White) }; if (s.count > 0) OutlinedButton(act.clear) { Text("Clear", color = Color.White) } }
        row { listOf("Five strings", "Drum kit", "Band").forEachIndexed { i, t -> OutlinedButton({ act.kit(i) }) { Text(t, color = Color.White) } } }
        row { Sound.entries.forEach { x -> FilterChip(s.sound == x, { act.sound(x) }, { Text(x.label, color = Color.White) }) }; Text("·", color = dim); Notes.entries.forEach { n -> FilterChip(s.notes == n, { act.notes(n) }, { Text(n.label, color = Color.White) }) } } } }
    Column(Modifier.fillMaxSize().background(Color(0xFF05070E)).systemBarsPadding().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(act.exit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Text("Air Band", color = Color.White, fontSize = 21.sp) }
        if (aside) Row(Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { stage(Modifier.weight(1.7f).fillMaxHeight()); controls(Modifier.weight(1f).verticalScroll(rememberScrollState())) }
        else { stage(Modifier.weight(1f).fillMaxWidth()); controls(Modifier.fillMaxWidth().padding(vertical = 10.dp)) } }
}

/** The camera with two hands looked for in it. Each picture is dropped once the points are known. [onSeen] comes on the main thread. */
@Composable internal fun TwoHands(front: Boolean, onWrong: (String?) -> Unit, onSeen: (HandsSeen) -> Unit) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val tell by rememberUpdatedState(onSeen); val main = remember { ContextCompat.getMainExecutor(c) }; val work = remember { Executors.newSingleThreadExecutor() }
    val hands = remember { runCatching { HandLandmarker.createFromOptions(c, HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(HandModel.base(c)).setRunningMode(RunningMode.LIVE_STREAM).setNumHands(2).setMinHandDetectionConfidence(0.3f).setMinHandPresenceConfidence(0.3f).setMinTrackingConfidence(0.3f).setResultListener { r, image -> val w = image.width / image.height.toFloat()
        val all = r.landmarks().filter { it.size >= 21 }.map { l -> l.map { Spot((if (front) 1 - it.x() else it.x()) * w, it.y()) } }; val seen = HandsSeen(all, w, r.timestampMs()); main.execute { tell(seen) } }.build()) }.getOrNull() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }; LaunchedEffect(Unit) { onWrong(if (hands == null) "Finding hands didn't start on this phone. A finger on the screen still draws and plays." else null) }
    DisposableEffect(Unit) { onDispose { runCatching { provider?.unbindAll() }; work.execute { runCatching { hands?.close() } }; work.shutdown() } }
    AndroidView({ x -> PreviewView(x).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE; val f = ProcessCameraProvider.getInstance(x)
        f.addListener({ runCatching { val p = f.get(); provider = p; val preview = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }
            // A small picture is enough to find hands, and is there sooner: a late note is worse than a coarse one.
            @Suppress("DEPRECATION") val look = ImageAnalysis.Builder().setTargetResolution(if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) android.util.Size(640, 480) else android.util.Size(480, 640))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build(); var wall = 0L; var last = 0L
            look.setAnalyzer(work) { proxy -> runCatching { val taken = proxy.imageInfo.timestamp / 1_000_000; if (wall == 0L) wall = System.currentTimeMillis() - taken; val at = maxOf(taken + wall, last + 1); last = at
                val rot = proxy.imageInfo.rotationDegrees; val b = proxy.toBitmap().let { b -> if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true) }; hands?.detectAsync(BitmapImageBuilder(b).build(), at) }; proxy.close() }
            p.unbindAll(); p.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, look) }.onFailure { onWrong("The camera didn't start. Is another app using it?") } }, main) } }, Modifier.fillMaxSize())
}
