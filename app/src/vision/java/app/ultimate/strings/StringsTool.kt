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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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

/** An instrument in the air: pull strings of light between your hands and flick them. */
class StringsTool : Tool {
    override val id = "air-strings"
    override val title = "Air Strings"
    override val tagline = "Pull glowing strings between your hands and play them"
    override val icon = Icons.Rounded.Waves
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Pinch, pull, flick")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = StringsApp(onExit)
}

/** Both hands in one picture, mirrored as you see yourself, and how wide the picture is for its height. */
internal class HandsSeen(val hands: List<List<Spot>>, val wide: Float, val at: Long)

@Composable internal fun StringsApp(onExit: () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; BackHandler(onBack = onExit); val p = remember { c.getSharedPreferences("strings", Context.MODE_PRIVATE) }
    val harp = remember { AirHarp(Notes.entries.firstOrNull { it.name == p.getString("notes", null) } ?: Notes.Fits) }; val scene = remember { StringScene() }; val out = remember { PluckOut() }
    var notes by remember { mutableStateOf(harp.notes) }; var sound by remember { mutableStateOf(Sound.entries.firstOrNull { it.name == p.getString("sound", null) } ?: Sound.Harp) }
    var may by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }; var front by remember { mutableStateOf(true) }; var wrong by remember { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it; if (!it) wrong = "Without the camera you can still play with a finger on the screen." }
    var wide by remember { mutableFloatStateOf(0.75f) }; var seen by remember { mutableStateOf(emptyList<List<Spot>>()) }; var frame by remember { mutableLongStateOf(0L) }; var count by remember { mutableIntStateOf(0) }; var played by remember { mutableIntStateOf(p.getInt("played", 0)) }
    fun sound(all: List<Pluck>) { for (x in all) { out.pluck(x, wide, sound); harp.strings.firstOrNull { it.id == x.id }?.let { scene.struck(x, it) }; if (!x.soft) { if (played < 12) { played++; p.edit().putInt("played", played).apply() }; Fresh.did(c, "strings") } }
        harp.strings.forEach { out.box.bend(it.id, it.hz) }; count = harp.strings.count { !it.making } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { may = ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; out.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { out.stop(); harp.away(); seen = emptyList() }
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { out.stop(); view.keepScreenOn = false } }
    LaunchedEffect(Unit) { var before = 0L; while (true) { val t = withFrameNanos { it }; if (before != 0L) scene.advance(((t - before) / 1e9f).coerceIn(0.001f, 0.05f)); before = t; frame = t } }
    StringsFace(harp, scene, frame, seen, wide, count, played, notes, sound, may, wrong, front, onExit, { notes = it; harp.notes = it; p.edit().putString("notes", it.name).apply() }, { sound = it; p.edit().putString("sound", it.name).apply() },
        { harp.ready(wide); count = harp.strings.size }, { harp.undo(); count = harp.strings.size }, { harp.clear(); out.box.hush(); count = 0 }, { front = !front; harp.away(); seen = emptyList() }, { ask.launch(Manifest.permission.CAMERA) }, { a, b, ms, at -> sound(harp.touch(a, b, ms, at)) }) {
        if (may) key(front, LocalConfiguration.current.orientation) { TwoHands(front, { wrong = it }) { h -> wide = h.wide; seen = h.hands; sound(harp.feed(h.hands, h.at)) } } }
}

private fun hint(may: Boolean, count: Int, played: Int, hands: Int, making: Boolean) = when {
    making -> "Pull apart. Longer is lower. Let go when you like the note."
    count == 0 && !may -> "Tap Five strings and stroke across them with a finger."
    count == 0 && hands == 0 -> "Lean the phone on something and hold up both hands."
    count == 0 -> "Pinch with both hands close together, then pull them apart."
    !may -> if (played < 12) "Stroke fast for a loud note, gently for a soft one." else null
    played < 4 -> "Flick a finger through the string."
    played < 12 -> "Pinch an end to move it and change the note. Push the ends together and it's gone."
    else -> null }

