package app.ultimate.mesh

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import app.ultimate.mesh.home.CameraConfig
import app.ultimate.mesh.home.CameraConfigStore
import app.ultimate.mesh.home.ArmMarker
import app.ultimate.mesh.home.CameraTransport
import app.ultimate.mesh.home.CaptureException
import app.ultimate.mesh.home.CaptureProfile
import app.ultimate.mesh.home.CaptureSource
import app.ultimate.mesh.home.HealthSource
import app.ultimate.mesh.home.PowerLock
import app.ultimate.mesh.home.Scheduler
import app.ultimate.mesh.home.TransportListener
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.MediaConstraints
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Camera settings, the "was armed" marker and the viewer list, kept in the app's private storage. The marker is only ever shown, never acted on. */
class PrefsCameraStore(context: Context) : CameraConfigStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun load() = CameraConfig.decode(listOf("name", "quality", "audio", "policy").associateWith { prefs.getString("cfg.$it", null) })
    override fun save(config: CameraConfig) { prefs.edit().apply { config.encode().forEach { (k, v) -> putString("cfg.$k", v) } }.apply() }
    override fun loadMarker() = ArmMarker(prefs.getBoolean("armed", false), prefs.getLong("armedSince", 0))
    // commit(): the marker must be on disk before the camera opens, so a crash right after still shows "Camera was stopped".
    override fun saveMarker(marker: ArmMarker) { prefs.edit().putBoolean("armed", marker.armed).putLong("armedSince", marker.sinceMs).commit() }

    companion object {
        private const val FILE = "octopus_home"
        fun grantsText(c: Context): String = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("grants", "") ?: ""
        fun saveGrants(c: Context, text: String) { c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("grants", text).apply() }
        /** Fingerprints of approved viewers the owner allowed to start this camera, one per line. */
        fun starters(c: Context): Set<String> = (c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("starters", "") ?: "").lines().filter { it.isNotBlank() }.toSet()
        fun saveStarters(c: Context, fps: Set<String>) { c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("starters", fps.sorted().joinToString("\n")).apply() }
    }
}

/**
 * The real camera: one Camera2 capture (back camera) feeding a WebRTC video source, and a microphone track **only when [open] is told audio is on**.
 * The live video goes to viewers through [CameraRtc]; a still picture is kept up to date for viewers that cannot do live video
 * (about four a second while watched, one every two seconds otherwise). [close] releases everything, including calls.
 */
