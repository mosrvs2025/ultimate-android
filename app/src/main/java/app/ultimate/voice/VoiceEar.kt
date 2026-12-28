package app.ultimate.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

/** Knows when you started and stopped talking, over whatever noise there is: in a car the floor is high, so it is measured. Pure. */
class Endpoint(private val quietMs: Long = 900, private val giveUpMs: Long = 6_000, private val mostMs: Long = 15_000) {
    enum class Now { Waiting, Talking, Done, Nothing }
    private var floor = Float.NaN; private var at = 0L; private var talked = 0L; private var last = 0L
    var now = Now.Waiting; private set

    /** [db] is how loud the last [ms] were (0 is as loud as it gets). */
    fun hear(db: Float, ms: Long): Now {
        at += ms
        if (now == Now.Done || now == Now.Nothing) return now
        // The floor falls at once and rises slowly, so talking doesn't become the floor.
        floor = if (floor.isNaN()) db else if (db < floor) db + (floor - db) * 0.5f else floor + minOf(db - floor, 1f) * 0.02f
        val voice = db > floor + 9f && db > -58f
        if (voice) { talked += ms; last = at }
        now = when {
            now == Now.Waiting && talked >= 120 -> Now.Talking
            now == Now.Waiting && at >= giveUpMs -> Now.Nothing
            now == Now.Talking && (at - last >= quietMs || at >= mostMs) -> Now.Done
            else -> now
        }
        return now
    }
}

/**
 * Hears one request with the phone's own on-device speech recognition. Where Android can take it (13 and newer) the sound comes from our own
 * recording, handed over through a pipe: then the dash cam keeps its sound while you talk, and nothing but this phone hears it.
 */
class VoiceEar(private val context: Context, private val onLevel: (Float) -> Unit, private val onPart: (String) -> Unit, private val onEnd: (Result) -> Unit) {
    sealed interface Result {
        /** [all]: what else it could have been, best first. */
        data class Heard(val text: String, val all: List<String>) : Result
        data object Nothing : Result
        data class Failed(val why: String) : Result
        /** You spoke, but this phone's recogniser doesn't take our recording. From now on it listens by itself. */
        data object Again : Result
    }

