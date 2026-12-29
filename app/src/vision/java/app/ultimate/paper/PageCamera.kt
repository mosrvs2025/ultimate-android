package app.ultimate.paper

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as Line
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.TextButton
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The camera for pages. It finds the sheet and takes the picture by itself once it is held still. On only while this is on the screen. */
@Composable
internal fun PageCamera(store: PaperStore, onPages: (List<Sheet>) -> Unit, onExit: () -> Unit) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val scope = rememberCoroutineScope(); val feel = LocalHapticFeedback.current
    var may by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it }
    var pages by remember { mutableStateOf(emptyList<Sheet>()) }; BackHandler { if (pages.isEmpty()) onExit() else onPages(pages) }
    if (!may) { Column(Modifier.fillMaxSize().background(Color.Black).padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Text("The camera runs only while this is on your screen.", color = Color.White, textAlign = TextAlign.Center); Button({ ask.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") }; TextButton(onExit) { Text("Not now") } }; return }
    val shape = remember { ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)).build() }
    val camera = remember { LifecycleCameraController(c).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS); imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY; imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST; previewResolutionSelector = shape; imageAnalysisResolutionSelector = shape; imageCaptureResolutionSelector = shape } }
    val worker = remember { Executors.newSingleThreadExecutor() }; val steady = remember { Steady() }
    var seen by remember { mutableStateOf<Quad?>(null) }; var wait by remember { mutableFloatStateOf(0f) }; var auto by remember { mutableStateOf(true) }; var torch by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }
    fun shoot() { if (busy) return; busy = true; said = null; steady.took(); feel.performHapticFeedback(HapticFeedbackType.LongPress)
        photo(c, camera) { b -> scope.launch { val s = if (b == null) null else withContext(Dispatchers.IO) { runCatching { store.photo(b).also { b.recycle() } }.getOrNull() }; if (s != null) { pages = pages + s; said = "Page ${pages.size}. Turn to the next one" } else said = "That one didn't work. Try again"; busy = false } } }
    val now by rememberUpdatedState({ q: Quad?, w: Float -> seen = q; wait = if (auto && !busy) w else 0f; if (wait >= 1f) shoot() })
    DisposableEffect(owner) {
        camera.bindToLifecycle(owner); var last = 0L
        camera.setImageAnalysisAnalyzer(worker) { image -> image.use { i -> val t = System.currentTimeMillis(); if (t - last < 110) return@use; last = t
            val p = i.planes[0]; val (g, w, h) = upright(p.buffer, p.rowStride, p.pixelStride, i.width, i.height, i.imageInfo.rotationDegrees); val q = PageFinder.find(g, w, h)?.let { PageFinder.sharpen(it, g, w, h) }
            c.mainExecutor.execute { now(q, steady.see(q, t)) } } }
        val light = androidx.lifecycle.Observer<Int> { torch = it == TorchState.ON }; camera.torchState.observe(owner, light)
        onDispose { camera.torchState.removeObserver(light); camera.clearImageAnalysisAnalyzer(); camera.unbind(); worker.shutdown() }
    }
    Viewfinder(seen, wait, auto, torch, busy, said, pages.size, pages.lastOrNull()?.let { rememberPage(store, it, 300) }, { camera.enableTorch(!torch) }, { auto = !auto }, ::shoot, { onPages(pages) }, onExit) {
        AndroidView({ PreviewView(it).apply { controller = camera; scaleType = PreviewView.ScaleType.FIT_CENTER } }, Modifier.fillMaxSize()) }
}