class WebRtcCaptureSource(private val context: Context, private val latest: CamFrames.Latest, private val watched: () -> Boolean) : CaptureSource {
    @Volatile override var isOpen = false; private set
    /** True from just before the camera is asked to start until release begins: the window in which a camera error is real (it can arrive before [open] returns). */
    @Volatile private var running = false
    private var openGen = 0
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var videoTrack: VideoTrack? = null
    private var audioTrack: AudioTrack? = null
    private var lastStill = 0L
    private var onFailure: (String, Boolean) -> Unit = { _, _ -> }
    private val stills = VideoSink { frame ->
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastStill >= (if (watched()) 250 else 2_000)) {
            lastStill = now
            LiveRtc.jpeg(frame)?.let { jpeg -> if (jpeg.size <= CamFrames.CHUNK * CamFrames.MAX_PARTS - 1_000) latest.put(jpeg) }
        }
    }

    @Synchronized override fun open(profile: CaptureProfile, audio: Boolean, onFailure: (String, Boolean) -> Unit) {
        this.onFailure = onFailure
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) throw CaptureException("Camera permission is off", permission = true)
        if (audio && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) throw CaptureException("Microphone permission is off", permission = true)
        val thisOpen = ++openGen
        try {
            val factory = LiveRtc.factory(context)
            val enumerator = Camera2Enumerator(context)
            val name = enumerator.deviceNames.firstOrNull { enumerator.isBackFacing(it) } ?: enumerator.deviceNames.firstOrNull() ?: throw CaptureException("this phone has no camera")
            val events = object : CameraVideoCapturer.CameraEventsHandler {
                override fun onCameraError(errorDescription: String?) { fail(thisOpen, errorDescription ?: "the camera reported an error") }
                override fun onCameraDisconnected() { fail(thisOpen, "the camera was disconnected (another app may have taken it)") }
                override fun onCameraFreezed(errorDescription: String?) { fail(thisOpen, errorDescription ?: "the camera froze") }
                override fun onCameraOpening(cameraName: String?) {}
                override fun onFirstFrameAvailable() {}
                override fun onCameraClosed() {}
            }
            // Each native object is remembered the moment it exists, so a failure part-way releases exactly what was made.
            val cap = enumerator.createCapturer(name, events) ?: throw CaptureException("the camera would not open")
            capturer = cap
            val h = SurfaceTextureHelper.create("camera-node", LiveRtc.egl.eglBaseContext); helper = h
            val source = factory.createVideoSource(false); videoSource = source
            cap.initialize(h, context, source.capturerObserver)
            running = true
            cap.startCapture(profile.width, profile.height, profile.fps)
            videoTrack = factory.createVideoTrack("camera", source).also { it.addSink(stills); CameraRtc.video = it }
            CameraRtc.flip = { CameraRtc.torchLit = false; capturer?.switchCamera(null) }   // the new lens starts with its light off
            CameraRtc.torch = { on -> capturer?.let { SessionTorch.set(it, on) } ?: "the camera is not open" }
            if (audio) {
                audioSource = factory.createAudioSource(MediaConstraints())
                audioTrack = factory.createAudioTrack("mic", audioSource).also { CameraRtc.audio = it }
            }
            isOpen = true
        } catch (e: CaptureException) { releaseAll(); throw e
        } catch (e: SecurityException) { releaseAll(); throw CaptureException("Android refused camera access: ${e.message}", permission = true)
        } catch (e: Exception) { releaseAll(); throw CaptureException(e.message ?: "the camera would not open") }
    }

    private fun fail(open: Int, message: String) { if (open == openGen && running) onFailure(message, false) }

    @Synchronized override fun reconfigure(profile: CaptureProfile) { if (isOpen) runCatching { capturer?.changeCaptureFormat(profile.width, profile.height, profile.fps) } }

    @Synchronized override fun close() { releaseAll() }

    private fun releaseAll() {
        isOpen = false; running = false
        CameraRtc.closeAll(); CameraRtc.video = null; CameraRtc.audio = null; CameraRtc.flip = null; CameraRtc.torch = null; CameraRtc.torchLit = false
        runCatching { capturer?.stopCapture() }; runCatching { capturer?.dispose() }
        runCatching { videoTrack?.removeSink(stills) }; runCatching { videoTrack?.dispose() }; runCatching { audioTrack?.dispose() }
        runCatching { videoSource?.dispose() }; runCatching { audioSource?.dispose() }; runCatching { helper?.dispose() }
        capturer = null; videoTrack = null; audioTrack = null; videoSource = null; audioSource = null; helper = null
        latest.clear()
    }
}

/**
 * Makes this phone reachable by its viewers: the mesh must be running. If it is not, the camera starts it with the saved pairing code
 * (and stops it again when the camera stops); if the owner already had it running, the camera leaves it alone. While started it
 * watches the mesh and reports who is viewing; if the mesh goes away it reports the link down so the controller can back off and retry.
 */
class MeshCameraTransport(private val context: Context, private val node: CameraNode) : CameraTransport {
    @Volatile override var isRunning = false; private set
    @Volatile private var generation = 0
    @Volatile private var startedByCamera = false
    private val pool: ScheduledExecutorService get() = poolRef ?: Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "camera-link").apply { isDaemon = true } }.also { poolRef = it }
    private var poolRef: ScheduledExecutorService? = null

    @Synchronized override fun start(config: CameraConfig, listener: TransportListener) {
        val gen = ++generation
        pool.execute {
            val manager = MeshManager.get(context)
            try {
                if (!manager.state.value.running) {
                    val code = manager.store.loadCode() ?: run { listener.onLinkDown("no pairing code saved: start Octopus Mesh once with your code"); return@execute }
                    startedByCamera = true
                    // One step with stop(): either stop() ran first and this attempt is over, or the start is under way before stop() looks (and stop() then cancels it).
                    val started = synchronized(this@MeshCameraTransport) {
                        if (gen != generation) return@execute
                        manager.start(code).also { if (it) startedByCamera = true }   // false: the owner's own start was already under way; that mesh is theirs
                    }
                    val end = System.currentTimeMillis() + 15_000
                    // start() clears the old error first, so any error now is this attempt's (even if the words are the same as last time).
                    while (gen == generation && !manager.state.value.running && manager.state.value.error == null && System.currentTimeMillis() < end) Thread.sleep(100)
                    if (gen != generation) return@execute
                    if (!manager.state.value.running) { if (started) startedByCamera = false; listener.onLinkDown(manager.state.value.error ?: "the mesh did not start"); return@execute }
                }
                if (gen != generation) return@execute
                isRunning = true
                listener.onLinkUp()
                var last: List<String>? = null
                while (gen == generation) {
                    if (!manager.state.value.running) { isRunning = false; listener.onLinkDown("the mesh stopped"); return@execute }
                    CameraRtc.sweep()
                    val names = node.viewerNames()
                    if (names != last) { last = names; listener.onViewers(names) }
                    Thread.sleep(1_000)
                }
            } catch (e: InterruptedException) { /* stopped */ }
            catch (e: Exception) { if (gen == generation) { isRunning = false; listener.onLinkDown(e.message ?: "the link failed") } }
        }
    }

    @Synchronized override fun stop() {
        generation++
        isRunning = false
        CameraRtc.closeAll(); node.activity.clear()
        poolRef?.shutdownNow(); poolRef = null
        if (startedByCamera) { startedByCamera = false; MeshManager.get(context).teardown() }
    }
}

