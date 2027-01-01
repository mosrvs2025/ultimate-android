package app.ultimate.speech

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.AudioProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Turns speech in any video or audio file into timed text on the phone: with [Ears] when this edition has one, else the phone's own on-device recogniser. Audio is decoded here
 * and handed over through a pipe, so nothing is played aloud and nothing leaves the phone.
 */
class Transcriber(private val context: Context) {
    class Unavailable(message: String) : Exception(message)

    /** Why transcription cannot run on this phone, or null when it can. */
    fun unavailableReason(): String? = when {
        own() != null -> null
        Build.VERSION.SDK_INT < 33 -> "Transcribing needs Android 13 or newer." + offer()
        !onDevice() -> "This phone has no on-device speech recognition. On Samsung, install Speech Recognition and Synthesis from Google, then try again." + offer()
        else -> null
    }

    /** Only an edition that has the ears can offer them. */
    private fun offer() = if (Ears.engine != null) " Or get the ears under Models, and I write it down myself." else ""

    /** Our own recognizer, when it is here for the phone's language. It works on every Android this app runs on. */
    private fun own(): Ears.Engine? = Ears.engine?.takeIf { it.ready(context, Locale.getDefault().language) }

    @androidx.annotation.ChecksSdkIntAtLeast(api = 31)
    private fun onDevice() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    suspend fun transcribe(uri: Uri, startMs: Long = 0, endMs: Long = -1, onProgress: (Float) -> Unit = {}): List<Segment> =
        transcribeLines(uri, startMs, endMs, onProgress = onProgress).map { Segment(it.startMs, it.endMs, it.text) }

    /**
     * The whole of [startMs]..[endMs] (the whole file by default) as timed lines, however long it is. The file is decoded a bounded
     * window at a time ([TranscribePlan]), each window split at its quiet moments, so memory stays flat and nothing is cut off at the
     * end. [onLine] hears each line as soon as it is recognised, so a long job can be saved as it goes and survives being stopped.
     * Cancelling the coroutine stops it between pieces.
     */
    suspend fun transcribeLines(uri: Uri, startMs: Long = 0, endMs: Long = -1, onLine: (Line) -> Unit = {}, onProgress: (Float) -> Unit = {}): List<Line> {
        unavailableReason()?.let { throw Unavailable(it) }
        val engine = own(); val opened = engine?.let { e -> withContext(Dispatchers.Default) { e.open(context, Locale.getDefault().language) } }
        if (opened == null && Build.VERSION.SDK_INT < 33) throw Unavailable("Transcribing needs Android 13 or newer.")
        opened.use { ears -> return written(uri, startMs, endMs, ears, onLine, onProgress) }
    }

    private suspend fun written(uri: Uri, startMs: Long, endMs: Long, ears: Ears.Open?, onLine: (Line) -> Unit, onProgress: (Float) -> Unit): List<Line> {
        val source = withContext(Dispatchers.IO) { AudioProbe.probe(context, uri).audio } ?: throw Unavailable("This file has no sound.")
        val end = if (endMs > 0) minOf(endMs, source.durationMs) else source.durationMs
        val converter = AudioConverter(context)
        val per = (16_000 * Chunker.WINDOW_MS / 1000).toInt()
        val out = mutableListOf<Line>()
        var cursor = startMs
        while (cursor < end) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val windowEnd = minOf(cursor + TranscribePlan.WINDOW_MS, end)
            val decodeEnd = minOf(windowEnd + TranscribePlan.OVERLAP_MS, end)
            val last = decodeEnd >= end
            val windowMs = windowEnd - cursor
            val base = cursor
            val pcm = converter.speechPcm(uri, source, base, decodeEnd, maxMs = decodeEnd - base + 1_000) { onProgress(TranscribePlan.progress(startMs, end, base, windowMs, it * 0.15f)) }
            val chunks = Chunker.split(Chunker.levels(pcm))
            val windowSteps = (windowMs / Chunker.WINDOW_MS).toInt()
            val decodedSteps = ((pcm.size + per - 1) / per).coerceAtLeast(1)
            val (kept, nextStep) = TranscribePlan.keep(chunks, windowSteps, decodedSteps, last)
            kept.forEachIndexed { i, range ->
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val slice = pcm.copyOfRange(range.first * per, minOf(pcm.size, (range.last + 1) * per))
                val (text, confidence) = when { ears != null -> withContext(Dispatchers.Default) { ears.text(slice) } to null
                    Build.VERSION.SDK_INT >= 33 -> recognize(slice)
                    else -> throw Unavailable("Transcribing needs Android 13 or newer.") }
                if (text.isNotBlank()) {
                    val line = Line(base + range.first * Chunker.WINDOW_MS, base + (range.last + 1) * Chunker.WINDOW_MS, text.trim().replaceFirstChar { it.uppercase() }, confidence = confidence)
                    out += line; onLine(line)
                }
                onProgress(TranscribePlan.progress(startMs, end, base, windowMs, 0.15f + 0.85f * (i + 1) / kept.size))
            }
            // The decoder can return a little less than asked near the end of a file: never loop on the same spot.
            val next = base + nextStep * Chunker.WINDOW_MS
            cursor = if (last || next <= base) end else next
        }
        onProgress(1f)
        return out
    }

    @androidx.annotation.RequiresApi(33)
    private suspend fun recognize(pcm: ShortArray): Pair<String, Float?> = withContext(Dispatchers.Main) {
        val (read, write) = ParcelFileDescriptor.createPipe()
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        try {
            suspendCancellableCoroutine { cont ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle) {
                        // The recogniser's own certainty for its best guess, when it gives one (many don't: then it stays unknown, not invented).
                        val score = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()?.takeIf { it in 0f..1f }
                        if (cont.isActive) cont.resume(results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty() to score)
                    }
                    override fun onError(error: Int) {
                        if (!cont.isActive) return
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> cont.resume("" to null)
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> {
                                runCatching { recognizer.triggerModelDownload(intent(read)) }
                                cont.resumeWithException(Unavailable("The speech model for ${Locale.getDefault().displayLanguage} isn't on this phone yet. Android is downloading it; try again in a minute."))
                            }
                            else -> cont.resumeWithException(Unavailable("Speech recognition stopped (error $error)."))
                        }
                    }
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognizer.startListening(intent(read))
                // Feed the audio on a background thread; closing the pipe tells the recogniser the audio has ended.
                Thread {
                    runCatching {
                        ParcelFileDescriptor.AutoCloseOutputStream(write).use { os ->
                            val bytes = ByteArray(pcm.size * 2)
                            for (i in pcm.indices) { bytes[i * 2] = pcm[i].toInt().toByte(); bytes[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte() }
                            os.write(bytes)
                        }
                    }
                }.start()
                cont.invokeOnCancellation { runCatching { recognizer.cancel() } }
            }
        } finally {
            recognizer.destroy()
            runCatching { read.close() }
        }
    }

    @androidx.annotation.RequiresApi(33)
    private fun intent(audio: ParcelFileDescriptor) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16_000)
    }
}