@Composable
internal fun Viewfinder(seen: Quad?, wait: Float, auto: Boolean, torch: Boolean, busy: Boolean, said: String?, pages: Int, last: ImageBitmap?, onTorch: () -> Unit, onAuto: () -> Unit, onShoot: () -> Unit, onDone: () -> Unit, onExit: () -> Unit, preview: @Composable () -> Unit) = Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { IconButton({ if (pages == 0) onExit() else onDone() }) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
        FilterChip(auto, onAuto, { Text(if (auto) "Takes it by itself" else "You tap") }); IconButton(onTorch) { Icon(if (torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, if (torch) "Turn the light off" else "Turn the light on", tint = Color.White) } }
    Box(Modifier.weight(1f).padding(vertical = 8.dp), Alignment.Center) { Box(Modifier.aspectRatio(0.75f).clip(RoundedCornerShape(20.dp)).background(Color(0xFF101218))) { preview()
        val glow by animateFloatAsState(if (seen != null) 1f else 0f, label = "found")
        // It glides after the sheet instead of jumping with every look.
        val to = seen ?: Quad.WHOLE; val at = to.corners.map { animateFloatAsState(it.x, label = "x").value to animateFloatAsState(it.y, label = "y").value }
        Canvas(Modifier.fillMaxSize()) { val p = Path(); at.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x * size.width, y * size.height) else p.lineTo(x * size.width, y * size.height) }; p.close(); drawPath(p, TEAL.copy(alpha = 0.16f * glow)); drawPath(p, TEAL.copy(alpha = glow), style = Line(3.dp.toPx())); at.forEach { (x, y) -> drawCircle(Color.White, 5.dp.toPx(), Offset(x * size.width, y * size.height), glow) } } } }
    Text(said?.takeIf { wait == 0f } ?: when { busy -> "Got it\u2026"; seen == null -> "Point at a page"; auto -> "Hold still"; else -> "Tap when you're ready" }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(bottom = 10.dp), color = Color.White)
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box(Modifier.size(64.dp), Alignment.Center) { if (last != null) Image(last, "The last page", Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
        Box(Modifier.size(84.dp).clip(CircleShape).clickable(enabled = !busy, onClickLabel = "Take this page", onClick = onShoot).semantics { contentDescription = "Take this page" }, Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { val w = 5.dp.toPx(); drawCircle(Color.White.copy(alpha = 0.5f), size.minDimension / 2 - w, style = Line(w)); if (wait > 0f) drawArc(TEAL, -90f, 360f * wait, false, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), style = Line(w)); drawCircle(Color.White.copy(alpha = if (busy) 0.4f else 1f), size.minDimension / 2 - 2.4f * w) } }
        Box(Modifier.widthIn(min = 64.dp), Alignment.Center) { if (pages > 0) Button(onDone, enabled = !busy) { Text("Done ($pages)") } }
    }
}
private val TEAL = Color(0xFF4DE3C8)

/** The brightness of a camera picture, small and the right way up: its bytes, width and height. */
internal fun upright(b: java.nio.ByteBuffer, row: Int, px: Int, w: Int, h: Int, deg: Int, side: Int = 300): Triple<ByteArray, Int, Int> {
    val step = maxOf(1, maxOf(w, h) / side); val sw = w / step; val sh = h / step; val turned = deg % 180 != 0; val ow = if (turned) sh else sw; val oh = if (turned) sw else sh; val out = ByteArray(ow * oh); val base = b.position()
    for (y in 0 until sh) for (x in 0 until sw) { val v = b.get(base + y * step * row + x * step * px); val (tx, ty) = when (deg) { 90 -> sh - 1 - y to x; 180 -> sw - 1 - x to sh - 1 - y; 270 -> y to sw - 1 - x; else -> x to y }; out[ty * ow + tx] = v }
    return Triple(out, ow, oh)
}

private fun photo(c: Context, camera: LifecycleCameraController, then: (Bitmap?) -> Unit) = camera.takePicture(ContextCompat.getMainExecutor(c), object : ImageCapture.OnImageCapturedCallback() {
    override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) = then(runCatching { image.use { PaperStore.fit(it.toBitmap(), PaperStore.SIDE, it.imageInfo.rotationDegrees) } }.getOrNull())
    override fun onError(e: ImageCaptureException) = then(null)
})
