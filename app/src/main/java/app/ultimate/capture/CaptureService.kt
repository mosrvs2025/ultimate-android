package app.ultimate.capture

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalPersistentRecording
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.ultimate.MainActivity
import app.ultimate.R
import app.ultimate.drive.DriveSignal
import app.ultimate.player.PlayerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Records the screen, or films with the camera while the screen is off or another app is open. Its notification is there from the first
 * second to the last, with Pause and Stop on it, also on the lock screen; where it can't be shown, the camera doesn't film. Android adds
 * its own green dot. It starts only after your tap or your words, and never by itself.
 */
class CaptureService : LifecycleService() {
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var tape: ScreenTape? = null
    private var recording: Recording? = null
    private var provider: ProcessCameraProvider? = null
    private var target: Uri? = null
    private var file: ParcelFileDescriptor? = null
    private var ticking: Job? = null
    private var face: FaceBubble? = null
    private var ink: ScreenInk? = null
    private var wake: PowerManager.WakeLock? = null
    private var ending = false
    private var why: String? = null
    private var look = CaptureLook()
    private var rolledAt = 0L
    private var keeping = false

    private val locked = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { finish(tidy = false, if (Capture.state.value.rewind) null else "You locked the phone, so it was saved") } }
    private var watching = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val st = Capture.state.value
        when (intent?.action) {
            SCREEN -> if (!st.busy) screen(intent)
            FILM -> if (!st.busy) film()
            PAUSE -> if (st.phase == Phase.Rolling) { tape?.pause(); recording?.pause(); Capture.level.value = 0f; put(Capture.state.value.copy(phase = Phase.Paused)) }
            RESUME -> if (st.phase == Phase.Paused) { tape?.resume(); recording?.resume(); put(Capture.state.value.copy(phase = Phase.Rolling)) }
            KEEP -> if (st.rewind && st.phase == Phase.Rolling) keepBack(intent.getBooleanExtra(TIDY, false))
            STOP -> if (st.busy) finish(intent.getBooleanExtra(TIDY, false), null) else stopSelf()
            else -> if (!st.busy) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun put(s: CaptureState) { Capture.state.value = s; if (s.busy) runCatching { getSystemService(NotificationManager::class.java).notify(ID, card(s)) } }

    /** In front of everything else: Android wants the notification up before it hands over the screen or the camera. */
    private fun show(types: Int, s: CaptureState): Boolean {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Recording the screen or filming", NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        Capture.state.value = s
        return runCatching { ServiceCompat.startForeground(this, ID, card(s), types) }.isSuccess
    }

    private fun screen(intent: Intent) {
        look = Capture.look(this)
        val data = IntentCompat.getParcelableExtra(intent, DATA, Intent::class.java); val code = intent.getIntExtra(CODE, Activity.RESULT_CANCELED)
        val ears = has(Manifest.permission.RECORD_AUDIO); val hear = if (ears) look.hear else Hear.Nothing
        val rewind = intent.getBooleanExtra(REWIND, false)
        val bubble = !rewind && look.face && has(Manifest.permission.CAMERA) && Settings.canDrawOverlays(this) && !DriveSignal.dashLive
        val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or if (Build.VERSION.SDK_INT < 30) 0 else (if (hear.mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0) or (if (bubble) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        if (!show(types, CaptureState(Phase.Count, Mode.Screen, left = COUNT, hears = hear != Hear.Nothing, rewind = rewind, back = look.back)) || data == null || code != Activity.RESULT_OK) { fail("Android didn't let it record the screen"); return }
        val p = runCatching { getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data) }.getOrNull() ?: run { fail("Android didn't let it record the screen"); return }
        projection = p
        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { finish(tidy = true, null) } }, main)
        ContextCompat.registerReceiver(this, locked, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED); watching = true
        if (look.taps) Taps.start(this)
        if (bubble) face = FaceBubble(this, this).also { it.show() }
        lifecycleScope.launch {
            if (!rewind) for (n in COUNT downTo 1) { put(Capture.state.value.copy(left = n)); delay(1_000) }
            if (ending) return@launch
            runCatching { if (rewind) wait(p, hear) else roll(p, hear) }.onFailure { finish(false, "It couldn't start: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    private fun roll(p: MediaProjection, hear: Hear) {
        if (free() < LEAST) { finish(false, "There's too little space left on the phone"); return }
        @Suppress("DEPRECATION") val m = DisplayMetrics().also { getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it) }
        val (w, h) = ScreenTape.fit(m.widthPixels, m.heightPixels, look.sharp.short)
        val uri = checkNotNull(contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Capture.values(Mode.Screen).apply { put(MediaStore.MediaColumns.IS_PENDING, 1) })) { "the gallery took no file" }; target = uri
        val fd = checkNotNull(contentResolver.openFileDescriptor(uri, "rw")) { "the gallery took no file" }; file = fd
        val t = ScreenTape(p, fd.fileDescriptor, w, h, m.densityDpi, if (look.smooth) 60 else 30, hear, { Capture.level.value = it }) { msg -> main.post { finish(false, msg) } }
        tape = t; t.start(); rolling(if (t.deaf) "Android kept one of the sounds back" else null) { t.length() }
        if (look.pen) ink = ScreenInk(this).also { it.show() }
    }

    /** Rewind: the same recorder, but into memory. Nothing is written until you save. */
    private fun wait(p: MediaProjection, hear: Hear) {
        @Suppress("DEPRECATION") val m = DisplayMetrics().also { getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it) }
        val (w, h) = ScreenTape.fit(m.widthPixels, m.heightPixels, look.sharp.short)
        val t = ScreenTape(p, null, w, h, m.densityDpi, if (look.smooth) 60 else 30, hear, { Capture.level.value = it }, look.back) { msg -> main.post { finish(false, msg) } }
        tape = t; t.start(); rolling(if (t.deaf) "Android kept one of the sounds back" else null) { t.held() }
        android.widget.Toast.makeText(this, "Rewind is on. Save the last ${Rewind.says(look.back)} any time", android.widget.Toast.LENGTH_LONG).show()
    }

    private fun keepBack(tidy: Boolean) {
        val t = tape ?: return; if (keeping) return
        if (free() < LEAST) { android.widget.Toast.makeText(this, "There's too little space left on the phone", android.widget.Toast.LENGTH_LONG).show(); return }
        keeping = true
        lifecycleScope.launch {
            val (uri, ms) = withContext(Dispatchers.IO) {
                val u = runCatching { contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Capture.values(Mode.Screen).apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }) }.getOrNull()
                val long = if (u == null) 0L else runCatching { contentResolver.openFileDescriptor(u, "rw")!!.use { t.save(it.fileDescriptor, look.back, tidy && look.tidy) } }.getOrDefault(0L)
                if (u != null) runCatching { if (long > 0) contentResolver.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) else contentResolver.delete(u, null, null) }
                u to long
            }
            keeping = false
            if (uri == null || ms <= 0) { android.widget.Toast.makeText(this@CaptureService, "Nothing to save yet. Try again in a moment", android.widget.Toast.LENGTH_LONG).show(); return@launch }
            app.ultimate.orb.Fresh.did(this@CaptureService, "rewind"); Capture.saved.value++; buzz(40, 80, 40); ready(uri, Mode.Screen, ms, null)
            Capture.state.value.let { if (it.rewind && it.busy) put(it.copy(kept = it.kept + 1)) }
        }
    }

    private fun rolling(note: String?, ms: (() -> Long)?) {
        if (!Capture.state.value.rewind) app.ultimate.orb.Fresh.did(this, "capture"); buzz(60); rolledAt = System.currentTimeMillis(); put(Capture.state.value.copy(phase = Phase.Rolling, left = 0, note = note))
        ticking = lifecycleScope.launch {
            var n = 0
            while (true) {
                delay(250); if (ms != null && Capture.state.value.phase == Phase.Rolling) Capture.state.value = Capture.state.value.copy(ms = ms())
                if (++n % 40 == 0 && !Capture.state.value.rewind && free() < LEAST) { finish(false, "The phone is nearly full, so it was saved"); break }
            }
        }
    }

    private fun film() {
        look = Capture.look(this)
        val sound = look.cameraSound && has(Manifest.permission.RECORD_AUDIO)
        val types = if (Build.VERSION.SDK_INT < 30) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or if (sound) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        if (!has(Manifest.permission.CAMERA)) { fail("Allow the camera first"); return }
        if (!show(types, CaptureState(Phase.Count, Mode.Camera, hears = sound))) { fail("Android didn't let it film from here. Open Capture and tap the button"); return }
        // It never films where its notification can't be seen.
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) { fail("Turn on notifications for Ultimate: one always shows while it films"); return }
        if (DriveSignal.dashLive) { fail("The dash cam is using the camera"); return }
        if (free() < LEAST) { fail("There's too little space left on the phone"); return }
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultimate:capture").apply { setReferenceCounted(false); acquire(8 * 60 * 60_000L) }
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (ending) return@addListener
            runCatching { future.get().let { provider = it; camera(it, sound) } }.onFailure { finish(false, "The camera wouldn't start: ${it.message ?: it.javaClass.simpleName}") }
        }, ContextCompat.getMainExecutor(this))
    }

    @SuppressLint("MissingPermission") @OptIn(ExperimentalPersistentRecording::class)
    private fun camera(p: ProcessCameraProvider, sound: Boolean) {
        val q = when (look.cameraSharp) { Sharp.Full -> Quality.UHD; Sharp.Normal -> Quality.FHD; Sharp.Small -> Quality.HD }
        val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build()
        val turn = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val vc = VideoCapture.Builder(recorder).setTargetRotation(turn).build()
        p.unbindAll(); p.bindToLifecycle(this, if (look.front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, vc)
        val to = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(Capture.values(Mode.Camera)).build()
        recording = recorder.prepareRecording(this, to).apply { if (sound) withAudioEnabled() }.start(ContextCompat.getMainExecutor(this)) { e ->
            when (e) {
                is VideoRecordEvent.Start -> if (!ending) rolling(null, null)
                is VideoRecordEvent.Status -> if (Capture.state.value.phase == Phase.Rolling) {
                    Capture.state.value = Capture.state.value.copy(ms = e.recordingStats.recordedDurationNanos / 1_000_000)
                    Capture.level.value = if (sound) (e.recordingStats.audioStats.audioAmplitude * 2.5).toFloat().coerceIn(0f, 1f) else 0f
                }
                is VideoRecordEvent.Finalize -> {
                    // A full phone or a camera that was taken away still leaves everything filmed until then.
                    val ok = e.outputResults.outputUri != Uri.EMPTY && e.error != VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA && (!e.hasError() || e.recordingStats.recordedDurationNanos > 0)
                    if (!ending) why = "The camera was taken by another app, so it was saved"
                    ending = true; done(if (ok) e.outputResults.outputUri else null, e.recordingStats.recordedDurationNanos / 1_000_000)
                }
            }
        }
    }

    private fun finish(tidy: Boolean, because: String?) {
        if (ending) return
        ending = true; why = because; ticking?.cancel(); face?.hide(); face = null; ink?.hide(); ink = null; Taps.stop()
        val st = Capture.state.value; put(st.copy(phase = Phase.Saving))
        val t = tape; val r = recording
        when {
            r != null -> r.stop()
            t != null -> lifecycleScope.launch {
                val ms = t.length(); val cut = tidy && look.tidy
                val ok = withContext(Dispatchers.IO) { t.stop(cut).also { runCatching { file?.close() } } }
                val uri = target
                if (uri != null) if (ok) runCatching { contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) } else runCatching { contentResolver.delete(uri, null, null) }
                done(uri?.takeIf { ok }, ms, quiet = st.rewind)
            }
            else -> { target?.let { runCatching { file?.close() }; runCatching { contentResolver.delete(it, null, null) } }; done(null, 0, quiet = because == null) }
        }
    }

    private fun fail(msg: String) { ending = true; Taps.stop(); why = msg; done(null, 0) }

    private fun done(uri: Uri?, ms: Long, quiet: Boolean = false) {
        val mode = Capture.state.value.mode; Capture.level.value = 0f
        val msg = why ?: if (uri == null && !quiet) "Nothing was recorded" else null
        if (uri != null) { Capture.saved.value++; buzz(40, 80, 40) }
        // Told apart from the running one, so it stays after the recorder is gone.
        if (uri != null) ready(uri, mode, ms, msg) else if (msg != null) android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
        Capture.state.value = CaptureState(mode = mode, note = msg)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private fun weight(uri: Uri): String? = runCatching { contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull()?.takeIf { it > 0 }?.let(CaptureMath::size)
    private fun free() = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(Long.MAX_VALUE)
    private fun buzz(vararg ms: Long) { runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0) + ms, -1)) } }

    private fun self(action: String, code: Int, tidy: Boolean = false) = PendingIntent.getService(this, code, Intent(this, CaptureService::class.java).setAction(action).putExtra(TIDY, tidy), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun card(s: CaptureState): Notification {
        val film = s.mode == Mode.Camera; val paused = s.phase == Phase.Paused
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_recorder).setColor(0xFFE5484D.toInt()).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(when (s.phase) { Phase.Count -> if (film) "Getting the camera ready" else "Recording in ${s.left}"; Phase.Paused -> "Paused at ${CaptureMath.clock(s.ms)}"; Phase.Saving -> "Saving"; else -> if (s.rewind) "Rewind is on" else if (film) "Filming" else "Recording your screen" })
            .setContentText(if (s.rewind) "The last ${Rewind.says(s.back)} wait in memory. Nothing is saved until you tap Save" else if (film) (if (s.hears) "Picture and sound. You can lock the phone" else "Picture, no sound. You can lock the phone") else "Lock the phone or tap Stop to save it")
            .setUsesChronometer(s.phase == Phase.Rolling && !s.rewind).setShowWhen(s.phase == Phase.Rolling && !s.rewind).setWhen(System.currentTimeMillis() - s.ms)
            .setContentIntent(PendingIntent.getActivity(this, 131, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "capture").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
            .apply { if (s.rewind) { if (s.phase == Phase.Rolling) addAction(0, "Save the last ${Rewind.says(s.back)}", self(KEEP, 138, tidy = true)); addAction(0, "Turn off", self(STOP, 133)); return@apply }; if (s.phase == Phase.Rolling || paused) addAction(0, if (paused) "Go on" else "Pause", self(if (paused) RESUME else PAUSE, 132)); if (s.phase != Phase.Saving) addAction(0, "Stop", self(STOP, 133, tidy = true)) }.build()
    }

    private fun ready(uri: Uri, mode: Mode, ms: Long, note: String?) {
        val nm = getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel(READY, "Finished recordings", NotificationManager.IMPORTANCE_DEFAULT))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val n = NotificationCompat.Builder(this, READY).setSmallIcon(R.drawable.ic_stat_recorder).setAutoCancel(true).setContentTitle(if (mode == Mode.Screen) "Your screen recording is ready" else "Your video is ready")
            .setContentText(listOfNotNull(CaptureMath.clock(ms), weight(uri), note ?: "Tap to watch it").joinToString(". ")).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(this, 134, play(this, uri), flags)).addAction(0, "Share", PendingIntent.getActivity(this, 135, share(uri), flags)).apply { if (mode == Mode.Camera) addAction(0, "Make smaller", PendingIntent.getActivity(this@CaptureService, 136, shrink(this@CaptureService, uri), flags)) }
        runCatching { nm.notify(READY_ID, n.build()) }
    }

    override fun onDestroy() {
        ticking?.cancel(); face?.hide(); ink?.hide(); Taps.stop(); if (watching) runCatching { unregisterReceiver(locked) }
        if (!ending) { ending = true; recording?.stop(); tape?.let { t -> Thread { t.stop(false); runCatching { file?.close() }; target?.let { u -> runCatching { contentResolver.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) } } }.start() } }
        runCatching { projection?.stop() }; runCatching { provider?.unbindAll() }; runCatching { wake?.release() }
        if (Capture.state.value.busy) Capture.state.value = CaptureState(mode = Capture.state.value.mode)
        super.onDestroy()
    }

    companion object {
        const val SCREEN = "app.ultimate.capture.SCREEN"; const val FILM = "app.ultimate.capture.FILM"; const val STOP = "app.ultimate.capture.STOP"; const val PAUSE = "app.ultimate.capture.PAUSE"; const val RESUME = "app.ultimate.capture.RESUME"
        /** Saves what Rewind has. */ const val KEEP = "app.ultimate.capture.KEEP"; const val REWIND = "rewind"
        const val CODE = "code"; const val DATA = "data"; const val TIDY = "tidy"; const val COUNT = 3
        private const val CHANNEL = "capture"; private const val READY = "capture_ready"; private const val ID = 130; private const val READY_ID = 137
        private const val LEAST = 400_000_000L

        fun play(c: Context, uri: Uri): Intent = Intent(Intent.ACTION_VIEW).setClass(c, PlayerActivity::class.java).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun share(uri: Uri): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun shrink(c: Context, uri: Uri): Intent = Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "squeeze").putParcelableArrayListExtra(MainActivity.EXTRA_FILES, arrayListOf(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
