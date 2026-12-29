package app.ultimate.voice.say

import app.ultimate.ai.ModelUse
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** The voices the helper can have. [speed] and [pitch] are as in assets/voice/voices.json: a small voice is made slower and played faster. */
enum class AlfieVoice(val id: String, val label: String, val blurb: String, val speed: Float, val pitch: Float) {
    LittlePuck("littlepuck", "Little Puck", "Small and quick", 0.91f, 1.17f),
    Pip("pip", "Pip", "Small and soft", 0.95f, 1.12f),
    Puck("puck", "Puck", "Upbeat", 1.08f, 1f),
    Bella("bella", "Bella", "Warm and lively", 1.08f, 1f),
    Fable("fable", "Fable", "British storyteller", 1.08f, 1f),
    Phone("phone", "Your phone's", "The voice your phone reads with", 1f, 1f);

    companion object {
        private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("voice", Context.MODE_PRIVATE)
        fun of(id: String?): AlfieVoice = entries.firstOrNull { it.id == id } ?: LittlePuck
        fun chosen(c: Context): AlfieVoice = if (Spoken.has(c)) of(prefs(c).getString("who", null)) else Phone
        fun choose(c: Context, v: AlfieVoice) { app.ultimate.orb.Fresh.did(c, "voice"); prefs(c).edit().putString("who", v.id).apply() }
    }
}

/** What it says most, recorded in every voice, so it answers at once and needs no download. Only in the editions that carry the recordings. */
object Spoken {
    class Clip(val at: Long, val size: Long)
    const val HELLO = "Hi! I'm Alfie. This is how I sound."
    @Volatile private var read = false
    private var clips: Map<String, Map<String, Clip>> = emptyMap()

    /** The same words, however they end or are cased. */
    fun key(line: String) = line.lowercase().replace('’', '\'').trim().trimEnd('.', '!', ' ')
    fun parse(json: String): Map<String, Map<String, Clip>> {
        val o = org.json.JSONObject(json); val lines = o.getJSONArray("lines").let { a -> List(a.length()) { key(a.getString(it)) } }
        return AlfieVoice.entries.mapNotNull { v -> o.optJSONArray(v.id)?.let { a -> v.id to lines.indices.associate { i -> lines[i] to a.getJSONArray(i).let { p -> Clip(p.getLong(0), p.getLong(1)) } } } }.toMap()
    }
    @Synchronized private fun all(c: Context): Map<String, Map<String, Clip>> { if (!read) { clips = runCatching { c.assets.open("voice/lines.json").bufferedReader().use { parse(it.readText()) } }.getOrDefault(emptyMap()); read = true }; return clips }
    fun has(c: Context) = all(c).isNotEmpty()
    fun find(c: Context, v: AlfieVoice, line: String): Clip? = all(c)[v.id]?.get(key(line))
}

/** Makes sound out of the sounds of words. One at a time. */
interface VoiceMaker {
    /** 24,000 samples a second. */
    fun make(ids: LongArray, style: FloatArray, speed: Float): FloatArray
    fun close()
}

