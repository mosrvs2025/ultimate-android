package app.ultimate.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.ultimate.ask.AskAnswer

/** What an answer sounds like: shorter than it looks, and without the marks that are only for the eye. Pure. */
object VoiceWords {
    fun of(a: AskAnswer, rows: Int = 2): String = of(a.title, a.detail, a.rows.take(rows).map { listOf(it.title, it.sub).filter(String::isNotBlank).joinToString(", ") })
    fun of(title: String, detail: String = "", rows: List<String> = emptyList()): String =
        (listOf(title, detail) + rows).map(::plain).filter { it.isNotBlank() }.joinToString(". ") { it.trimEnd('.', ',', ' ') }.let { if (it.isEmpty() || it.last() in "?!") it else "$it." }.take(420)
    fun plain(t: String) = t.replace(Regex("https?://\\S+"), "a link").replace("›", "").replace(Regex(" ?[·•|] ?"), ", ").replace(Regex("[\\p{So}\\p{Cn}\\uFE0F\\u200D]"), " ")
        .replace(Regex("(\\d) ?mi\\b"), "$1 miles").replace(Regex("(\\d) ?km\\b"), "$1 kilometers").replace(Regex("(\\d) ?mph\\b"), "$1 miles an hour").replace(Regex("(\\d) ?min\\b"), "$1 minutes").replace(Regex("(\\d) ?h\\b"), "$1 hours")
        .replace(Regex("\\b1 (miles|minutes|hours|kilometers)\\b")) { "1 " + it.groupValues[1].dropLast(1) }.replace(Regex("\\s+"), " ").replace(" ,", ",").trim(' ', ',')
}

/** Says things aloud with the phone's own voice, over quieter music. It outlives the pop-up, so it can finish a sentence after that closes. */
class VoiceMouth private constructor(private val app: Context) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var next: Triple<String, Float, () -> Unit>? = null
    private var after: (() -> Unit)? = null
    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val duck = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(how).build()
    private val rest = Runnable { tts?.shutdown(); tts = null; ready = false }

    fun warm() {
        main.removeCallbacks(rest)
        if (tts != null) return
        tts = TextToSpeech(app) { ok -> main.post { ready = ok == TextToSpeech.SUCCESS; val n = next; next = null; if (n != null) { if (ready) say(n.first, n.second, n.third) else n.third() } } }.apply {
            setAudioAttributes(how)
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) { main.post(::finished) }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post(::finished) }
            })
        }
    }

    /** Whether it is talking right now. */
    val speaking = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** [pitch] above 1 is a smaller voice. */
    fun say(text: String, pitch: Float = 1f, then: () -> Unit = {}) {
        warm()
        if (!ready) { next = Triple(text, pitch, then); return }
        tts?.setPitch(pitch)
        audio.requestAudioFocus(duck); after = then
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "helper") != TextToSpeech.SUCCESS) finished() else speaking.value = true
    }

    fun hush() { next = null; after = null; runCatching { tts?.stop() }; finished() }
    private fun finished() { speaking.value = false; audio.abandonAudioFocusRequest(duck); val a = after; after = null; main.removeCallbacks(rest); main.postDelayed(rest, 60_000); a?.invoke() }

    companion object { @Volatile private var one: VoiceMouth? = null; fun get(c: Context) = one ?: synchronized(this) { one ?: VoiceMouth(c.applicationContext).also { one = it } } }
}
