package app.ultimate.voice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** Which words are about what the camera sees while it is open. Pure. */
object Seeing {
    private val ASKS = Regex("^(?:(?:hey|ok|okay|so|and|now|but|alfie)[, ]+)*(?:what|who|whose|which|where|how|why|is|are|was|does|do|did|can|could|would|will|should|has|have|read|describe|translate|count|tell me|look|see|explain|compare)\\b")
    private val POINTS = Regex("\\b(?:this|that|these|those|it|its|they|them|there|here|see|look|looking|read|holding|pointing|front of|colou?rs?|how many|count|describe|picture|sign|label|left|right|behind|next to)\\b")
    private val NOT = Regex("\\b(?:songs?|playing|track|music|sings?|singing|weather|temperature|rain|raining|snowing|battery|calendar|alarm|timer|reminders?|messages?|notifications?|sleep|slept|steps|screen time)\\b|\\bwhat (?:time|day|date) is it|\\bhow(?: a|')re (?:you|things)\\b")
    private val START = Regex("(?:(?:hey|ok|okay|alfie)[, ]+)*(?:(?:have a |take a |can you |could you )?(?:look|see) (?:at|through) (?:this|that|these|the camera|what i see)|look here|what (?:do|can) you see|what am i looking at|(?:open|use) your eyes|let me show you(?: something)?|i want to show you something|can you see (?:this|that|it))")
    /** While he is looking, also at the end of a longer sentence. */
    private val LATER = Regex("\\b(?:can|could|do) you see\\b|\\bwhat(?:'s| is| are) (?:this|that|these|those)\\b")
    private val SCREEN = Regex("\\b(?:can|could|do|are) you (?:\\w+ )?(?:see|seeing|look at|looking at|watch|watching|read|reading) (?:\\w+ ){0,5}?screen\\b")
    /** Whether he can see your screen. He can't, and says so. */
    fun screen(said: String) = SCREEN.containsMatchIn(clean(said))
    private fun clean(s: String) = s.lowercase().replace('’', '\'').replace(Regex("[?!.]+$"), "").trim()
    /** A question about what is in front of it. "What is this" is the song that's playing, except while he is looking. */
    fun about(said: String): Boolean { val t = clean(said); return START.matches(t) || (ASKS.containsMatchIn(t) && POINTS.containsMatchIn(t) || LATER.containsMatchIn(t)) && !NOT.containsMatchIn(t) }
    /** You want him to look, and the camera isn't open. */
    fun starts(said: String): Boolean = START.matches(clean(said))
}

/** The camera while you talk. It runs only while its picture is on the screen, and takes one look for each question: nothing is recorded or kept. */
class Sight(private val c: Context) {
    internal val camera = LifecycleCameraController(c).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE); imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY; imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF }

    /** What it sees right now, no larger than his brain can use, for [use]; gone when that is done. Null when the camera doesn't answer. */
    suspend fun <T> glance(use: suspend (String) -> T): T? {
        val pic = withTimeoutOrNull(5_000) { suspendCancellableCoroutine<Bitmap?> { k ->
            runCatching { camera.takePicture(c.mainExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) { val b = runCatching { image.use { i -> val raw = i.toBitmap(); val s = (1024f / maxOf(raw.width, raw.height)).coerceAtMost(1f)
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(s, s); postRotate(i.imageInfo.rotationDegrees.toFloat()) }, true) } }.getOrNull(); if (k.isActive) k.resume(b) }
                override fun onError(e: ImageCaptureException) { if (k.isActive) k.resume(null) }
            }) }.onFailure { if (k.isActive) k.resume(null) }
        } } ?: return null
        val f = File.createTempFile("look", ".jpg", c.cacheDir)
        return try { withContext(Dispatchers.IO) { f.outputStream().use { pic.compress(Bitmap.CompressFormat.JPEG, 88, it) } }; use(f.path) } finally { f.delete() }
    }
}

@Composable
fun SightView(s: Sight, tall: Boolean) {
    val owner = LocalLifecycleOwner.current; val c = LocalContext.current; var light by remember { mutableStateOf(false) }
    DisposableEffect(s, owner) { runCatching { s.camera.bindToLifecycle(owner) }; onDispose { runCatching { s.camera.unbind() } } }
    SightFrame(tall, light, onLight = { light = !light; runCatching { s.camera.enableTorch(light) } }, onFlip = {
        light = false; runCatching { s.camera.cameraSelector = if (s.camera.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA } }) {
        AndroidView({ PreviewView(c).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER; controller = s.camera } }, Modifier.fillMaxSize().semantics { contentDescription = "What the camera sees" })
    }
}

@Composable
internal fun SightFrame(tall: Boolean, light: Boolean, onLight: () -> Unit, onFlip: () -> Unit, view: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().height(if (tall) 250.dp else 150.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
    view(); val shade = Color.Black.copy(alpha = 0.5f)
    IconButton(onLight, Modifier.align(Alignment.BottomStart).padding(8.dp).background(shade, CircleShape)) { Icon(if (light) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, if (light) "Turn the light off" else "Turn the light on", tint = Color.White) }
    IconButton(onFlip, Modifier.align(Alignment.BottomEnd).padding(8.dp).background(shade, CircleShape)) { Icon(Icons.Rounded.Cameraswitch, "Other camera", tint = Color.White) }
}
