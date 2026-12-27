package app.ultimate.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import kotlin.math.log10
import kotlin.math.sqrt

/** Which sentences of an answer can be said already, while the rest of it is still being thought of. Pure. */
class Aloud(private val most: Int = 600) {
    private var said = ""; private var count = 0
    /** Whether any of it has been handed out. */
    val began get() = count > 0

    /** [t] is the answer so far. Only sentences that are surely over: what follows them has begun. */
    fun grown(t: String): List<String> {
        if (said.length >= most || !t.startsWith(said)) return emptyList()
        val end = END.findAll(t, said.length).lastOrNull { t.substring(said.length, it.range.last + 1).trim().length >= 8 }?.let { it.range.last + 1 } ?: return emptyList()
        return cut(t.substring(said.length, end)).also { said = t.substring(0, end); count += it.size }
    }
    /** The answer is complete: what hasn't been said of it. Tidied up a little at the end, it may not begin quite the same. */
    fun rest(t: String): List<String> = if (said.length >= most) emptyList() else if (t.startsWith(said)) cut(t.substring(said.length)) else cut(t).drop(count)

    private fun cut(t: String): List<String> { val l = ArrayList<String>(); var from = 0; for (m in END.findAll(t)) { l += t.substring(from, m.range.last + 1).trim(); from = m.range.last + 1 }; l += t.substring(from).trim(); return l.filter { s -> s.any(Char::isLetterOrDigit) } }
    // Not the dot in 3.5, nor the one after Dr.
    private companion object { val END = Regex("(?<!\\b(?:Mr|Dr|St|vs|Mrs))(?:[.!?…]+[\"'”’)]*\\s+|\\n+)") }
}

/** Tells your voice from his own coming back through the microphone: his is learned while he talks, yours has to be clearly over it, and for longer than a cough. Pure. */
class CutIn(private val over: Float = 8f, private val needs: Long = 260, private val learn: Long = 700) {
    private var echo = -70f; private var at = 0L; private var voice = 0f
    /** [db] is how loud the last [ms] were. True once you are talking over him. */
    fun hear(db: Float, ms: Long): Boolean {
        at += ms
        if (at <= learn) { echo = maxOf(echo, db); return false }
        val you = db > echo + over && db > -46f
        voice = if (you) voice + ms else (voice - ms * 0.6f).coerceAtLeast(0f)
        // Loud words of his raise it a little at a time. It hardly falls: after a pause to think he is as loud as before.
        echo = if (db > echo) echo + (db - echo) * 0.06f else maxOf(echo - 0.0004f * ms, db, -70f)
        return voice >= needs
    }
}

/** While he talks: listens only for you starting to talk. Then [onVoice] gets the last second, so your first words aren't lost. Nothing is kept or recognised before that. */
class Listener(private val onVoice: (ShortArray) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turn = 0
    @Volatile var on = false; private set

    @SuppressLint("MissingPermission")
    fun start() {
        if (on) return
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE / 5)
        // The source for calls: the phone takes its own sound out of it, as well as it can.
        val mic = runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2) }.getOrNull() ?: return
        if (mic.state != AudioRecord.STATE_INITIALIZED) { mic.release(); return }
        val clean = runCatching { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
        val me = ++turn; on = true
        Thread({
            val ear = CutIn(); val buf = ShortArray(RATE / 20); val last = ShortArray(RATE); var held = 0; var heard: ShortArray? = null
            runCatching {
                mic.startRecording()
                while (turn == me) {
                    val n = mic.read(buf, 0, buf.size); if (n <= 0) break
                    val keep = minOf(held, last.size - n); System.arraycopy(last, held - keep, last, 0, keep); System.arraycopy(buf, 0, last, keep, n); held = keep + n
                    if (ear.hear(loud(buf, n), n * 1000L / RATE)) { heard = last.copyOf(held); break }
                }
            }
            runCatching { mic.stop() }; runCatching { clean?.release() }; mic.release()
            val h = heard; main.post { if (turn == me) { on = false; if (h != null) onVoice(h) } }
        }, "alfie-cut-in").start()
    }
    fun stop() { turn++; on = false }

    companion object {
        const val RATE = 16_000
        /** 0 is as loud as it gets. */
        fun loud(b: ShortArray, n: Int, from: Int = 0): Float { var sum = 0.0; for (k in from until from + n) { val v = b[k].toDouble(); sum += v * v }; return (20 * log10(sqrt(sum / n) / 32768 + 1e-6)).toFloat() }
    }
}
