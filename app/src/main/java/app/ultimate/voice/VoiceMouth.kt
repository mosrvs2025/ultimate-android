package app.ultimate.voice

import app.ultimate.orb.Called
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.ultimate.ask.AskAnswer
import app.ultimate.voice.say.AlfieVoice
import app.ultimate.voice.say.SpeechSounds
import app.ultimate.voice.say.Spoken
import app.ultimate.voice.say.VoiceModel
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** What an answer sounds like: shorter than it looks, and without the marks that are only for the eye. Pure. */
object VoiceWords {
    fun of(a: AskAnswer, rows: Int = 2): String = of(a.title, a.detail, a.rows.take(rows).map { listOf(it.title, it.sub).filter(String::isNotBlank).joinToString(", ") })
    fun of(title: String, detail: String = "", rows: List<String> = emptyList()): String =
        (listOf(title, detail) + rows).map(::plain).filter { it.isNotBlank() }.joinToString(". ") { it.trimEnd('.', ',', ' ') }.let { if (it.isEmpty() || it.last() in "?!") it else "$it." }.take(420)
    fun plain(t: String) = t.replace(Regex("https?://\\S+"), "a link").replace("›", "").replace(Regex(" ?[·•|] ?"), ", ").replace(Regex("[\\p{So}\\p{Cn}\\uFE0F\\u200D]"), " ")
        .replace(Regex("(\\d) ?mi\\b"), "$1 miles").replace(Regex("(\\d) ?km\\b"), "$1 kilometers").replace(Regex("(\\d) ?mph\\b"), "$1 miles an hour").replace(Regex("(\\d) ?min\\b"), "$1 minutes").replace(Regex("(\\d) ?h\\b"), "$1 hours")
        .replace(Regex("\\b1 (miles|minutes|hours|kilometers)\\b")) { "1 " + it.groupValues[1].dropLast(1) }.replace(Regex("\\s+"), " ").replace(" ,", ",").trim(' ', ',')
}

/**
 * Says things aloud in the voice you chose, over quieter music: a recording when there is one, else made on the phone, else with the phone's own voice.
 * It outlives the pop-up, so it can finish a sentence after that closes.
 */
