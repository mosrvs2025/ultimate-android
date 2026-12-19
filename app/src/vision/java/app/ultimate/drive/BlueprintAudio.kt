package app.ultimate.drive

import android.content.Context
import android.media.MediaRecorder
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.File

/** One foreground session. Never block sensor callbacks on disk, even on slow storage. */
@Suppress("DEPRECATION")
internal class BlueprintAudio(private val ctx: Context, private val feed: BlueprintFeed) {
    private val queue = Channel<String>(2048)
    private val mic = MediaRecorder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var media: File
    private lateinit var log: File
    private lateinit var writer: Deferred<Int>
    private var dropped = 0L
    private var started = 0L
    private var running = false
    private var meter: Job? = null

    fun start(onStop: (String) -> Unit) {
        try {
            check(ctx.cacheDir.usableSpace > 128L * 1024 * 1024)
            media = File.createTempFile("scene-", ".m4a", ctx.cacheDir)
            log = File.createTempFile("scene-", ".jsonl", ctx.cacheDir)
            mic.setAudioSource(MediaRecorder.AudioSource.MIC)
            mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mic.setAudioSamplingRate(44100)
            mic.setAudioEncodingBitRate(128000)
            mic.setOutputFile(media.path)
            mic.setOnErrorListener { _, _, _ -> if (running) onStop("Microphone interrupted") }
            mic.prepare()
            mic.start()
            started = SystemClock.elapsedRealtimeNanos()
            running = true
        } catch (e: Exception) {
            mic.release()
            if (::media.isInitialized) media.delete()
            if (::log.isInitialized) log.delete()
            scope.cancel()
            throw e
        }
        writer = scope.async {
            var n = 0
            log.bufferedWriter().use { out ->
                for (line in queue) {
                    out.appendLine(line)
                    n++
                    if (n % 512 == 0) out.flush()
                }
            }
            n
        }
        feed.streamStart = started
        feed.stream = { if (!queue.trySend(it).isSuccess) dropped++ }
        feed.mark("audio_started", started)
        meter = scope.launch(Dispatchers.Main) {
            while (running) {
                delay(200)
                if (!running) break
                val peak = runCatching { mic.maxAmplitude }.getOrNull()
                if (peak != null) feed.amplitude(peak)
                val problem = when {
                    writer.isCompleted -> "Storage error"
                    dropped > 0 -> "Storage too slow"
                    withContext(Dispatchers.IO) { ctx.cacheDir.usableSpace < 80L * 1024 * 1024 } -> "Storage low"
                    else -> null
                }
                if (problem != null && running) onStop(problem)
            }
        }
    }

    fun finish(reason: String, done: (Result<File>) -> Unit) {
        if (!running) return
        running = false
        meter?.cancel()
        feed.mark("audio_stop")
        feed.stream = null
        feed.streamStart = Long.MIN_VALUE
        queue.close()
        val header = feed.snapshot(started,0,"Audio",reason,includeRows=false).header
            .put("audioRequested",true).put("streamDropped",dropped)
            .put("peakUnit","MediaRecorder relative amplitude, uncalibrated")
        mic.setOnErrorListener(null)
        scope.launch {
            val result = runCatching {
                val ok = try { runCatching { mic.stop() }.isSuccess && media.length() > 0 }
                    finally { mic.release() }
                val n = writer.await()
                check(n > 0)
                header.put("rows",n).put("audioSaved",ok)
                BlueprintFiles.save(ctx, Take(header,emptyList()), if (ok) media else null, log)
            }
            writer.join()
            log.delete()
            media.delete()
            withContext(Dispatchers.Main) { done(result) }
            scope.cancel()
        }
    }
}
