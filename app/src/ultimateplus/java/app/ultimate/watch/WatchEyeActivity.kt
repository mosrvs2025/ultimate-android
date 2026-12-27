package app.ultimate.watch

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.ultimate.R
import app.ultimate.UltimateApp
import app.ultimate.air.WatchCams
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.CamSnapshot
import app.ultimate.mesh.CameraNode
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

/**
 * This phone's own camera, seen from the watch. It is a screen, not a service: the camera runs only while this shows, and it says who
 * is looking. It is opened by a tap on the owner's paired watch and closes by itself when the watch stops asking for pictures.
 */
class WatchEyeActivity : ComponentActivity() {
    private val work = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var mine: List<UseCase> = emptyList()
    private var photo: ImageCapture? = null
    private var front = false
    private var view: PreviewView? = null
    private var allowed by mutableStateOf(false)
    private var trouble by mutableStateOf<String?>(null)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); setShowWhenLocked(true); setTurnScreenOn(true); window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        getSystemService(NotificationManager::class.java)?.cancel(NOTE)
        allowed = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        setContent { UltimateTheme { EyePage(allowed, trouble, { ask.launch(Manifest.permission.CAMERA) }, { finish() }) { AndroidView({ PreviewView(it).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; view = this; open() } }, Modifier.fillMaxSize()) }
            // The watch asks again every few seconds. When it stops, this closes. While you give permission it waits.
            LaunchedEffect(allowed) { while (allowed) { delay(1_000); if (!WatchCamFeed.watching) finish() } } } }
    }
    override fun onStart() { super.onStart(); here = this }
    override fun onStop() { if (here === this) here = null; WatchEye.frame = null; super.onStop() }
    override fun onDestroy() { if (here === this) here = null; WatchEye.frame = null; if (mine.isNotEmpty()) runCatching { provider?.unbind(*mine.toTypedArray()) }; work.shutdown(); super.onDestroy() }

    private fun open() { val f = ProcessCameraProvider.getInstance(this); f.addListener({ if (!isDestroyed) runCatching { provider = f.get(); bind() }.onFailure { trouble = "The camera didn't open" } }, ContextCompat.getMainExecutor(this)) }

    private fun bind() {
        val p = provider ?: return; val v = view ?: return; if (mine.isNotEmpty()) p.unbind(*mine.toTypedArray())
        val preview = Preview.Builder().build().also { it.surfaceProvider = v.surfaceProvider }; val shot = ImageCapture.Builder().build(); val mirrored = front
        val look = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build(); var last = 0L
        look.setAnalyzer(work) { proxy -> val now = System.currentTimeMillis()
            // Three a second is what the watch's link carries; the rest is let go.
            if (now - last >= 300) { last = now; runCatching { val b = proxy.toBitmap(); val k = WatchCams.MAX_SIDE.toFloat() / maxOf(b.width, b.height); val m = Matrix().apply { postScale(k, k); postRotate(proxy.imageInfo.rotationDegrees.toFloat()); if (mirrored) postScale(-1f, 1f) }
                val small = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true); WatchEye.frame = WatchEye.Frame(ByteArrayOutputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 60, it); it.toByteArray() }, now) } }
            proxy.close() }
        val want = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        runCatching { p.bindToLifecycle(this, want, preview, look, shot) }.onSuccess { mine = listOf(preview, look, shot); photo = shot; trouble = null }.onFailure { mine = emptyList(); photo = null; trouble = "Another app is using the camera" }
    }

    fun flip() { front = !front; bind() }
    fun snap(done: (Boolean) -> Unit) { val s = photo ?: return done(false)
        s.takePicture(work, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) { val ok = runCatching { val turn = image.imageInfo.rotationDegrees; val b = image.toBitmap(); val up = if (turn == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
                CamSnapshot.save(this@WatchEyeActivity, "watch", ByteArrayOutputStream().use { up.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() }) != null }.getOrDefault(false); image.close(); done(ok) }
            override fun onError(e: ImageCaptureException) = done(false) }) }

    companion object { @Volatile var here: WatchEyeActivity? = null; const val NOTE = 52_200 }
}

/** Opening it, and its newest picture. */
object WatchEye {
    class Frame(val jpeg: ByteArray, val at: Long)
    @Volatile var frame: Frame? = null
    /** Android lets an app open a screen from behind only with "Display over other apps", or when it is in front. Otherwise a notification asks. */
    fun open(app: UltimateApp): WatchCams.Status {
        if (WatchEyeActivity.here != null) return WatchCams.Status.CONNECTING
        if (CameraNode.get(app).armed.value) return WatchCams.Status.BUSY
        val i = Intent(app, WatchEyeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val mine = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
        val may = mine.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND || android.provider.Settings.canDrawOverlays(app)
        if (may && runCatching { app.startActivity(i) }.isSuccess) return WatchCams.Status.CONNECTING
        val nm = app.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("watch-eye", "Camera from your watch", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(WatchEyeActivity.NOTE, NotificationCompat.Builder(app, "watch-eye").setSmallIcon(R.drawable.ic_stat).setContentTitle("Your watch wants to see this camera").setContentText("Tap to open it.").setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(PendingIntent.getActivity(app, WatchEyeActivity.NOTE, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        return WatchCams.Status.TAP_PHONE
    }
    fun name(c: Context) = android.provider.Settings.Global.getString(c.contentResolver, android.provider.Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "Your phone"
}

@Composable
internal fun EyePage(allowed: Boolean, trouble: String?, onAllow: () -> Unit, onStop: () -> Unit, picture: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    if (allowed) picture()
    Column(Modifier.align(if (allowed) Alignment.BottomCenter else Alignment.Center).safeDrawingPadding().padding(20.dp).background(Color(0xB3101830), RoundedCornerShape(24.dp)).padding(20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Text(when { !allowed -> "Your watch wants to see through this camera"; trouble != null -> trouble; else -> "Your watch sees this" }, color = Color.White)
        if (!allowed) Button(onAllow) { Text("Allow the camera") }
        Button(onStop) { Text(if (allowed) "Stop" else "Not now") }
    }
}
