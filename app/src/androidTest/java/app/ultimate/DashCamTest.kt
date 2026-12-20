package app.ultimate

import android.Manifest
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.drive.DashCam
import app.ultimate.drive.DashCamService
import app.ultimate.drive.DashLoop
import app.ultimate.drive.DriveStore
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlinx.coroutines.launch

/**
 * The dash cam on a real (emulated) camera: it records a clip with the stamp drawn on, Keep copies it to the gallery, and Stop ends
 * the service. The emulator's back camera is its moving virtual scene.
 */
@RunWith(AndroidJUnit4::class)
class DashCamTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext

    private fun waitFor(ms: Long, what: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (what()) return true; Thread.sleep(250) }
        return what()
    }

    @Test fun recordsKeepsAndStops() {
        listOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
            .forEach { runCatching { ins.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        DriveStore.get(ctx).update { it.copy(sound = false, stamp = true, fullHd = false, watch = true, boxes = true, speak = false) }
        val loop = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "dashcam")
        loop.listFiles()?.forEach { it.delete() }
        val keptBefore = DriveStore.get(ctx).kept.value.size

        // Started from the app on screen, as a tap on Record would.
        // Watch the live view the way Drive mode's screen does: frames are only made while something collects them.
        val watcher = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { DashCam.frame.collect { } }
        ActivityScenario.launch(MainActivity::class.java).use {
            DashCamService.start(ctx, byDrive = false)
            assertTrue("dash cam should start recording: ${DashCam.state.value.error}", waitFor(30_000) { DashCam.state.value.recording })
            Thread.sleep(6_000)
            // Road watch runs alongside: the detector started and looked at frames from the camera.
            val road = DashCam.road.value
            Log.i("DashCamTest", "road watch: available=${road.available} frames=${road.frames} fov=${road.fovDeg} why=${road.why} view=${road.view}")
            // The live view gets frames whenever the camera can record and hand out frames together. (The detector itself
            // can't run on an x86_64 emulator: MediaPipe has no library for it; RoadDetectorTest covers it on a phone.)
            val sharedCamera = road.why?.contains("can't record and watch") != true
            Log.i("DashCamTest", "frames with recording: $sharedCamera, live frame ${DashCam.frame.value?.let { "${it.width}x${it.height}" }}")
            if (sharedCamera) assertTrue("live view frames should arrive while recording", DashCam.frame.value != null)
            DashCamService.keep(ctx)
            Thread.sleep(1_000)
            DashCamService.stop(ctx)
            assertTrue("dash cam should stop", waitFor(20_000) { DashCam.state.value.startedMs == 0L })
        }
        watcher.cancel()

        // The clip that was recording when Keep was tapped went to the gallery; the loop folder holds whatever was not kept.
        assertTrue("a kept clip should be listed", waitFor(15_000) { DriveStore.get(ctx).kept.value.size > keptBefore })
        val kept = DriveStore.get(ctx).kept.value.first()
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, Uri.parse(kept.uri))
        val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val frame = r.getFrameAtTime(2_000_000)
        r.release()
        // One frame saved where CI collects it, to look at the stamp.
        // (Downloads, which outlives the test app being uninstalled after the run.)
        frame?.let { f -> runCatching {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "dashframe.png"); put(android.provider.MediaStore.Downloads.MIME_TYPE, "image/png")
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { f.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        } }
        Log.i("DashCamTest", "kept ${kept.uri}: ${ms} ms, ${w}x$h, ${kept.bytes} bytes, why=${kept.why}; loop left ${loop.listFiles()?.map { it.name }}")
        assertTrue("the kept clip should be several seconds long, was $ms ms", ms >= 4_000)
        assertTrue("the kept clip should have video", w > 0 && h > 0 && frame != null)
        assertTrue("loop names are ours", loop.listFiles().orEmpty().all { DashLoop.startOf(it.name) != null })
        runCatching { ctx.contentResolver.delete(Uri.parse(kept.uri), null, null) }
        DriveStore.get(ctx).removeKept(kept.uri)
    }
}
