package app.ultimate.drive

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.provider.MediaStore
import android.view.Display
import android.graphics.RectF
import android.hardware.camera2.CameraCharacteristics
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraEffect
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.CameraSelector
import androidx.camera.core.UseCaseGroup
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import app.ultimate.MainActivity
import app.ultimate.R
import java.io.File
import java.util.concurrent.Executors

/**
 * The dash cam. It runs only as a foreground service with its notification showing (Recording, with Keep and Stop on it), and only
 * after you chose it: a tap on Record, a tap on the "start the dash cam" notification, or "Start automatically" in Drive mode's
 * settings. It never starts after a reboot or a crash by itself (START_NOT_STICKY, not exported).
 *
 * It records the back camera in one-minute clips into the app's own folder, overwriting the oldest when the loop reaches its size
 * (and always leaving 1 GB free). A bump (2.5 g twice in a row), a sudden stop (25 km/h lost within 2.5 s) or Keep copies the clips
 * around that moment to the gallery (Movies/Ultimate Dash Cam), where the loop never touches them. Time, speed and place are burned
 * into the picture when Stamp is on. Sound is recorded only when you turned it on.
 *
 * Road watch (on unless turned off) looks at a small copy of the picture four times a second with an on-phone object detector:
 * the car ahead, its distance and your gap to it, people and bikes. It warns (a tone, and words if you like) when you follow
 * too close, when you close in fast on the car ahead, and when the car ahead moves off while you wait. Nothing leaves the phone.
 */
