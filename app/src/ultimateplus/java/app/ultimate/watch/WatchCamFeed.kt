package app.ultimate.watch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.ultimate.UltimateApp
import app.ultimate.air.WatchCams
import app.ultimate.mesh.MeshManager
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * The phone's end of Cameras on the watch (see [WatchCams]). While the watch keeps asking, every mesh camera that is on is opened
 * (exactly like Watch my cameras on the phone) and each new picture of every camera or screen shared to this phone goes to the watch,
 * shrunk to watch size. When the watch stops asking for [WatchCams.KEEP_MS] it stops, and closes only the cameras it opened.
 */
object WatchCamFeed {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var until = 0L
    val watching get() = System.currentTimeMillis() < until
    private var job: Job? = null

    fun receive(app: UltimateApp, text: String): Boolean {
        when (text) {
            WatchCams.ON -> { until = System.currentTimeMillis() + WatchCams.KEEP_MS; start(app) }
            WatchCams.OFF -> until = 0L
            WatchCams.PHONE -> { until = System.currentTimeMillis() + WatchCams.KEEP_MS; start(app); WatchLink.sendToWatch(app, WatchCams.status(WatchEye.open(app))) }
            WatchCams.FLIP -> main.post { WatchEyeActivity.here?.flip() }
            WatchCams.SNAP -> main.post { val say = { ok: Boolean -> WatchLink.sendToWatch(app, WatchCams.status(if (ok) WatchCams.Status.SAVED else WatchCams.Status.NOT_SAVED)) }; WatchEyeActivity.here?.snap(say) ?: say(false) }
            else -> return false
        }
        return true
    }

    @Synchronized private fun start(app: UltimateApp) {
        if (job?.isActive == true) return
        job = scope.launch {
            val mesh = MeshManager.get(app)
            val opened = mutableSetOf<String>()
            val sent = HashMap<String, Long>()
            var nodes: List<String> = emptyList(); var nodesAt = 0L; var statusAt = 0L
            try {
                while (System.currentTimeMillis() < until) {
                    val now = System.currentTimeMillis()
                    if (now - nodesAt > 5_000) { nodesAt = now; nodes = runCatching { com.google.android.gms.tasks.Tasks.await(Wearable.getNodeClient(app).connectedNodes).map { it.id } }.getOrDefault(emptyList()) }
                    val s = mesh.state.value
                    if (s.running) s.peers.filter { it.id in s.alive && it.profile.camOn && it.id !in s.viewing }.forEach { opened += it.id; mesh.viewCamera(it.id) }
                    // This phone's own camera, while its screen is open. Its pictures are already watch size.
                    val eye = WatchEye.frame?.takeIf { now - it.at < 3_000 }
                    if (eye != null && sent[WatchCams.PHONE_ID] != eye.at) { sent[WatchCams.PHONE_ID] = eye.at; val msg = WatchCams.encode(WatchCams.PHONE_ID, WatchEye.name(app), eye.jpeg); nodes.forEach { Wearable.getMessageClient(app).sendMessage(it, WatchCams.FRAME_PATH, msg) } }
                    val cams = app.sendServer.cams.list().takeLast(WatchCams.MAX_CAMS)
                    if (cams.isEmpty()) {
                        if (eye == null && WatchEyeActivity.here == null && now - statusAt > 2_000) {
                            statusAt = now
                            val st = when { !s.running -> WatchCams.Status.MESH_OFF; s.peers.any { it.id in s.alive && it.profile.camOn } -> WatchCams.Status.CONNECTING; else -> WatchCams.Status.NONE }
                            nodes.forEach { Wearable.getMessageClient(app).sendMessage(it, WatchLink.TO_WATCH, WatchCams.status(st).toByteArray()) }
                        }
                    } else cams.forEach { c ->
                        if (sent[c.id] != c.at) {
                            sent[c.id] = c.at
                            shrink(c.frame)?.let { small -> val msg = WatchCams.encode(c.id, c.name, small); nodes.forEach { Wearable.getMessageClient(app).sendMessage(it, WatchCams.FRAME_PATH, msg) } }
                        }
                    }
                    // About three pictures a second for one camera, less each with more: the Bluetooth link to a watch is narrow.
                    delay(if (cams.size <= 1) 330L else 220L * cams.size)
                }
            } finally {
                opened.forEach { mesh.stopViewingCamera(it) }
            }
        }
    }

    private fun shrink(jpeg: ByteArray): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        val big = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = WatchCams.sample(bounds.outWidth, bounds.outHeight) }) ?: return null
        val k = WatchCams.MAX_SIDE.toFloat() / maxOf(big.width, big.height)
        val bmp = if (k < 1f) Bitmap.createScaledBitmap(big, (big.width * k).toInt().coerceAtLeast(1), (big.height * k).toInt().coerceAtLeast(1), true).also { if (it !== big) big.recycle() } else big
        ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 60, out); bmp.recycle(); out.toByteArray() }
    }.getOrNull()
}
