package app.ultimate.watch

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.air.Finger
import app.ultimate.air.TapCourse
import app.ultimate.air.TapCourseView
import app.ultimate.air.TapEye
import app.ultimate.air.TapWire
import app.ultimate.core.alive.Scaffold
import app.ultimate.echo.GestureModel
import app.ultimate.orb.Fresh
import app.ultimate.vision.HandModel
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.util.concurrent.Executors

/** One look at the hand: the points from 0 to 1 across the picture, how wide it is for its height, and when it was taken. */
internal data class HandLook(val points: List<Pair<Float, Float>>?, val wide: Float, val at: Long)

/** The lesson: the camera looks at your hand and names each finger that comes down, the watch feels it at the same moment. Pictures are looked at and dropped. */
@Composable
internal fun TeachTaps(onDone: () -> Unit) {
    val c = LocalContext.current; BackHandler(onBack = onDone); val activity = LocalActivity.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    val open by WatchTaps.open.collectAsStateWithLifecycle(); var go by remember { mutableIntStateOf(0) }; var front by rememberSaveable { mutableStateOf(true) }
    val course = remember(go) { TapCourse(WatchTaps.model.value?.taught.orEmpty().map { (l, x) -> GestureModel.Sample(l, x) }) }; val eye = remember(go, front) { TapEye() }
    var view by remember(go) { mutableStateOf(course.view()) }; var look by remember { mutableStateOf<HandLook?>(null) }; var saw by remember { mutableStateOf<Pair<Finger, Int>?>(null) }
    DisposableEffect(Unit) { activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); WatchTaps.load(c); WatchLink.sendToWatch(c, "taps:hello?"); onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    fun seen() { val was = view.stage; view = course.view(); if (was != TapCourse.Stage.Done && view.stage == TapCourse.Stage.Done) course.model?.let { WatchTaps.keep(c, it); Fresh.did(c, "taps") } }
    DisposableEffect(course) { WatchTaps.ear = { k -> course.felt(k.at, k.x); seen() }; onDispose { WatchTaps.ear = null } }
    TeachTapsPage(view, course.tooFew, allowed, open, look, front, saw, onDone, { ask.launch(Manifest.permission.CAMERA) }, { front = !front; look = null }, { course.skip(it); seen() }, { course.enough(); seen() }, { go++; saw = null }) {
        key(front) { HandLens(front) { l -> look = l; eye.feed(l.points?.map { it.first * l.wide to it.second }, l.at)?.let { t -> course.saw(t); saw = t.finger to (saw?.second ?: 0) + 1; WatchLink.sendToWatch(c, TapWire.saw(t.finger)); seen() } } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeachTapsPage(v: TapCourseView, tooFew: Boolean, allowed: Boolean, open: Boolean, look: HandLook?, front: Boolean, saw: Pair<Finger, Int>?, onDone: () -> Unit, onAllow: () -> Unit, onFlip: () -> Unit, onSkip: (Finger) -> Unit, onEnough: () -> Unit, onAgain: () -> Unit, lens: @Composable () -> Unit) {
    val say = MaterialTheme.typography; val inks = MaterialTheme.colorScheme
    Scaffold(topBar = { TopAppBar(title = { Text("Teach finger taps") }, navigationIcon = { IconButton(onDone) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }, actions = { if (allowed && v.stage == TapCourse.Stage.Taps) IconButton(onFlip) { Icon(Icons.Rounded.Cameraswitch, "Use the other camera") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (v.stage == TapCourse.Stage.Done) { Result(v.result.orEmpty(), onDone, onAgain); return@Column }
            if (!allowed) { Text("The camera has to see your fingers", style = say.titleLarge, fontWeight = FontWeight.SemiBold); Text("It looks for which finger comes down, only while this page is open. No picture is kept or sent.", style = say.bodyLarge); Button(onAllow) { Text("Allow the camera") }; return@Column }
            val next = v.next; val hand = look?.points != null
            Column(Modifier.heightIn(min = 92.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(when { !open -> "Open Finger taps on your watch"; v.stage == TapCourse.Stage.Moving -> "Now move around"; tooFew -> "Two fingers are the least"; !hand -> "Show me your watch hand"; else -> next?.words.orEmpty() }, style = say.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(when { !open -> "It's in Ultimate+, a little way down. Keep it open, and wear the watch snugly."
                    v.stage == TapCourse.Stage.Moving -> "Type, clap, put things down, scratch your head. No finger taps. That's how it learns what to ignore."
                    tooFew -> "Go back and start again to use more of them."
                    !hand -> "Lean the phone on something, and lay your hand on the table in front of it, flat and with all five fingers in the picture."
                    else -> "Lift it and tap the table, about once a second. Keep the rest of the hand down." }, style = say.bodyLarge, color = inks.onSurfaceVariant)
            }
            if (v.stage == TapCourse.Stage.Moving) { LinearProgressIndicator({ (v.idle / TapCourse.IDLE.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth()); TextButton(onEnough) { Text("That's enough") } }
            else {
                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(28.dp)).background(Color.Black)) { lens(); HandLines(look?.points, front, next, saw) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Finger.entries.forEach { f -> val n = v.counts[f] ?: 0; Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator({ (n / TapCourse.EACH.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth()); Text(f.words.substringBefore(' '), style = say.labelMedium, maxLines = 1, color = if (f == next) inks.primary else inks.onSurfaceVariant); Text(if (f in v.left) "left out" else "${minOf(n, TapCourse.EACH)} of ${TapCourse.EACH}", style = say.labelSmall, maxLines = 1, color = inks.onSurfaceVariant) } } }
                if (next != null) TextButton({ onSkip(next) }) { Text("Leave this finger out") }
            }
        }
    }
}

/** How it did, finger by finger, on taps it hadn't been told about. */
@Composable
private fun Result(r: Map<Finger, Pair<Int, Int>>, onDone: () -> Unit, onAgain: () -> Unit) {
    val say = MaterialTheme.typography; val good = r.filter { it.value.first * 10 >= it.value.second * 7 }.keys
    Text(if (good.isEmpty()) "Your watch can't tell them apart yet" else if (good.size == r.size) "Your watch knows them" else "Your watch knows ${good.size} of ${r.size}", style = say.headlineMedium, fontWeight = FontWeight.SemiBold)
    Text(if (good.isEmpty()) "Wear it a little tighter and further from the hand, tap a bit harder on something solid, and try again." else "I had it guess every tap from the others. " + (if (good.size < r.size) "The ones it mixes up do nothing. More practice can help. " else "") + "Turn it on: on your watch, Finger taps.", style = say.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    r.forEach { (f, s) -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(f.words, Modifier.weight(1f), style = say.titleMedium); Text("${s.first} of ${s.second} right" + if (f in good) "" else ", left out", color = if (f in good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (good.isNotEmpty()) Button(onDone) { Text("Done") }; if (good.isEmpty()) Button(onAgain) { Text("Try again") } else TextButton(onAgain) { Text("Practise more") } }
}

private val BONES = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12, 9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 17 to 18, 18 to 19, 19 to 20, 0 to 17)

/** Your hand as it sees it, the finger to tap lit up, and a ring where one just came down. */
@Composable
private fun HandLines(points: List<Pair<Float, Float>>?, mirror: Boolean, next: Finger?, saw: Pair<Finger, Int>?) {
    val ring = remember { Animatable(1f) }; LaunchedEffect(saw) { if (saw != null) { ring.snapTo(0f); ring.animateTo(1f, tween(450)) } }; val hot = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val p = points?.takeIf { it.size >= 21 } ?: return@Canvas; fun at(i: Int) = Offset((if (mirror) 1 - p[i].first else p[i].first) * size.width, p[i].second * size.height)
        for ((a, b) in BONES) { val lit = next != null && b in next.knuckle..next.tip && a in next.knuckle..next.tip; drawLine(if (lit) hot else Color.White.copy(alpha = 0.55f), at(a), at(b), (if (lit) 6.dp else 3.dp).toPx(), StrokeCap.Round) }
        next?.let { drawCircle(hot, 10.dp.toPx(), at(it.tip)) }
        saw?.let { (f, _) -> val v = ring.value; if (v < 1f) drawCircle(Color.White.copy(alpha = 1 - v), (12 + 40 * v).dp.toPx(), at(f.tip), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx())) }
    }
}

/** The camera, looked at frame by frame. [onLook] comes on the main thread. */
@Composable
private fun HandLens(front: Boolean, onLook: (HandLook) -> Unit) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val tell by rememberUpdatedState(onLook); val main = remember { ContextCompat.getMainExecutor(c) }; val work = remember { Executors.newSingleThreadExecutor() }
    val hands = remember { runCatching { HandLandmarker.createFromOptions(c, HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(HandModel.base(c)).setRunningMode(RunningMode.LIVE_STREAM).setNumHands(1)
        .setResultListener { r, image -> val l = HandLook(r.landmarks().firstOrNull()?.takeIf { it.size >= 21 }?.map { it.x() to it.y() }, image.width / image.height.toFloat(), r.timestampMs()); main.execute { tell(l) } }.build()) }.getOrNull() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    DisposableEffect(Unit) { onDispose { runCatching { provider?.unbindAll() }; work.execute { runCatching { hands?.close() } }; work.shutdown() } }
    AndroidView({ x -> PreviewView(x).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; val f = ProcessCameraProvider.getInstance(x)
        f.addListener({ val p = f.get(); provider = p; val preview = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }
            val look = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build(); var wall = 0L; var last = 0L
            look.setAnalyzer(work) { proxy -> runCatching {
                // When the picture was taken, not when it got here: taps are matched to the watch to a few hundredths of a second.
                val taken = proxy.imageInfo.timestamp / 1_000_000; if (wall == 0L) wall = System.currentTimeMillis() - taken; val at = maxOf(taken + wall, last + 1); last = at
                val rot = proxy.imageInfo.rotationDegrees; val b = proxy.toBitmap().let { b -> if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true) }
                hands?.detectAsync(BitmapImageBuilder(b).build(), at) }; proxy.close() }
            val want = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching { p.unbindAll(); p.bindToLifecycle(owner, want, preview, look) } }, main) } }, Modifier.fillMaxSize())
}