/** The voice model on this phone: whether it is here, getting it, and how fast this phone speaks with it. */
class VoiceModel private constructor(private val app: Context) {
    sealed interface State {
        /** This edition or this processor can't. */ data object Never : State
        data object Missing : State
        data class Getting(val part: Float) : State
        /** Here, and timing a first sentence. */ data object Trying : State
        /** [pace]: seconds of work for a second of speech. */ data class Ready(val pace: Float) : State
        data class Failed(val why: String) : State
    }
    private val prefs = app.getSharedPreferences("voice", Context.MODE_PRIVATE)
    private val thread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "alfie-voice") }
    val file get() = java.io.File(app.filesDir, "voice/kokoro-82m-q8.onnx")
    val state = MutableStateFlow<State>(when {
        !VoiceMakers.able(app) -> State.Never
        file.length() != BYTES -> State.Missing
        else -> State.Ready(prefs.getFloat("pace", 1f))
    })
    /** Used for everything it says. On by itself when the phone keeps up; your switch otherwise. */
    val forAll = MutableStateFlow(prefs.getBoolean("forAll", prefs.getFloat("pace", 9f) <= KEEPS_UP))
    fun setForAll(on: Boolean) { prefs.edit().putBoolean("forAll", on).apply(); forAll.value = on }
    val speaks get() = state.value is State.Ready && forAll.value

    private var maker: VoiceMaker? = null
    private val sounds by lazy { SpeechSounds(SoundList(app.assets.open("voice/sounds.txt").use { it.readBytes() })) }
    private val styles = HashMap<String, FloatArray>()
    // The files hold half-size numbers and Half.toFloat reads them, which is what the check asks for; it doesn't see that through the lambda.
    @android.annotation.SuppressLint("HalfFloat")
    private fun style(v: AlfieVoice, length: Int): FloatArray {
        val all = styles.getOrPut(v.id) { val b = java.nio.ByteBuffer.wrap(app.assets.open("voice/${v.id}.voice").use { it.readBytes() }).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(); FloatArray(b.remaining()) { android.util.Half.toFloat(b.get(it)) } }
        val row = length.coerceIn(0, all.size / 256 - 1); return all.copyOfRange(row * 256, row * 256 + 256)
    }

    /** Runs on its own thread, one after the other. */
    fun later(work: () -> Unit) = thread.execute { runCatching(work) }
    /** Gets it ready to speak, so the first word comes sooner. */
    fun wake() = later { if (state.value is State.Ready) open() }
    private fun open() = maker ?: VoiceMakers.open(app, file).also { maker = it }
    fun sleep() = later { maker?.close(); maker = null; styles.clear() }
    /** The sound of [text]. Only on [later]'s thread. */
    fun say(text: String, v: AlfieVoice): FloatArray { ModelUse.mark(app, "voice"); val ids = SpeechSounds.ids(sounds.of(text)); return quietEnds(open().make(ids, style(v, ids.size - 2), v.speed)) }

    fun get() {
        if (state.value is State.Getting || state.value is State.Trying) return
        state.value = State.Getting(0f)
        later {
            runCatching { download(); tryOut() }.onFailure { java.io.File(file.path + ".part").delete(); if (state.value !is State.Ready) state.value = State.Failed(it.message ?: "The download failed") }
        }
    }
    private fun tryOut() {
        state.value = State.Trying
        runCatching {
            say("Hi there.", AlfieVoice.Puck) // the first one also loads it
            val t = System.nanoTime(); val a = say("I can say anything now, right here on your phone.", AlfieVoice.Puck); val pace = (System.nanoTime() - t) / 1e9f / (a.size / 24_000f)
            prefs.edit().putFloat("pace", pace).apply(); if (!prefs.contains("forAll")) forAll.value = pace <= KEEPS_UP
            state.value = State.Ready(pace)
        }.onFailure { maker = null; file.delete(); state.value = State.Failed("This phone couldn't run it") }
    }
    private fun download() {
        file.parentFile?.mkdirs(); val tmp = java.io.File(file.path + ".part"); var url = java.net.URL(URL); var hops = 0; val sum = java.security.MessageDigest.getInstance("SHA-256")
        while (true) {
            val c = (url.openConnection() as java.net.HttpURLConnection).apply { instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000 }
            val code = c.responseCode
            if (code in 300..399 && hops++ < 5) { url = java.net.URL(url, c.getHeaderField("Location")); c.disconnect(); check(url.protocol == "https") { "The download failed" }; continue }
            check(code == 200) { "The download failed (HTTP $code)" }
            c.inputStream.use { i -> tmp.outputStream().use { o -> val b = ByteArray(65_536); var got = 0L; while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); sum.update(b, 0, n); got += n; check(got <= BYTES) { "That wasn't the right file" }; state.value = State.Getting(got.toFloat() / BYTES) } } }
            break
        }
        // Only ever the exact file this was made for.
        check(sum.digest().joinToString("") { "%02x".format(it) } == SHA) { "The download didn't arrive whole. Try again" }
        check(tmp.renameTo(file)) { "Couldn't keep the file" }
    }
    fun remove() = later { maker?.close(); maker = null; file.delete(); java.io.File(file.path + ".part").delete(); prefs.edit().remove("pace").remove("forAll").apply(); state.value = State.Missing }

    companion object {
        /** Kokoro 82M by hexgrad (Apache 2.0), in the size made for phones by onnx-community. */
        const val URL = "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/onnx/model_quantized.onnx"
        const val BYTES = 92_361_116L; const val SHA = "fbae9257e1e05ffc727e951ef9b9c98418e6d79f1c9b6b13bd59f5c9028a1478"
        /** Up to this many seconds of work for a second of speech, the wait before it answers stays short. */
        const val KEEPS_UP = 1.3f
        @Volatile private var one: VoiceModel? = null
        fun get(c: Context) = one ?: synchronized(this) { one ?: VoiceModel(c.applicationContext).also { one = it } }
        /** Without the silence before and after, and as loud as the recordings. */
        fun quietEnds(a: FloatArray): FloatArray {
            val from = a.indexOfFirst { it > .008f || it < -.008f }; if (from < 0) return FloatArray(0); val to = a.indexOfLast { it > .008f || it < -.008f }
            val b = a.copyOfRange((from - 300).coerceAtLeast(0), (to + 1_500).coerceAtMost(a.size)); var sum = 0.0; var n = 0; var top = 0f
            b.forEach { val x = kotlin.math.abs(it); if (x > .02f) { sum += x * x; n++ }; if (x > top) top = x }
            val gain = minOf(.12f / kotlin.math.sqrt(sum / n.coerceAtLeast(1)).toFloat().coerceAtLeast(.001f), .95f / top.coerceAtLeast(.001f)); for (i in b.indices) b[i] *= gain; return b
        }
    }
}