@Composable internal fun StringsFace(harp: AirHarp, scene: StringScene, frame: Long, seen: List<List<Spot>>, wide: Float, count: Int, played: Int, notes: Notes, sound: Sound, may: Boolean, wrong: String?, front: Boolean, onExit: () -> Unit, onNotes: (Notes) -> Unit, onSound: (Sound) -> Unit,
    onReady: () -> Unit, onUndo: () -> Unit, onClear: () -> Unit, onFlip: () -> Unit, onAllow: () -> Unit, onTouch: (Spot, Spot, Long, Long) -> Unit, camera: @Composable () -> Unit) {
    val dim = Color(0xFFB6BFD6); val aside = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }; val touch by rememberUpdatedState(onTouch); val ratio by rememberUpdatedState(wide)
    val stage: @Composable (Modifier) -> Unit = { m -> Box(m, Alignment.Center) { Box(Modifier.aspectRatio(wide, matchHeightConstraintsFirst = aside).clip(RoundedCornerShape(22.dp)).background(Color(0xFF0B0F1C))) { camera(); if (may) Box(Modifier.fillMaxSize().background(Color(0x4D05070E)))
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Your strings, $count. Stroke across them to play" }.pointerInput(Unit) { fun spot(o: Offset) = Spot(o.x / size.width * ratio, o.y / size.height)
            awaitEachGesture { val d = awaitFirstDown(); var was = d.position; var at = d.uptimeMillis; d.consume(); while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; if (e.position != was) { touch(spot(was), spot(e.position), (e.uptimeMillis - at).coerceAtLeast(1), System.currentTimeMillis()); was = e.position; at = e.uptimeMillis }; e.consume(); if (!e.pressed) break } } }) {
            @Suppress("UNUSED_EXPRESSION") frame; val u = density; fun at(s: Spot) = Offset(s.x / wide * size.width, s.y * size.height)
            for (h in seen) { for ((a, b) in HAND_BONES) drawLine(Color.White.copy(alpha = 0.28f), at(h[a]), at(h[b]), 2 * u, StrokeCap.Round); for (i in intArrayOf(4, 8, 12, 16, 20)) drawCircle(Color.White.copy(alpha = 0.7f), 3 * u, at(h[i])) }
            with(scene) { draw(harp.strings, u, ::at) }
            for ((s, holds) in harp.pinches) drawCircle(if (holds) Color.White else Color.White.copy(alpha = 0.6f), (if (holds) 13 else 17) * u, at(s), style = Stroke(2 * u))
            val pen = android.graphics.Paint(1).apply { color = android.graphics.Color.WHITE; textSize = 13 * u * fontScale; textAlign = android.graphics.Paint.Align.CENTER; setShadowLayer(5 * u, 0f, 0f, android.graphics.Color.BLACK) }
            for (s in harp.strings) { val m = at(s.a.mix(s.b, 0.5f)); drawContext.canvas.nativeCanvas.drawText(if (s.making && s.length < AirHarp.SHORT) "…" else Hue.note(s.hz), m.x, m.y - 12 * u, pen) } }
        if (may) IconButton(onFlip, Modifier.align(Alignment.TopEnd).padding(4.dp)) { Icon(Icons.Rounded.Cameraswitch, if (front) "Use the back camera" else "Use the front camera", tint = Color.White) } } } }
    val controls: @Composable (Modifier) -> Unit = { m -> Column(m, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Crossfade(wrong ?: hint(may, count, played, seen.size, harp.strings.any { it.making }), label = "hint") { Text(it ?: " ", Modifier.fillMaxWidth().heightIn(min = 48.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) }
        if (!may) { Button(onAllow, Modifier.fillMaxWidth()) { Text("Play in the air with the camera") }; Text("Pictures are looked at on this phone and dropped. Nothing is recorded.", color = dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Sound.entries.forEach { s -> FilterChip(sound == s, { onSound(s) }, { Text(s.label, color = Color.White) }) } }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Notes.entries.forEach { n -> FilterChip(notes == n, { onNotes(n) }, { Text(n.label, color = Color.White) }) } }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { OutlinedButton(onReady) { Text("Five strings", color = Color.White) }; if (count > 0) { OutlinedButton(onUndo) { Text("Undo", color = Color.White) }; OutlinedButton(onClear) { Text("Clear", color = Color.White) } } } } }
    Column(Modifier.fillMaxSize().background(Color(0xFF05070E)).systemBarsPadding().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Text("Air Strings", color = Color.White, fontSize = 21.sp) }
        if (aside) Row(Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { stage(Modifier.weight(1.7f).fillMaxHeight()); controls(Modifier.weight(1f)) }
        else { stage(Modifier.weight(1f).fillMaxWidth()); controls(Modifier.fillMaxWidth().padding(vertical = 12.dp)) } }
}

/** The camera with two hands looked for in it. Each picture is dropped once the points are known. [onSeen] comes on the main thread. */
@Composable private fun TwoHands(front: Boolean, onWrong: (String?) -> Unit, onSeen: (HandsSeen) -> Unit) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val tell by rememberUpdatedState(onSeen); val main = remember { ContextCompat.getMainExecutor(c) }; val work = remember { Executors.newSingleThreadExecutor() }
    val hands = remember { runCatching { HandLandmarker.createFromOptions(c, HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(HandModel.base(c)).setRunningMode(RunningMode.LIVE_STREAM).setNumHands(2).setResultListener { r, image -> val w = image.width / image.height.toFloat()
        val all = r.landmarks().filter { it.size >= 21 }.map { l -> l.map { Spot((if (front) 1 - it.x() else it.x()) * w, it.y()) } }; val seen = HandsSeen(all, w, r.timestampMs()); main.execute { tell(seen) } }.build()) }.getOrNull() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }; LaunchedEffect(Unit) { onWrong(if (hands == null) "Finding hands didn't start on this phone. A finger on the screen still plays." else null) }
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