    private val main = Handler(Looper.getMainLooper())
    /** You stopped talking; the words are still being worked out. */ var onHush: () -> Unit = {}
    private var recognizer: SpeechRecognizer? = null
    private var pipe: ParcelFileDescriptor? = null
    @Volatile private var feeding = false
    private var over = false
    private var part = ""
    @Volatile private var talked = false
    private var fed = false; private var lead: ShortArray? = null; private var wait = 6_000L
    private val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)

    /** [ownVoiceTyping]: use the phone's usual voice typing, which may use the internet. Only after you chose that. */
    /** [lead] is what was already heard of you, and [wait] how long it waits for you to begin. */
    fun start(ownVoiceTyping: Boolean, lead: ShortArray? = null, wait: Long = 6_000) {
        this.lead = lead; this.wait = wait
        val local = onDevice(context)
        if (!local && !ownVoiceTyping) return end(Result.Failed(NEEDS))
        if (!local && !SpeechRecognizer.isRecognitionAvailable(context)) return end(Result.Failed("This phone has no speech recognition."))
        val r = runCatching { if (local && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context) }.getOrElse { return end(Result.Failed("Speech recognition didn't start.")) }
        recognizer = r
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag()).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle) { val all = words(b); end(if (all.isEmpty()) (if (part.isBlank()) Result.Nothing else Result.Heard(part, listOf(part))) else Result.Heard(all[0], all)) }
            override fun onPartialResults(b: Bundle?) { words(b).firstOrNull()?.let { if (!over) { part = it; onPart(it) } } }
            override fun onRmsChanged(db: Float) { if (!feeding) onLevel(((db + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onError(e: Int) = when (e) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> end(if (part.isBlank()) Result.Nothing else Result.Heard(part, listOf(part)))
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> {
                    if (Build.VERSION.SDK_INT >= 33) runCatching { r.triggerModelDownload(i) }
                    end(Result.Failed("Speech for ${Locale.getDefault().displayLanguage} isn't on this phone yet. Android has been asked to get it. Try again in a few minutes."))
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> end(Result.Failed("The microphone isn't allowed yet."))
                else -> end(Result.Failed("Speech recognition stopped (error $e). Try again."))
            }
            override fun onReadyForSpeech(b: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(b: ByteArray?) = Unit
            override fun onEndOfSpeech() { if (!over && part.isNotBlank()) onHush() }
            override fun onEvent(t: Int, b: Bundle?) = Unit
        })
        if (local && Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("directMic", false)) feed(i)
        runCatching { r.startListening(i) }.onFailure { end(Result.Failed("Speech recognition didn't start.")) }
        main.postDelayed(late, 22_000)
    }

    private val late = Runnable { if (!over) end(if (part.isBlank()) Result.Nothing else Result.Heard(part, listOf(part))) }
    private fun words(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().map { it.trim() }.filter { it.isNotEmpty() }

    @SuppressLint("MissingPermission")
    private fun feed(i: Intent) {
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE / 5)
        val mic = runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2) }.getOrNull()
        if (mic == null || mic.state != AudioRecord.STATE_INITIALIZED) { mic?.release(); return }
        val (read, write) = ParcelFileDescriptor.createPipe()
        pipe = read; feeding = true; fed = true
        i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
        Thread({
            val end = Endpoint(giveUpMs = wait); val buf = ShortArray(RATE / 20); val bytes = ByteArray(buf.size * 2)
            runCatching {
                mic.startRecording()
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                    lead?.let { l -> var o = 0; while (o < l.size) { val n = minOf(buf.size, l.size - o); for (k in 0 until n) { val v = l[o + k].toInt(); bytes[k * 2] = v.toByte(); bytes[k * 2 + 1] = (v shr 8).toByte() }; out.write(bytes, 0, n * 2); if (end.hear(Listener.loud(l, n, o), n * 1000L / RATE) == Endpoint.Now.Talking) talked = true; o += n } }
                    while (feeding) {
                        val n = mic.read(buf, 0, buf.size); if (n <= 0) break
                        var sum = 0.0
                        for (k in 0 until n) { val v = buf[k].toInt(); sum += v.toDouble() * v; bytes[k * 2] = v.toByte(); bytes[k * 2 + 1] = (v shr 8).toByte() }
                        out.write(bytes, 0, n * 2)
                        val db = (20 * log10(sqrt(sum / n) / 32768 + 1e-6)).toFloat()
                        main.post { if (!over) onLevel(((db + 55f) / 40f).coerceIn(0f, 1f)) }
                        // Closing the pipe is what tells the recogniser you're done.
                        val s = end.hear(db, n * 1000L / RATE); if (s == Endpoint.Now.Talking) talked = true; if (s == Endpoint.Now.Done) main.post { if (!over) onHush() }; if (s == Endpoint.Now.Done || s == Endpoint.Now.Nothing) break
                    }
                }
            }
            feeding = false; runCatching { mic.stop() }; mic.release()
        }, "voice-ear").start()
    }

    /** You tapped the microphone: that was all. */
    fun done() { if (feeding) feeding = false else runCatching { recognizer?.stopListening() } }

    private fun end(r: Result) {
        if (over) return
        over = true; close()
        val deaf = fed && talked && r !is Result.Heard && (r as? Result.Failed)?.why?.contains("Android has been asked") != true
        if (deaf) prefs.edit().putBoolean("directMic", true).apply()
        main.post { onEnd(if (deaf) Result.Again else r) }
    }
    fun cancel() { over = true; close() }
    private fun close() { feeding = false; main.removeCallbacks(late); recognizer?.let { r -> runCatching { r.cancel() }; runCatching { r.destroy() } }; recognizer = null; runCatching { pipe?.close() }; pipe = null }

    companion object {
        private const val RATE = 16_000
        const val NEEDS = "This phone can't recognise speech by itself yet. Its usual voice typing works too, but may use the internet."
        fun onDevice(c: Context) = Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(c) }.getOrDefault(false)
    }
}
