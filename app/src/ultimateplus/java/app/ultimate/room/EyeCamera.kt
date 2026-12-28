package app.ultimate.room

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.util.concurrent.Executors

/** How a lens turns a picture into directions: the focal length in long sides of the picture. */
internal object EyeLens {
    fun focal(c: Context, front: Boolean): Double = runCatching { val cm = c.getSystemService(CameraManager::class.java); val want = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val x = cm.cameraIdList.map { cm.getCameraCharacteristics(it) }.first { it.get(CameraCharacteristics.LENS_FACING) == want }
        x.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first() / x.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!.width.toDouble() }.getOrNull()?.takeIf { it in 0.4..2.5 } ?: 0.75

    /** The way up in the picture's own axes (right, down, ahead), from the gravity sensor, however the phone is held. */
    fun up(gx: Float, gy: Float, gz: Float, turned: Int, front: Boolean): V3 { val (sx, sy) = when (turned) { Surface.ROTATION_90 -> -gy to gx; Surface.ROTATION_180 -> -gx to -gy; Surface.ROTATION_270 -> gy to -gx; else -> gx to gy }
        // The back camera looks out behind the screen; the front one looks out of it, with left and right the other way round.
        return (if (front) V3(-sx.toDouble(), -sy.toDouble(), gz.toDouble()) else V3(sx.toDouble(), -sy.toDouble(), -gz.toDouble())).unit() }
}

/** This phone's camera as an eye on the room. Pictures are read for joints and dropped. Runs only while it is on the screen. */
@SuppressLint("UnsafeOptInUsageError")
@Composable
internal fun EyeCamera(front: Boolean, modifier: Modifier, onTrouble: (String?) -> Unit, onLook: (EyeLook?) -> Unit) = key(front) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val tell by rememberUpdatedState(onLook); val trouble by rememberUpdatedState(onTrouble); val main = remember { ContextCompat.getMainExecutor(c) }; val work = remember { Executors.newSingleThreadExecutor() }
    val focal = remember { EyeLens.focal(c, front) }; val g = remember { FloatArray(4) }; val shape = remember { IntArray(2) }; val ups = remember { java.util.concurrent.ConcurrentHashMap<Long, V3>() }
    DisposableEffect(Unit) { val sm = c.getSystemService(SensorManager::class.java); val s = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val l = object : SensorEventListener { override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit; override fun onSensorChanged(e: SensorEvent) { for (i in 0..2) g[i] = if (g[3] == 0f) e.values[i] else g[i] * 0.8f + e.values[i] * 0.2f; g[3] = 1f } }
        if (s == null) trouble("This phone can't tell which way is up, so it can't help here") else sm.registerListener(l, s, SensorManager.SENSOR_DELAY_UI); onDispose { sm.unregisterListener(l) } }
    val pose = remember { runCatching { PoseLandmarker.createFromOptions(c, PoseLandmarker.PoseLandmarkerOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build()).setRunningMode(RunningMode.LIVE_STREAM).setNumPoses(1)
        .setMinPoseDetectionConfidence(0.4f).setMinPosePresenceConfidence(0.4f).setMinTrackingConfidence(0.4f)
        .setResultListener { r, _ -> val p = r.landmarks().firstOrNull(); val w = r.worldLandmarks().firstOrNull(); val up = ups.remove(r.timestampMs()); val wide = shape[0]; val high = shape[1]; val f = focal * maxOf(wide, high)
            val look = if (p == null || w == null || up == null || p.size != 33 || w.size != 33 || wide == 0) null else EyeLook(r.timestampMs(), up, List(33) { i -> val a = p[i]; val b = w[i]
                // Outside the picture it is only a guess.
                val inside = a.x() in 0f..1f && a.y() in 0f..1f; EyeJoint((a.x() - 0.5) * wide / f, (a.y() - 0.5) * high / f, if (inside) a.visibility().orElse(0f).toDouble() else 0.0, V3(b.x().toDouble(), b.y().toDouble(), b.z().toDouble())) })
            main.execute { tell(look) } }.setErrorListener { main.execute { tell(null) } }.build()) }.getOrNull() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }; val mine = remember { ArrayList<UseCase>() }
    DisposableEffect(Unit) { if (pose == null) trouble("The body model didn't load"); onDispose { runCatching { if (mine.isNotEmpty()) provider?.unbind(*mine.toTypedArray()) }; tell(null); work.execute { runCatching { pose?.close() } }; work.shutdown() } }
    AndroidView({ x -> PreviewView(x).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER; val view = this; val future = ProcessCameraProvider.getInstance(x)
        future.addListener({ runCatching { val p = future.get(); provider = p; val turned = view.display?.rotation ?: Surface.ROTATION_0; val preview = Preview.Builder().setTargetRotation(turned).build().also { it.surfaceProvider = surfaceProvider }
            @Suppress("DEPRECATION")
            val look = ImageAnalysis.Builder().setTargetRotation(turned).setTargetResolution(if (turned == Surface.ROTATION_0 || turned == Surface.ROTATION_180) android.util.Size(480, 640) else android.util.Size(640, 480)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build(); var wall = 0L; var last = 0L; var next = 0L
            look.setAnalyzer(work) { proxy -> runCatching {
                // When it was taken, not when it got here: two phones are matched by time.
                val taken = proxy.imageInfo.timestamp / 1_000_000; if (wall == 0L) wall = System.currentTimeMillis() - taken; val at = maxOf(taken + wall, last + 1)
                // Twelve a second is plenty for a body, and keeps the phone cooler.
                if (at >= next && g[3] != 0f) { last = at; next = at + 80; val rot = proxy.imageInfo.rotationDegrees; val b = proxy.toBitmap().let { b -> if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true) }
                    shape[0] = b.width; shape[1] = b.height; if (ups.size > 20) ups.clear(); ups[at] = EyeLens.up(g[0], g[1], g[2], turned, front); pose?.detectAsync(BitmapImageBuilder(b).build(), at) } }; proxy.close() }
            p.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, look); mine += preview; mine += look; trouble(null) }.onFailure { trouble("The camera didn't open. Is another app using it?") } }, main) } }, modifier)
}