/** Partial wake lock (CPU on with the screen off) and a low-latency Wi-Fi lock, held only while the camera is armed. Re-taken every six hours so it never times out under a long run. */
class AndroidPowerLock(private val context: Context) : PowerLock {
    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    @Volatile override var held = false; private set
    private val renew = object : Runnable { override fun run() { renewIfHeld() } }
    /** Under the same lock as [acquire] and [release], so a release can never be followed by a renewal that takes the locks again. */
    @Synchronized private fun renewIfHeld() { if (held) { take(); handler.postDelayed(renew, RENEW_MS) } }

    @Synchronized override fun acquire() { held = true; take(); handler.removeCallbacks(renew); handler.postDelayed(renew, RENEW_MS) }

    @Synchronized private fun take() {
        val pm = context.getSystemService(PowerManager::class.java)
        if (wake == null) wake = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultimate:camera")?.apply { setReferenceCounted(false) }
        wake?.acquire(LOCK_MS)
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi == null) wifi = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "ultimate:camera")?.apply { setReferenceCounted(false) }
        if (wifi?.isHeld != true) runCatching { wifi?.acquire() }
    }

    @Synchronized override fun release() {
        held = false
        handler.removeCallbacks(renew)
        runCatching { if (wake?.isHeld == true) wake?.release() }
        runCatching { if (wifi?.isHeld == true) wifi?.release() }
    }

    private companion object { const val LOCK_MS = 12 * 3_600_000L; const val RENEW_MS = 6 * 3_600_000L }
}

class HandlerScheduler : Scheduler {
    private val handler = Handler(Looper.getMainLooper())
    override fun schedule(delayMs: Long, task: () -> Unit): Scheduler.Cancelable { val r = Runnable { task() }; handler.postDelayed(r, delayMs); return Scheduler.Cancelable { handler.removeCallbacks(r) } }
}

/** Battery, charging, battery temperature and Android's thermal status. Unreported values are null, never 0. */
class AndroidHealthSource(private val context: Context) : HealthSource {
    override fun read(): HealthSource.Reading {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else null
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
        val temp = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { it / 10.0 }
        val thermal = runCatching { context.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull() ?: 0
        return HealthSource.Reading(pct, if (plugged < 0) null else plugged != 0, temp, thermal)
    }
}

/**
 * Tells the camera when this phone has (or loses) a local network: Wi-Fi or Ethernet. A camera that serves its own LAN has nothing to
 * offer on mobile data, so that does not count. Reports changes only; [start] reports the state at that moment first.
 */
class NetworkWatcher(private val context: Context, private val onChange: (Boolean) -> Unit) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val networks = HashSet<Network>()
    private var last: Boolean? = null
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { synchronized(networks) { networks += network }; report() }
        override fun onLost(network: Network) { synchronized(networks) { networks -= network }; report() }
    }

    @Suppress("DEPRECATION")
    fun start() {
        runCatching {
            val now = cm.allNetworks.filter { n -> cm.getNetworkCapabilities(n)?.let { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) } == true }
            synchronized(networks) { networks.clear(); networks.addAll(now) }
            report()
            cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build(), callback)
        }.onFailure { last = null; onChange(true) }   // cannot watch: assume there is a network rather than refuse to run
    }

    fun stop() { runCatching { cm.unregisterNetworkCallback(callback) } }

    private fun report() { val up = synchronized(networks) { networks.isNotEmpty() }; if (up != last) { last = up; onChange(up) } }
}