class DashCamService : LifecycleService() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var drawThread: HandlerThread? = null
    private var provider: ProcessCameraProvider? = null
    private var capture: VideoCapture<Recorder>? = null
    private var overlay: OverlayEffect? = null
    private var recording: Recording? = null
    private var current: File? = null
    @Volatile private var running = false
    private var monitor: CabinMonitor? = null
    private var lastBeat = 0L
    private var failures = 0
    private var lastCloseLook = 0L
    private val previewBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var stopping = false
    private var wake: PowerManager.WakeLock? = null
    private val keepPending = mutableMapOf<String, String>()
    private val bump = Impact.Bump()
    private val sudden = Impact.SuddenStop()
    @Volatile private var traceReader: TraceReader? = null
    private val detector = DriveDetector()
    @Volatile private var lastLoc: Location? = null
    @Volatile private var timeline: BlueprintFeed? = null
    private var lastQualityNs = 0L
    private fun freshLocation() = lastLoc?.takeIf { BlueprintClock.fresh(it.elapsedRealtimeNanos, SystemClock.elapsedRealtimeNanos()) }
    @Volatile private var settings = DriveSettings()
    private var slowSince = -1L

    // Road watch.
    private val analysisRun = Executors.newSingleThreadExecutor()
    private var analysis: ImageAnalysis? = null
    @Volatile private var roadDetector: RoadDetector? = null
    @Volatile private var triedDetector = false
    private var roadWatch = RoadWatch()
    private var signals = SignalWatch()
    /** This drive's summary in the making (only while GPS is allowed and trips are on). */
    @Volatile private var tripLog: TripLog? = null
    private var lastFrameMs = 0L
    /** The live picture refreshes about ten times a second; road watch looks on its own thread, so a slow look never holds it up. */
    private var lastLiveMs = 0L
    @Volatile private var heat = PowerManager.THERMAL_STATUS_NONE
    private var clipNumber = 0
    private val sessionClock = SystemClock.elapsedRealtime()
    private fun previewInterval() = when {
        heat >= PowerManager.THERMAL_STATUS_SEVERE -> 350L
        heat >= PowerManager.THERMAL_STATUS_MODERATE -> 200L
        else -> LIVE_MS
    }

    private fun sampleHealth(now: Long) {
        heat = runCatching { (getSystemService(POWER_SERVICE) as PowerManager).currentThermalStatus }
            .getOrDefault(-1)
        val level = when (heat) {
            -1 -> "unknown"
            0 -> "normal"
            1 -> "light"
            2 -> "moderate"
            3 -> "severe"
            else -> "critical or higher"
        }
        val state = DashCam.state.value
        val scans = DashCam.road.value.frames
        val heap = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / 1048576L }
        val native = android.os.Debug.getNativeHeapAllocatedSize() / 1048576L
        DriveSignal.checkpoint(this, "${(now-sessionClock)/1000}s · clip $clipNumber at ${state.recordedMs/1000}s" +
            " · thermal $level · heap $heap MB, native $native MB · $scans scans")
    }
    private val detectRun = Executors.newSingleThreadExecutor()
    private val detecting = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var focalMm: Float? = null
    @Volatile private var sensorLongMm: Float? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private var tone: ToneGenerator? = null

    private val loopDir by lazy { File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir, "dashcam").apply { mkdirs() } }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> begin()
            ACTION_STOP -> end()
            ACTION_KEEP -> if (running) { keep("You saved it"); android.widget.Toast.makeText(this, "Keep requested · current clip saves when it ends", android.widget.Toast.LENGTH_SHORT).show() } else Unit
            else -> if (!running) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun begin() {
        if (running || finished || stopping) return
        if (BlueprintCamera.active) { fail("Close Blueprint before recording a drive"); return }
        settings = DriveStore.get(this).settings.value
        traceReader = if (settings.watch && TraceDisplay.enabled(this)) TraceReader() else null
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Dash cam", NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        if (!has(Manifest.permission.CAMERA)) { fail("Allow the camera for the dash cam: open Drive mode and tap Record."); return }
        val sound = settings.sound && has(Manifest.permission.RECORD_AUDIO)
        val listen = settings.cabinReminder && !settings.sound && has(Manifest.permission.RECORD_AUDIO)
        val located = has(Manifest.permission.ACCESS_FINE_LOCATION)
        val types = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
            (if (located) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) or (if (sound || listen) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0) else 0
        if (runCatching { ServiceCompat.startForeground(this, ID, notification(), types) }.isFailure) { fail("Android would not start the dash cam from here. Open Drive mode and tap Record."); return }
        // It never records where its notification cannot be seen.
        if (!androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()) { fail("Turn on notifications for Ultimate to use the dash cam: it always shows while it records."); return }
        running = true
        DriveSignal.dashLive = true; DriveSignal.markDash(this, true)
        DashCam.state.value = DashState(recording = false, startedMs = System.currentTimeMillis(), sound = sound,
            listening = listen, cabinMessage = if (settings.cabinReminder && !settings.sound && !listen) "Chime check needs microphone permission" else null)
        if (listen) {
            refresh()
            monitor = CabinMonitor { matched ->
                if (running && !stopping) {
                    val message = if (matched) "Repeated chime · check seat belt" else "Chime check unavailable"
                    DashCam.state.value = DashCam.state.value.copy(listening=false,cabinMessage=message)
                    refresh()
                    if (matched && settings.speak && ttsReady) runCatching {
                        tts?.speak("Check your seat belt",TextToSpeech.QUEUE_ADD,null,"belt")
                    }
                }
            }.also { it.start() }
        }
        DashCam.road.value = RoadState(on = settings.watch)
        if (settings.watch) {
            roadWatch = RoadWatch(warnTooClose = settings.warnClose, warnBrake = settings.warnBrake, warnMoved = settings.warnMoved, hoodLine = settings.hoodLine)
            signals = SignalWatch(warnGreen = settings.warnGreen)
            tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }.getOrNull()
            if (settings.speak) tts = TextToSpeech(this) { ok -> ttsReady = ok == TextToSpeech.SUCCESS }.apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            }
        }
        wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultimate:dashcam").apply { setReferenceCounted(false); acquire(6 * 60 * 60_000L) }
        tripLog = if (located && settings.trips) TripLog(System.currentTimeMillis(), ::note) else null
        if (tripLog != null) { radio = RoadRadio(); main.removeCallbacks(listenRadio); main.postDelayed(listenRadio, 15_000) }
        if (located) startLocation()
        startSensors()
        if (BlueprintFeed.enabled(this)) timeline = BlueprintFeed(this).also { it.start() }
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: run { fail("The camera is not available"); return@addListener }
            provider = p
            if (!running) return@addListener
            runCatching { bind(p, sound) }.onFailure { fail("The camera would not start: ${it.message ?: it.javaClass.simpleName}") }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bind(p: ProcessCameraProvider, sound: Boolean) {
        val q = if (settings.fullHd) Quality.FHD else Quality.HD
        val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .setTargetVideoEncodingBitRate(DriveText.dashBitrate(settings.fullHd)).build()
        val rotation = (getSystemService(DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0
        val vc = VideoCapture.Builder(recorder).setTargetRotation(rotation).build()
        capture = vc
        val fx = if (settings.stamp || (settings.watch && settings.boxes)) {
            val t = HandlerThread("dash-stamp").apply { start() }; drawThread = t
            OverlayEffect(CameraEffect.VIDEO_CAPTURE, 0, Handler(t.looper)) { }.also { fx ->
                fx.setOnDrawListener { frame -> drawOverlay(frame.overlayCanvas, frame.cropRect, frame.rotationDegrees); true }
                overlay = fx
            }
        } else null
        fun group(frames: androidx.camera.core.UseCase?) = UseCaseGroup.Builder().addUseCase(vc).apply {
            frames?.let { addUseCase(it) }
            fx?.let { addEffect(it) }
        }.build()
        p.unbindAll()
        if (bindWithFront(p, rotation, ::group)) { nextClip(sound); return }
        // Frames for the live view in Drive mode and for road watch: a small copy the shape of the video, or else whatever size
        // the camera offers. Some cameras can't record and hand out frames together: then it only records, and says so.
        val camera = runCatching { p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group(watchUseCase(rotation, shaped = true))) }.recoverCatching { first ->
            android.util.Log.w("DashCam", "recording with 16:9 frames failed", first)
            p.unbindAll()
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group(watchUseCase(rotation, shaped = false)))
        }.recoverCatching { second ->
            // Some cameras refuse recording plus frames for analysis but allow recording plus a preview: take the frames from a preview instead.
            android.util.Log.w("DashCam", "recording with frames failed; trying a preview", second)
            p.unbindAll(); analysis = null
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group(previewFrames(rotation)))
        }.getOrElse { err ->
            android.util.Log.w("DashCam", "recording with a preview failed", err)
            p.unbindAll(); analysis = null; closePreviewFrames()
            DashCam.road.value = DashCam.road.value.copy(available = false, why = "This phone's camera can't record and watch the road at the same time (${err.message ?: err.javaClass.simpleName}).")
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group(null))
        }
        readLens(camera)
        nextClip(sound)
    }

    // The front camera belt check (an experiment, off unless turned on). Only on phones that can run the front and back cameras
    // at once: the dash cam keeps recording from the back while the front looks, a few times a minute, for a belt strap across
    // the chest, and only while Drive mode shows the seat belt reminder. Front frames are looked at and dropped, never saved.
    private val beltRun = Executors.newSingleThreadExecutor()
    @Volatile private var pose: com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker? = null
    @Volatile private var triedPose = false
    private var lastBeltMs = 0L
    private val beltSteady = BeltStrap.Steady()

    /** Binds the back camera (as usual) and the front one together. False, with everything unbound, when it can't. */
    private fun bindWithFront(p: ProcessCameraProvider, rotation: Int, group: (androidx.camera.core.UseCase?) -> UseCaseGroup): Boolean {
        if (!settings.beltCam || !settings.beltNudge) { DashCam.belt.value = BeltCam(); return false }
        val pair = runCatching {
            p.availableConcurrentCameraInfos.firstNotNullOfOrNull { infos ->
                val front = CameraSelector.DEFAULT_FRONT_CAMERA.filter(infos).firstOrNull()
                val back = CameraSelector.DEFAULT_BACK_CAMERA.filter(infos).firstOrNull()
                if (front != null && back != null) front to back else null
            }
        }.getOrNull()
        if (pair == null) { DashCam.belt.value = BeltCam(false, why = "This phone can't run the front and back cameras at the same time."); return false }
        return runCatching {
            val front = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
            front.setAnalyzer(beltRun) { proxy -> try { beltLook(proxy) } catch (_: Throwable) { } finally { proxy.close() } }
            val both = p.bindToLifecycle(listOf(
                androidx.camera.core.ConcurrentCamera.SingleCameraConfig(pair.second.cameraSelector, group(watchUseCase(rotation, shaped = true)), this),
                androidx.camera.core.ConcurrentCamera.SingleCameraConfig(pair.first.cameraSelector, UseCaseGroup.Builder().addUseCase(front).build(), this),
            ))
            both.cameras.firstOrNull { CameraSelector.DEFAULT_BACK_CAMERA.filter(listOf(it.cameraInfo)).isNotEmpty() }?.let { readLens(it) }
            DashCam.belt.value = BeltCam(true)
            true
        }.getOrElse { err ->
            android.util.Log.w("DashCam", "front and back together failed", err)
            runCatching { p.unbindAll() }; analysis = null
            DashCam.belt.value = BeltCam(false, why = "This phone wouldn't record and use the front camera together (${err.message ?: err.javaClass.simpleName}).")
            false
        }
    }

    /** One look from the front camera, at most every 1.5 seconds, and only while the reminder is up. */
    private fun beltLook(proxy: ImageProxy) {
        if (!DashCam.beltWanted || !running || stopping) { beltSteady.clear(); return }
        val now = SystemClock.elapsedRealtime()
        if (now - lastBeltMs < 1500) return
        lastBeltMs = now
        val model = pose ?: if (triedPose) null else {
            triedPose = true
            runCatching {
                com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker.createFromOptions(this, com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(com.google.mediapipe.tasks.core.BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
                    .setRunningMode(com.google.mediapipe.tasks.vision.core.RunningMode.IMAGE).setNumPoses(1)
                    .setMinPoseDetectionConfidence(0.4f).setMinPosePresenceConfidence(0.4f).build())
            }.getOrNull()?.also { pose = it }
        }
        if (model == null) { DashCam.belt.value = DashCam.belt.value.copy(look = BeltStrap.Look.CantTell, why = "The body tracker isn't in this build."); return }
        val rot = proxy.imageInfo.rotationDegrees
        val raw = proxy.toBitmap()
        val bmp = if (rot == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, android.graphics.Matrix().apply { postRotate(rot.toFloat()) }, true).also { raw.recycle() }
        try {
            val input = com.google.mediapipe.framework.image.BitmapImageBuilder(bmp).build()
            val body = try { model.detect(input).landmarks().firstOrNull()?.takeIf { it.size >= 25 } } finally { input.close() }
            val sw = 240; val sh = (bmp.height * sw / bmp.width).coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            val px = IntArray(sw * sh); small.getPixels(px, 0, sw, 0, 0, sw, sh); if (small !== bmp) small.recycle()
            val luma = IntArray(px.size) { val c = px[it]; (((c shr 16) and 255) * 77 + ((c shr 8) and 255) * 150 + (c and 255) * 29) shr 8 }
            px.fill(0)
            fun pt(i: Int) = body?.getOrNull(i)?.takeIf { it.visibility().orElse(1f) >= 0.5f }?.let { BeltStrap.Pt(it.x() * sw, it.y() * sh) }
            val r = BeltStrap.look(luma, sw, sh, pt(11), pt(12), pt(23), pt(24))
            luma.fill(0)
            DashCam.belt.value = BeltCam(true, beltSteady.add(r.look), r.why)
        } finally { bmp.recycle() }
    }

    /** A small copy of the picture, the same shape as the video, for the live view and road watch. Only the newest frame is kept. */
    private fun watchUseCase(rotation: Int, shaped: Boolean): ImageAnalysis {
        val b = ImageAnalysis.Builder().setTargetRotation(rotation).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        if (shaped) b.setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(ResolutionStrategy(Size(640, 360), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        return b.build().also { a -> a.setAnalyzer(analysisRun, ::look); analysis = a }
    }

    /** The lens's focal length and the sensor's size, to turn a box's width into metres. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun readLens(camera: Camera) = runCatching {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        focalMm = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
        sensorLongMm = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let { maxOf(it.width, it.height) }
    }

    // Frames from a preview, for cameras that won't hand out analysis frames while recording.
    private var previewReader: android.media.ImageReader? = null
    private var previewThread: HandlerThread? = null
    @Volatile private var previewRotation = 0

    /** A preview whose picture goes to a small reader here (never to the screen), read at most four times a second like [look]. */
    private fun previewFrames(rotation: Int): androidx.camera.core.Preview {
        val pv = androidx.camera.core.Preview.Builder().setTargetRotation(rotation)
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy(Size(640, 360), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
        pv.setSurfaceProvider(ContextCompat.getMainExecutor(this)) { req ->
            closePreviewFrames()
            val t = HandlerThread("dash-preview").apply { start() }; previewThread = t
            val reader = android.media.ImageReader.newInstance(req.resolution.width, req.resolution.height, android.graphics.ImageFormat.YUV_420_888, 2)
            previewReader = reader
            req.setTransformationInfoListener(ContextCompat.getMainExecutor(this)) { info -> previewRotation = info.rotationDegrees }
            reader.setOnImageAvailableListener({ r ->
                val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                try {
                    val now = System.currentTimeMillis()
                    if (running && !stopping && now - lastLiveMs >= previewInterval() && previewBusy.compareAndSet(false,true)) {
                        lastLiveMs = now
                        runCatching {
                            val frame = Yuv.toBitmap(img); val rot = previewRotation
                            analysisRun.execute {
                                try {
                                    if (running && !stopping) runCatching { lookAt(frame,rot,now) } else frame.recycle()
                                } finally { previewBusy.set(false) }
                            }
                        }.onFailure { previewBusy.set(false) }
                    }
                } catch (_: Throwable) {
                } finally { img.close() }
            }, Handler(t.looper))
            req.provideSurface(reader.surface, ContextCompat.getMainExecutor(this)) { }
        }
        return pv
    }

    private fun closePreviewFrames() {
        runCatching { previewReader?.close() }; previewReader = null
        previewThread?.quitSafely(); previewThread = null
    }

    /** One look at the road (at most four a second). */
    private fun look(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (!running || stopping || now - lastLiveMs < previewInterval()) return
            lastLiveMs = now
            lookAt(image.toBitmap(), image.imageInfo.rotationDegrees, now)
        } catch (_: Throwable) {
        } finally { image.close() }
    }

    /** The live view for one frame, and (at most four times a second, when it isn't busy) road watch. Recycles [frame]. */
    private fun lookAt(frame: Bitmap, rotationDegrees: Int, now: Long) {
        val upright = RoadDetector.upright(frame, rotationDegrees)
        if (upright !== frame) frame.recycle()
        // The live view in Drive mode: a small copy, never saved. Always its own bitmap: createScaledBitmap hands back the same one
        // when the size already matches (a 360-wide upright preview frame), and that one is recycled while the screen still draws it,
        // which crashed Drive mode.
        val scaled = Bitmap.createScaledBitmap(upright, 360, (360f * upright.height / upright.width).toInt().coerceAtLeast(1), true)
        val small = if (scaled === upright) scaled.copy(Bitmap.Config.ARGB_8888, false) else scaled
        // Only hand it to the screen while something shows it; otherwise it's dropped as soon as it has been measured below.
        val shown = DashCam.frame.subscriptionCount.value > 0
        if (shown) DashCam.frame.value = small else DashCam.frame.value = null
        val target = timeline
        val tick = SystemClock.elapsedRealtimeNanos()
        if (target != null && tick-lastQualityNs >= 500_000_000L) {
            lastQualityNs = tick
            val stats = FrameStats.measure(IntArray(32*18) { k ->
                RoadLight.luma(small.getPixel((k % 32)*(small.width-1)/31,(k / 32)*(small.height-1)/17))
            },32)
            main.post { if (target === timeline) target.frame(tick,stats) }
        }
        val dark = RoadLight.isDark(IntArray(32 * 18) { k -> RoadLight.luma(small.getPixel((k % 32) * (small.width - 1) / 31, (k / 32) * (small.height - 1) / 17)) })
        if (!shown) small.recycle()
        // Severe heat: keep recording, but road watch rests until the phone cools.
        val tooHot = heat >= PowerManager.THERMAL_STATUS_SEVERE
        if (!settings.watch || tooHot || now - lastFrameMs < (if (heat >= PowerManager.THERMAL_STATUS_MODERATE) 500L else 250L) || !detecting.compareAndSet(false, true)) { upright.recycle(); return }
        lastFrameMs = now
        runCatching {
            detectRun.execute {
                try { if (running && !stopping) runCatching { detect(upright, now, dark) } }
                finally { upright.recycle(); detecting.set(false) }
            }
        }.onFailure { upright.recycle(); detecting.set(false) }
    }

    /** Road watch for one upright frame, on its own thread (the detector is made, used and closed only there). */
    private fun detect(upright: Bitmap, now: Long, dark: Boolean) {
        if (!triedDetector) {
            triedDetector = true
            roadDetector = RoadDetector.create(this)
            DashCam.road.value = DashCam.road.value.copy(available = roadDetector != null,
                why = if (roadDetector == null) "Road watch can't run on this phone (its object detector didn't start)." else null)
        }
        val det = roadDetector ?: return
        val started = SystemClock.elapsedRealtime()
        det.read(upright) { seen ->
            val quick = SystemClock.elapsedRealtime() - started < 105L
            val cool = heat in 0 until PowerManager.THERMAL_STATUS_MODERATE
            val closer = quick && cool && upright.width < upright.height && now-lastCloseLook >= 480 &&
                (dark || seen.none { it.kind.vehicle && RoadGeometry.inPath(it) })
            val hints = if (closer) {
                lastCloseLook = now
                runCatching { det.closer(upright,seen,settings.hoodLine) }.getOrDefault(emptyList())
            } else emptyList()
            if (!running || stopping || !DashHealth.fresh(System.currentTimeMillis(),now)) return@read
            val long = maxOf(upright.width, upright.height)
            val f = RoadGeometry.focalPx(long, focalMm, sensorLongMm)
            val l = lastLoc
            val speed = l?.takeIf { it.hasSpeed() && BlueprintClock.fresh(it.elapsedRealtimeNanos,SystemClock.elapsedRealtimeNanos()) }?.speed
            val v = roadWatch.feed(now, speed, seen, upright.width, f, dark)
            val reader = traceReader
            if (reader != null && quick && cool) {
                val sample = runCatching {
                    reader.read(upright, now, seen.toList(), settings.hoodLine, (speed ?: 0f) >= 3f)
                }.getOrNull()
                main.post {
                    if (reader === traceReader && running && !stopping) TraceDisplay.frame.value = sample
                }
            }
            // Traffic lights: which lamp is lit is read from the pixels in the box.
            val lights = seen.filter { it.kind == RoadKind.TrafficLight }.map { it to TrafficLights.classify(pixelsIn(upright, it)) }
            val sv = signals.feed(now, speed, lights, seen.filter { it.kind == RoadKind.StopSign })
            val r = DashCam.road.value
            DashCam.road.value = r.copy(frames = r.frames + 1, view = v, fovDeg = RoadGeometry.fovDeg(long, f), light = sv.light, stopSign = sv.stopSign, dark=dark,
                hints = if (closer) hints else r.hints.takeIf { now-lastCloseLook in 0L..480L }.orEmpty())
            (v.alert ?: sv.alert)?.let { a -> main.post { if (DashHealth.fresh(System.currentTimeMillis(),now)) warn(a) } }
        }
    }

    /** Up to about 400 pixels from inside [s]'s box, evenly spread. */
    private fun pixelsIn(b: Bitmap, s: Seen): IntArray {
        val x0 = (s.left * b.width).toInt().coerceIn(0, b.width - 1); val x1 = (s.right * b.width).toInt().coerceIn(x0 + 1, b.width)
        val y0 = (s.top * b.height).toInt().coerceIn(0, b.height - 1); val y1 = (s.bottom * b.height).toInt().coerceIn(y0 + 1, b.height)
        val w = x1 - x0; val h = y1 - y0
        val step = maxOf(1, kotlin.math.sqrt(w * h / 400.0).toInt())
        val out = ArrayList<Int>()
        var y = y0; while (y < y1) { var x = x0; while (x < x1) { out += b.getPixel(x, y); x += step }; y += step }
        return out.toIntArray()
    }

    private fun warn(a: RoadAlert) {
        if (!running) return
        val r = DashCam.road.value
        DashCam.road.value = r.copy(alert = a, alertAtMs = System.currentTimeMillis(),
            tooClose = r.tooClose + if (a == RoadAlert.TooClose) 1 else 0, brakes = r.brakes + if (a == RoadAlert.Brake) 1 else 0, moved = r.moved + if (a == RoadAlert.TrafficMoved) 1 else 0,
            greens = r.greens + if (a == RoadAlert.LightGreen) 1 else 0)
        runCatching {
            when (a) {
                RoadAlert.Brake -> tone?.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 700)
                RoadAlert.TooClose -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
                RoadAlert.TrafficMoved -> tone?.startTone(ToneGenerator.TONE_PROP_ACK, 300)
                RoadAlert.LightGreen -> tone?.startTone(ToneGenerator.TONE_PROP_ACK, 300)
            }
        }
        when (a) { RoadAlert.Brake -> noteHere(RoadEventKind.BrakeWarning, System.currentTimeMillis()); RoadAlert.TooClose -> noteHere(RoadEventKind.TooClose, System.currentTimeMillis()); else -> {} }
        if (ttsReady) main.postDelayed({ runCatching { tts?.speak(a.say, TextToSpeech.QUEUE_FLUSH, null, "road") } }, if (a == RoadAlert.Brake) 750 else 350)
        if (a == RoadAlert.Brake && settings.keepNearMiss) keep("Near miss (braking warning)")
    }

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = android.graphics.Typeface.MONOSPACE }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; typeface = android.graphics.Typeface.MONOSPACE }

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /**
     * Draws the stamp and what road watch sees, upright in the finished video: the buffer is turned by [rotation] when played,
     * so the drawing is turned back.
     */
    private fun drawOverlay(canvas: Canvas, crop: android.graphics.Rect, rotation: Int) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val swap = rotation % 180 != 0
        val w = if (swap) crop.height() else crop.width(); val h = if (swap) crop.width() else crop.height()
        if (settings.stamp) drawStamp(canvas, crop, rotation, w, h)
        if (settings.watch && settings.boxes) drawRoad(canvas, crop, rotation, w, h)
    }

    /** Boxes round what road watch found (the car ahead brighter, with its distance), and a warning while it is fresh. */
    private fun drawRoad(canvas: Canvas, crop: android.graphics.Rect, rotation: Int, w: Int, h: Int) {
        val r = DashCam.road.value
        val v = r.view?.takeIf { System.currentTimeMillis() - it.atMs in 0L until 800L } ?: return
        canvas.save()
        canvas.rotate(-rotation.toFloat(), crop.exactCenterX(), crop.exactCenterY())
        val x0 = crop.exactCenterX() - w / 2f; val y0 = crop.exactCenterY() - h / 2f
        val size = h * 0.03f
        text.textSize = size; edge.textSize = size; edge.strokeWidth = size * 0.16f
        v.seen.forEach { s ->
            val lead = v.lead?.box == s
            boxPaint.color = if (!lead) Color.argb(150, 255, 255, 255) else when {
                (v.lead?.gapS ?: 9f) < 1f -> Color.rgb(255, 82, 82)
                (v.lead?.gapS ?: 9f) < 2f -> Color.rgb(255, 196, 0)
                else -> Color.rgb(0, 230, 118)
            }
            boxPaint.strokeWidth = if (lead) size * 0.22f else size * 0.08f
            val rect = RectF(x0 + s.left * w, y0 + s.top * h, x0 + s.right * w, y0 + s.bottom * h)
            canvas.drawRect(rect, boxPaint)
            if (lead) {
                val x = rect.centerX()
                val y = rect.top - size * 0.18f
                canvas.drawLine(x-size*0.6f, y-size*0.45f, x, y, boxPaint)
                canvas.drawLine(x, y, x+size*0.6f, y-size*0.45f, boxPaint)
            }
            if (lead) v.lead?.let { l -> val t = RoadText.distance(l.distanceM, settings.mph); canvas.drawText(t, rect.left, rect.top - size * 0.95f, edge); canvas.drawText(t, rect.left, rect.top - size * 0.95f, text) }
        }
        r.alert?.takeIf { System.currentTimeMillis() - r.alertAtMs < 2_500 }?.let { a ->
            val big = size * 1.8f
            text.textSize = big; edge.textSize = big; edge.strokeWidth = big * 0.16f
            val t = a.say.uppercase(); val tx = crop.exactCenterX() - text.measureText(t) / 2f; val ty = y0 + big * 1.6f
            canvas.drawText(t, tx, ty, edge); canvas.drawText(t, tx, ty, text)
        }
        canvas.restore()
    }

    private fun drawStamp(canvas: Canvas, crop: android.graphics.Rect, rotation: Int, w: Int, h: Int) {
        val l = freshLocation()
        val parts = DriveText.stampLines(System.currentTimeMillis(), l?.takeIf { it.hasSpeed() }?.speed, settings.mph, l?.latitude, l?.longitude,
            l?.takeIf { it.hasBearing() && it.hasSpeed() && it.speed >= 2f }?.bearing) + if (l == null && lastLoc != null) listOf("GPS lost") else emptyList()
        var size = h * 0.034f
        text.textSize = size
        val margin = size * 0.8f
        // One line when it fits (a landscape video); otherwise time and speed above, the place below, smaller if still too wide.
        val lines = if (text.measureText(parts.joinToString("  ")) <= w - 2 * margin) listOf(parts.joinToString("  ")) else parts
        val widest = lines.maxOf { text.measureText(it) }
        if (widest > w - 2 * margin) size *= (w - 2 * margin) / widest
        text.textSize = size; edge.textSize = size; edge.strokeWidth = size * 0.16f
        canvas.save()
        canvas.rotate(-rotation.toFloat(), crop.exactCenterX(), crop.exactCenterY())
        val x = crop.exactCenterX() - w / 2f + margin
        lines.forEachIndexed { i, line ->
            val y = crop.exactCenterY() + h / 2f - size * 0.9f - (lines.size - 1 - i) * size * 1.25f
            canvas.drawText(line, x, y, edge); canvas.drawText(line, x, y, text)
        }
        canvas.restore()
    }

    // Main thread only. Never start a second recorder while CameraX owns the old file.
    private var lastAdvance = 0L
    private var stalled = false
    private val checkProgress = object : Runnable {
        override fun run() {
            val active = recording ?: return
            if (!running || stopping || finished) return
            val now = SystemClock.elapsedRealtime()
            sampleHealth(now)
            if (stalled) {
                fail("Camera did not finish the stalled clip. Check saved clips before resuming.")
                return
            }
            if (now - lastAdvance < 15_000L) {
                main.postDelayed(this, 2_000L)
                return
            }
            stalled = true
            val reason = "Camera stalled at " + DashCam.state.value.recordedMs / 1000 + "s"
            DriveSignal.recordIssue(this@DashCamService, reason)
            DashCam.state.value = DashCam.state.value.copy(recording = false, error = reason)
            main.postDelayed(this, 5_000L)
            runCatching { active.stop() }.onFailure { fail("Could not stop stalled clip") }
        }
    }

    private fun nextClip(sound: Boolean) {
        val vc = capture ?: return
        if (!running || stopping) return
        prune()
        val start = System.currentTimeMillis()
        val file = File(loopDir, DashLoop.name(start)); current = file
        val opts = FileOutputOptions.Builder(file).setDurationLimitMillis(DashLoop.CLIP_MS).apply { freshLocation()?.let { setLocation(it) } }.build()
        val pending = vc.output.prepareRecording(this, opts)
        if (sound) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                fail("Microphone permission lost. Allow microphone access or turn off Record sound.")
                return
            }
            try {
                pending.withAudioEnabled()
            } catch (_: SecurityException) {
                fail("Microphone access denied. Check Record sound in Drive settings.")
                return
            }
        }
        clipNumber++
        stalled = false
        lastAdvance = SystemClock.elapsedRealtime()
        sampleHealth(lastAdvance)
        main.postDelayed(checkProgress, 2_000L)
        android.util.Log.i("DashCam", "Opening clip at elapsedMs=$lastAdvance")
        recording = pending.start(ContextCompat.getMainExecutor(this)) { e ->
            if (!running || finished || current !== file) return@start
            if ((stalled || stopping) && e !is VideoRecordEvent.Finalize) return@start
            when (e) {
                is VideoRecordEvent.Start -> { DashCam.state.value = DashCam.state.value.copy(recording = true, clipStartMs = start, error = if (failures == 0) null else DashCam.state.value.error,
                    recordedMs=0,clipBytes=0,progressMs=SystemClock.elapsedRealtime()); refresh() }
                is VideoRecordEvent.Status -> {
                    val ms = e.recordingStats.recordedDurationNanos / 1_000_000L
                    val state = DashCam.state.value
                    if (running && !stopping && ms > state.recordedMs && (ms-state.recordedMs >= 500 || state.recordedMs == 0L)) {
                        val tick = SystemClock.elapsedRealtime()
                        DashCam.state.value = state.copy(progressMs=tick,recordedMs=ms,clipBytes=e.recordingStats.numBytesRecorded)
                        lastAdvance = tick
                        if (tick-lastBeat >= 10_000) {
                            lastBeat = tick
                            DriveSignal.beat(this)
                        }
                    }
                }
                is VideoRecordEvent.Finalize -> {
                    main.removeCallbacks(checkProgress)
                    android.util.Log.i("DashCam", "Finalize code=${e.error} durationMs=${e.recordingStats.recordedDurationNanos / 1_000_000L} stalled=$stalled")
                    val ok = e.error == VideoRecordEvent.Finalize.ERROR_NONE || e.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
                    if (!ok && e.error != VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA) DashCam.state.value = DashCam.state.value.copy(error = "A clip could not be saved (code ${e.error})")
                    if (!ok && file.length() == 0L) file.delete()
                    keepPending.remove(file.name)?.let { why -> publish(file, why) }
                    // Release the finished recording before the next one opens, and open it on the next turn of the main
                    // loop rather than inside the recorder's own callback, so the recorder has reset first.
                    runCatching { recording?.close() }
                    recording = null
                    if (stopping) finish() else if (running) {
                        if (ok && !stalled) { failures = 0; main.post { continueRecording(sound) } }
                        else {
                            failures++
                            if (!stalled) DriveSignal.recordIssue(this,"Clip ended with camera code ${e.error}")
                            if (failures >= 3) fail(if (stalled) "Recording stopped after repeated camera stalls" else "Recording stopped after three clip failures (code ${e.error})")
                            else {
                                DashCam.state.value = DashCam.state.value.copy(recording=false,error="Clip interrupted · retry $failures of 2")
                                main.postDelayed({ continueRecording(sound) },1000L*failures)
                            }
                        }
                    }
                }
                else -> {}
            }
        }
    }

    /** Removes the oldest clips so the loop fits its size and the phone keeps 1 GB free. Kept clips are already in the gallery. */
    private fun continueRecording(sound: Boolean) {
        if (running && !stopping) runCatching { nextClip(sound) }.onFailure {
            fail("Could not start next clip (${it.javaClass.simpleName})")
        }
    }

    private fun prune() {
        val clips = loopDir.listFiles().orEmpty().mapNotNull { f -> DashLoop.startOf(f.name)?.let { DashLoop.Clip(f.name, it, f.length()) } }
        val free = runCatching { StatFs(loopDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        DashLoop.toDelete(clips, settings.limitGb * 1_000_000_000L, free, current?.name).forEach { File(loopDir, it.name).delete() }
        val left = loopDir.listFiles().orEmpty().filter { DashLoop.startOf(it.name) != null }
        DashCam.state.value = DashCam.state.value.copy(loopBytes = left.sumOf { it.length() }, loopClips = left.size)
    }

    /** Keeps the clips around now: finished ones go to the gallery straight away, the one recording when it is finished. */
    private fun keep(why: String) {
        timeline?.let { feed ->
            val mark = SystemClock.elapsedRealtimeNanos()
            val snapshot = feed.snapshot(mark, 60, "Drive", why, current?.name)
            io.execute {
                runCatching { BlueprintFiles.save(applicationContext, snapshot, null) }.onFailure {
                    main.post { DashCam.state.value = DashCam.state.value.copy(error = "Blueprint could not be saved") }
                }
            }
        }
        val now = System.currentTimeMillis()
        val clips = loopDir.listFiles().orEmpty().mapNotNull { f -> DashLoop.startOf(f.name)?.let { DashLoop.Clip(f.name, it, f.length()) } }
        DashLoop.around(clips, now).forEach { c -> if (c.name == current?.name) keepPending[c.name] = why else publish(File(loopDir, c.name), why) }
        DashCam.state.value = DashCam.state.value.copy(keptJustNow = why)
        main.postDelayed({ DashCam.state.value = DashCam.state.value.copy(keptJustNow = null) }, 6_000)
        refresh()
    }

    private fun publish(file: File, why: String) {
        if (!file.exists() || file.length() == 0L) return
        // Everything here runs on the io thread: any failure must stay here, never take the dash cam down with it.
        runCatching { io.execute { runCatching { publishNow(file, why) }.onFailure { android.util.Log.w("DashCam", "keeping a clip failed", it) } } }
    }

    private fun publishNow(file: File, why: String) {
        run {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Ultimate Dash Cam")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val r = contentResolver
            val uri = runCatching { r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return
            val ok = runCatching { r.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
            if (!ok) { runCatching { r.delete(uri, null, null) }; return }
            r.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            val bytes = file.length()
            file.delete()
            DriveStore.get(this).addKept(KeptClip(uri.toString(), DashLoop.startOf(file.name) ?: System.currentTimeMillis(), bytes, why))
        }
    }

    private val locListener = LocationListener { l ->
        if (!BlueprintClock.fresh(l.elapsedRealtimeNanos, SystemClock.elapsedRealtimeNanos()) ||
            l.elapsedRealtimeNanos <= (lastLoc?.elapsedRealtimeNanos ?: 0L)) return@LocationListener
        lastLoc = l
        timeline?.fix(l)
        val now = System.currentTimeMillis()
        tripLog?.add(TripPoint(now, l.latitude, l.longitude, l.takeIf { it.hasSpeed() }?.speed, if (l.hasAccuracy()) l.accuracy else 50f))
        if (tripLog != null && l.hasAccuracy() && l.accuracy <= 50f) radio.moved(now, l.latitude, l.longitude)
        if (l.hasSpeed()) {
            val before = roadMps ?: l.speed
            roadMps = l.speed
            if (sudden.sample(now, l.speed)) { noteHere(RoadEventKind.SuddenStop, now, mps = before); main.post { if (running) keep("Sudden stop") } }
            detector.onSpeed(now, l.speed)
            // Started by a drive: a long stop with the car gone ends it (the car leaving ends it sooner, from CarLink).
            if (DashCam.startedByDrive && !CarLink.connected) {
                if (l.speed < 1.5f) { if (slowSince < 0) slowSince = now else if (now - slowSince > 10 * 60_000) main.post { end() } } else slowSince = -1
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, locListener, Looper.getMainLooper()) }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.sensor.type == Sensor.TYPE_GRAVITY) { roadBump.gravity(e.values[0], e.values[1], e.values[2]); return }
            val at = System.currentTimeMillis()
            // A speed from more than a few seconds ago says nothing about now (a tunnel, or GPS lost).
            val fresh = lastLoc?.let { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 4_000_000_000L } == true
            roadBump.sample(at, e.values[0], e.values[1], e.values[2], roadMps.takeIf { fresh })?.let { g -> noteHere(RoadEventKind.Bump, at, g) }
            if (bump.sample(System.currentTimeMillis(), e.values[0], e.values[1], e.values[2])) main.post { if (running) keep("Bump") }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun startSensors() {
        val sm = getSystemService(SENSOR_SERVICE) as SensorManager
        if (tripLog != null) sm.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    private fun end() {
        if (!running) { stopSelf(); return }
        if (stopping) return
        stopping = true
        val r = recording
        if (r != null) { r.stop(); main.postDelayed({ finish() }, 5_000) } else finish()
    }

    private var finished = false
    private fun finish() {
        if (finished) return
        finished = true
        running = false
        DriveSignal.dashLive = false; DriveSignal.markDash(this, false)
        saveTrip()
        cleanup()
        DashCam.startedByDrive = false
        DashCam.state.value = DashState(loopBytes = DashCam.state.value.loopBytes, loopClips = DashCam.state.value.loopClips)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Keeps this drive's summary when it went somewhere (not just across a car park). */
    private fun saveTrip() {
        val log = tripLog ?: return
        tripLog = null
        val r = DashCam.road.value
        val t = log.finish(System.currentTimeMillis(), r.tooClose, r.brakes, signals.redWaits, signals.stopSigns)
        val felt = synchronized(road) { road.toList().also { road.clear() } }
        if (t.distanceM < TripLog.MIN_KEEP_M) return
        runCatching { DriveStore.get(this).addTrip(t) }
        runCatching { RoadStore.add(this, felt, radio.count.takeIf { it > 0 }?.let { RoadSignals(t.startMs, it, radio.travelling()) }) }
        if (DriveStore.get(this).settings.value.wifiList) radio.spots { WifiLog.scramble(this, it) }.let { l -> val app = applicationContext; Thread { runCatching { WifiLog.save(app, t.startMs, l) } }.start() }
    }

    // ---- the drive log: what was felt and picked up, with the place, saved with the trip
    private val roadBump = RoadBump()
    @Volatile private var roadMps: Float? = null
    private val road = ArrayList<RoadEvent>()
    private var radio = RoadRadio()
    /** Any of these in what a network says about itself means it asks for a password (or, for OWE, encrypts without one). */
    private val LOCKED = listOf("WPA", "WEP", "RSN", "SAE", "EAP", "OWE", "PSK")
    private fun note(e: RoadEvent) { synchronized(road) { if (road.size < 2_000) road += e } }
    private fun noteHere(kind: RoadEventKind, atMs: Long, strength: Float = 0f, mps: Float? = null) {
        if (tripLog == null) return
        val l = lastLoc?.takeIf { it.hasAccuracy() && it.accuracy <= 40f } ?: return
        note(RoadEvent(kind, atMs, l.latitude, l.longitude, strength, mps ?: l.speed))
    }

    /** Reads the Wi-Fi names the phone already heard while scanning, every 20 s on the road. Joins nothing and sends nothing. */
    private val listenRadio = object : Runnable {
        @SuppressLint("MissingPermission")
        override fun run() {
            if (!running || tripLog == null) return
            if (lastLoc != null) runCatching {
                val wifi = applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
                val now = SystemClock.elapsedRealtime()
                @Suppress("DEPRECATION")
                wifi.scanResults.forEach { r ->
                    // Only names heard just now belong to this place.
                    val age = now - r.timestamp / 1000
                    if (age < 12_000) { val at = System.currentTimeMillis() - age; radio.where(at)?.let { (la, lo) -> radio.seen(at, la, lo, r.BSSID.orEmpty(), r.SSID.orEmpty(), r.level, r.frequency, LOCKED.none { it in r.capabilities.orEmpty() }) } }
                }
                @Suppress("DEPRECATION") runCatching { wifi.startScan() }
            }
            main.postDelayed(this, 20_000)
        }
    }

    private fun cleanup() {
        traceReader = null
        TraceDisplay.frame.value = null
        monitor?.close()
        monitor = null
        timeline?.close()
        timeline = null
        runCatching { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(locListener) }
        runCatching { (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(sensorListener) }
        runCatching { recording?.close() }; recording = null
        runCatching { provider?.unbindAll() }
        runCatching { analysis?.clearAnalyzer() }; analysis = null
        closePreviewFrames()
        runCatching { tts?.shutdown() }; tts = null; ttsReady = false
        runCatching { tone?.release() }; tone = null
        roadDetector?.let { d -> runCatching { detectRun.execute { d.close() } } }; roadDetector = null; triedDetector = false
        DashCam.road.value = DashCam.road.value.copy(on = false, view = null)
        DashCam.frame.value = null
        DashCam.belt.value = BeltCam(); beltSteady.clear()
        pose?.let { m -> runCatching { beltRun.execute { runCatching { m.close() } } } }; pose = null; triedPose = false
        runCatching { overlay?.close() }; overlay = null
        drawThread?.quitSafely(); drawThread = null
        runCatching { wake?.release() }; wake = null
        main.removeCallbacksAndMessages(null)
    }

    private fun fail(message: String) {
        DriveSignal.recordIssue(this,message)
        if (running && DashCam.state.value.clipStartMs > 0) DriveSignal.beat(this)
        getSystemService(NotificationManager::class.java)?.notify(ID + 1, NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Dash cam unavailable").setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message)).setContentIntent(open(this)).setAutoCancel(true).build())
        DashCam.state.value = DashCam.state.value.copy(recording = false, startedMs = 0, error = message)
        running = false
        DriveSignal.dashLive = false
        if (DashCam.state.value.clipStartMs == 0L) DriveSignal.markDash(this,false)
        saveTrip()
        cleanup()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun refresh() { if (running) runCatching { getSystemService(NotificationManager::class.java).notify(ID, notification()) } }

    private fun notification(): Notification {
        val st = DashCam.state.value
        val body = buildString {
            append(when {
                st.listening -> "Silent video · mic listening for chime"
                !st.recording -> "Waiting for camera"
                st.sound -> "Recording picture and sound"
                else -> "Recording picture, no sound"
            })
            append(" · loop ${DriveText.size(st.loopBytes)} of ${settings.limitGb} GB")
            st.keptJustNow?.let { append(" · Kept: $it") }
        }
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setUsesChronometer(true).setWhen(st.startedMs.takeIf { it > 0 } ?: System.currentTimeMillis())
            .setContentTitle(if (st.recording) "Dash cam recording" else "Dash cam starting").setContentText(body).setContentIntent(open(this))
            .addAction(0, "Keep this", PendingIntent.getService(this, 92, Intent(this, DashCamService::class.java).setAction(ACTION_KEEP), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Stop", PendingIntent.getService(this, 93, Intent(this, DashCamService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()
    }

    override fun onDestroy() {
        if (!finished) {
            if (running && !stopping) DriveSignal.recordIssue(this,"Service ended without Stop")
            running = false; DriveSignal.dashLive = false; runCatching { recording?.stop() }; cleanup() }
        DashCam.state.value = DashCam.state.value.copy(recording = false,startedMs=0,listening=false)
        io.shutdown()
        analysisRun.shutdown()
        detectRun.shutdown()
        beltRun.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.ultimate.drive.DASH_START"
        const val ACTION_STOP = "app.ultimate.drive.DASH_STOP"
        const val ACTION_KEEP = "app.ultimate.drive.DASH_KEEP"
        private const val CHANNEL = "dashcam"
        private const val ID = 96
        private const val LIVE_MS = 100L

        fun open(context: Context): PendingIntent = PendingIntent.getActivity(context, 91,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "drive").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

        /** Starts the dash cam. Call only from something you tapped, or from Drive mode on screen. */
        fun start(context: Context, byDrive: Boolean) {
            DashCam.startedByDrive = byDrive
            ContextCompat.startForegroundService(context, Intent(context, DashCamService::class.java).setAction(ACTION_START))
        }

        /** Whether the dash cam is on (recording, or getting the camera ready). */
        val on: Boolean get() = DashCam.state.value.startedMs > 0

        fun stop(context: Context) { if (on) runCatching { context.startService(Intent(context, DashCamService::class.java).setAction(ACTION_STOP)) } }
        fun keep(context: Context) { if (on) runCatching { context.startService(Intent(context, DashCamService::class.java).setAction(ACTION_KEEP)) } }
    }
}