class VoiceMouth private constructor(private val app: Context) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var next: Triple<String, Float, () -> Unit>? = null
    private var after: (() -> Unit)? = null
    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val duck = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(how).build()
    private val model by lazy { VoiceModel.get(app) }
    private val rest = Runnable { tts?.shutdown(); tts = null; ready = false; if (Spoken.has(app)) model.sleep() }
    private var clip: MediaPlayer? = null
    /** Which sentence is being said. An older one that isn't finished yet stops when it sees a new number. */
    @Volatile private var turn = 0

    /** Gets the voice it will answer with ready, while you are still talking. */
    fun warm() { main.removeCallbacks(rest); if (AlfieVoice.chosen(app) != AlfieVoice.Phone && model.speaks) model.wake() else phone() }

    private fun phone() {
        main.removeCallbacks(rest)
        if (tts != null) return
        tts = TextToSpeech(app) { ok -> main.post { ready = ok == TextToSpeech.SUCCESS; val n = next; next = null; if (n != null) { if (ready) phoneSays(n.first, n.second, n.third) else n.third() } } }.apply {
            setAudioAttributes(how)
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) { main.post { if (id == "helper$turn") finished() } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { if (id == "helper$turn") finished() } }
            })
        }
    }

    /** Whether it is talking right now. */
    val speaking = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** [pep] is how lively it sounds, 0 (nearly out of battery) to 1. */
    fun say(text: String, pep: Float = 1f, voice: AlfieVoice = AlfieVoice.chosen(app), then: () -> Unit = {}) {
        stop(); main.removeCallbacks(rest)
        val lively = 0.92f + 0.08f * pep.coerceIn(0f, 1f)
        if (voice != AlfieVoice.Phone) {
            Spoken.find(app, voice, text)?.let { if (recorded(it, lively, then)) return }
            // The voices speak English. Anything in another alphabet is the phone's to say.
            if (model.speaks && text.none { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) { made(text, voice, lively, then); return }
        }
        phoneSays(text, if (voice == AlfieVoice.Phone) 1.15f + 0.3f * pep else voice.pitch * lively, then)
    }

    /** How [v] sounds, from the recordings. */
    fun hear(v: AlfieVoice) = say(if (Called.own) "Oh, you want to play, huh?" else Spoken.HELLO, voice = v)

    private fun begin(then: () -> Unit) { audio.requestAudioFocus(duck); after = then; speaking.value = true }

    private fun recorded(c: Spoken.Clip, lively: Float, then: () -> Unit): Boolean = runCatching {
        val p = MediaPlayer(); clip = p; val me = turn
        p.setAudioAttributes(how)
        app.assets.openFd("voice/lines.pack").use { p.setDataSource(it.fileDescriptor, it.startOffset + c.at, c.size) }
        p.setOnCompletionListener { main.post { if (turn == me) finished() } }; p.setOnErrorListener { _, _, _ -> main.post { if (turn == me) finished() }; true }
        p.prepare(); if (lively < 0.995f) runCatching { p.playbackParams = p.playbackParams.setPitch(lively).setSpeed(lively) }
        begin(then); p.start(); true
    }.getOrElse { runCatching { clip?.release() }; clip = null; false }

    /** Sentence by sentence: the first is said while the next is being made. */
    private fun made(text: String, voice: AlfieVoice, lively: Float, then: () -> Unit) {
        begin(then); val me = turn; val parts = SpeechSounds.split(text); val ready = LinkedBlockingQueue<FloatArray>()
        // An empty one says that was all, or that it didn't work.
        parts.forEach { p -> model.later { if (turn == me) ready.put(runCatching { model.say(p, voice) }.getOrDefault(FloatArray(0))) } }
        thread(name = "alfie-says") {
            var track: AudioTrack? = null; var written = 0
            try {
                for (i in parts.indices) {
                    var a: FloatArray? = null; while (a == null && turn == me) a = ready.poll(200, TimeUnit.MILLISECONDS)
                    if (a == null) return@thread
                    // It couldn't make the first one: the phone's voice says it all instead.
                    if (a.isEmpty()) { if (i == 0) { main.post { if (turn == me) { speaking.value = false; phoneSays(text, voice.pitch, then) } }; return@thread }; continue }
                    val rate = (24_000 * voice.pitch * lively).toInt()
                    val t = track ?: AudioTrack.Builder().setAudioAttributes(how).setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), rate)).build().also { track = it; it.play() }
                    val pause = if (i < parts.lastIndex) FloatArray(rate / 9) else FloatArray(rate / 20); val all = a + pause; var o = 0
                    while (o < all.size && turn == me) { val n = t.write(all, o, minOf(2_048, all.size - o), AudioTrack.WRITE_BLOCKING); if (n <= 0) break; o += n; written += n }
                }
                // What is still in the buffer is heard out.
                track?.let { t -> t.stop(); var still = 0; var last = -1; while (turn == me && t.playbackHeadPosition < written && still < 20) { Thread.sleep(30); val h = t.playbackHeadPosition; still = if (h == last) still + 1 else 0; last = h } }
                main.post { if (turn == me) finished() }
            } catch (_: Exception) { main.post { if (turn == me) finished() } } finally { runCatching { track?.pause(); track?.flush(); track?.release() } }
        }
    }

    private fun phoneSays(text: String, pitch: Float, then: () -> Unit) {
        phone()
        if (!ready) { next = Triple(text, pitch, then); return }
        tts?.setPitch(pitch); begin(then)
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "helper$turn") != TextToSpeech.SUCCESS) finished()
    }

    private fun stop() { turn++; next = null; runCatching { clip?.release() }; clip = null; if (speaking.value) runCatching { tts?.stop() } }
    fun hush() { after = null; stop(); finished() }
    private fun finished() { runCatching { clip?.release() }; clip = null; speaking.value = false; audio.abandonAudioFocusRequest(duck); val a = after; after = null; main.removeCallbacks(rest); main.postDelayed(rest, 60_000); a?.invoke() }

    companion object { @Volatile private var one: VoiceMouth? = null; fun get(c: Context) = one ?: synchronized(this) { one ?: VoiceMouth(c.applicationContext).also { one = it } } }
}
