package app.ultimate.drive

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.*
import java.io.File

internal class BlueprintCamera(private val context: Context, val feed: BlueprintFeed) {
    companion object { @Volatile var active = false }
    private val main = ContextCompat.getMainExecutor(context)
    private val app = context.applicationContext
    private var provider: ProcessCameraProvider? = null
    private var photo: ImageCapture? = null
    private var video: VideoCapture<Recorder>? = null
    private var preview: Preview? = null
    private var recording: Recording? = null
    private var generation = 0
    var ready by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var filming by mutableStateOf(false)
    var status by mutableStateOf("Preparing camera")
    var saved by mutableStateOf<File?>(null)
    var trigger by mutableLongStateOf(0L)
    private fun error(msg: String) { status = msg; busy = false; filming = false }
    fun bind(view: PreviewView, owner: LifecycleOwner, movie: Boolean) {
        unbind()
        if (DashCamService.on) { error("Stop the dash cam to open Blueprint"); return }
        active = true
        val token = generation
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (token != generation) return@addListener
            runCatching {
                val p = future.get()
                provider = p
                val pv = Preview.Builder().build()
                preview = pv
                pv.setSurfaceProvider(view.surfaceProvider)
                if (movie) {
                    val vc = VideoCapture.withOutput(Recorder.Builder().setQualitySelector(
                        QualitySelector.from(Quality.HD,FallbackStrategy.higherQualityOrLowerThan(Quality.HD))
                    ).build())
                    video = vc
                    p.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,pv,vc)
                } else {
                    val ic = ImageCapture.Builder().build()
                    photo = ic
                    p.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,pv,ic)
                }
                ready = true
                status = if (movie) "Ready · up to 60 seconds" else "Ready · photo and recent signals"
            }.onFailure { error("Camera unavailable · close other camera apps or switch modes") }
        },main)
    }
    fun unbind() {
        generation++
        ready = false
        stop()
        listOfNotNull(preview,video,photo).forEach { provider?.unbind(it) }
        preview = null; video = null; photo = null
        active = false
    }
    private var session: BlueprintAudio? = null
    var listening by mutableStateOf(false)
        private set

    fun listen() {
        if (busy || DashCamService.on) return
        begin()
        runCatching {
            val recorder = BlueprintAudio(app,feed)
            recorder.start { finishAudio(it) }
            session = recorder
            active = true
            listening = true
            status = "Recording audio and signals · keep this screen open"
        }.onFailure { error("Cannot record · check microphone and free space") }
    }
    fun finishAudio(reason: String) {
        val recorder = session ?: return
        session = null
        listening = false
        status = "Saving privately…"
        recorder.finish(reason) { result ->
            active = false
            busy = false
            result.onSuccess {
                saved = it
                status = if (File(it,"capture.m4a").exists()) "Saved · $reason" else "Signals saved · audio unavailable"
            }.onFailure { error("Save failed · check storage") }
        }
    }
    fun stop() { finishAudio("Interrupted"); recording?.stop(); filming = false }
    fun begin() {
        trigger = SystemClock.elapsedRealtimeNanos()
        busy = true
        saved = null
        feed.mark("trigger",trigger)
    }
    fun commit(mode: String, file: File? = null, audio: Boolean = false) {
        val snapshot = feed.snapshot(trigger,10,mode,"Manual")
        snapshot.header.put("audioRequested",audio)
        status = "Saving privately…"
        // Finish a user-requested save even if navigation disposes the preview.
        CoroutineScope(Dispatchers.IO).launch {
            val result = runCatching { BlueprintFiles.save(app,snapshot,file) }
            file?.delete()
            withContext(Dispatchers.Main) {
                busy = false
                result.onSuccess { saved = it; status = "Saved · ${snapshot.rows.size} observations" }
                    .onFailure { error("Save failed · check free space and retry") }
            }
        }
    }
    @SuppressLint("MissingPermission")
    fun capture(movie: Boolean, audio: Boolean) {
        if (!ready || busy) return
        begin()
        var temp: File? = null
        runCatching {
            val f = File.createTempFile("blueprint-",if (movie) ".mp4" else ".jpg",app.cacheDir)
            temp = f
            if (!movie) {
                status = "Taking photo…"
                checkNotNull(photo).takePicture(ImageCapture.OutputFileOptions.Builder(f).build(),main,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                            feed.mark("photo_saved")
                            commit("Photo",f)
                        }
                        override fun onError(exception: ImageCaptureException) { f.delete(); error("Photo failed · try again") }
                    })
            } else {
                val opts = FileOutputOptions.Builder(f).setDurationLimitMillis(60000L).build()
                val pending = checkNotNull(video).output.prepareRecording(context,opts)
                status = "Starting video…"
                recording = (if (audio) pending.withAudioEnabled() else pending).start(main) { e ->
                    when(e) {
                        is VideoRecordEvent.Start -> {
                            feed.mark("video_start_callback")
                            filming = true
                            status = if (audio) "Recording · mic on" else "Recording · silent"
                        }
                        is VideoRecordEvent.Finalize -> {
                            filming = false; recording = null
                            feed.mark("video_finalized")
                            if (!e.hasError() || e.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED)
                                commit("Video",f,audio)
                            else { f.delete(); error("Video failed (${e.error}) · try again") }
                        }
                        else -> Unit
                    }
                }
            }
        }.onFailure { temp?.delete(); error("Check permissions and free space") }
    }
}
