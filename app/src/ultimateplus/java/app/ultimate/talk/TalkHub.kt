package app.ultimate.talk

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import app.ultimate.MainActivity
import app.ultimate.R
import app.ultimate.mesh.MeshManager
import app.ultimate.morse.Morse
import app.ultimate.orb.Fresh
import app.ultimate.watch.WatchLink
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Someone said something. [sound] is kept in memory only, and gone when the app is. */
class Said(val talk: String, val who: String, val at: Long, val sound: ShortArray?, val words: String? = null, val heard: Boolean = true) { val seconds get() = (sound?.size ?: 0) / TalkWire.RATE.toFloat() }

/**
 * The walkie-talkie. The microphone is on only while the button is held, on this page. What is said goes straight to your other phones over Octopus Mesh,
 * sealed with your pairing code, and to the watch while its page is open. Nothing is written to a file.
 */
class TalkHub private constructor(private val app: Context) {
    data class State(val speaking: Boolean = false, /** Who is being heard now. */ val from: String? = null, /** Per device: null while it works, else why it didn't. */ val sent: Map<String, String?> = emptyMap(), val said: List<Said> = emptyList(), val problem: String? = null)
    val state = MutableStateFlow(State())
    /** 0 to 1: how loud it is now, yours or theirs. */
    @Volatile var level = 0f; private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private val mesh get() = MeshManager.get(app)
    @Volatile private var holding = false; @Volatile private var recorder: Thread? = null
    private class Line(val who: String, val queue: TalkQueue)
    private val lines = ConcurrentHashMap<String, Line>(); private val over = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    @Volatile var watchSeen = 0L

    val watchHere get() = SystemClock.elapsedRealtime() - watchSeen < 6_000

    /** Starts listening to you. Call [end] when the button is let go. */
    @SuppressLint("MissingPermission") // the page asks before this is called
    fun begin(peers: Set<String>, watch: Boolean) {
        if (holding || recorder?.isAlive == true) return; holding = true; val id = UUID.randomUUID().toString().take(12); state.update { it.copy(speaking = true, sent = emptyMap(), problem = null) }
        recorder = thread(name = "walkie") { val out = Out(id, peers, watch); var n = 0; val pack = Adpcm.Packer(); var r: AudioRecord? = null
            try { r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, TalkWire.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(AudioRecord.getMinBufferSize(TalkWire.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), TalkWire.PIECE * 4))
                check(r.state == AudioRecord.STATE_INITIALIZED); r.startRecording(); check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                val b = ShortArray(TalkWire.PIECE)
                while (holding && n < TalkWire.MOST_S * 5) { var got = 0; while (got < b.size && holding) { val k = r.read(b, got, minOf(480, b.size - got)); check(k >= 0); level = loud(b, got, k); got += k }; if (got > 0) out.put(Piece(id, n++, false, pack.pack(b, got))) }
            } catch (_: IllegalStateException) { state.update { it.copy(problem = "The microphone is busy or didn't start.") } } catch (_: IllegalArgumentException) { state.update { it.copy(problem = "This phone can't record that way.") }
            } finally { holding = false; level = 0f; runCatching { r?.stop() }; r?.release(); if (n > 0) out.put(Piece(id, n, true, ByteArray(0))); out.close(); state.update { it.copy(speaking = false) } } }
    }
    fun end() { holding = false }

    /** Each device has a line of its own, so that a slow one doesn't hold up the others. */
    private inner class Out(id: String, peers: Set<String>, private val watch: Boolean) { private val each = peers.map { p -> Channel<Piece>(Channel.UNLIMITED).also { c -> scope.launch { var bad = 0
            for (piece in c) { if (bad >= 3) continue
                var why: String? = null; var done = false
                for (t in 0..2) { try { val a = mesh.talk(p, TalkWire.args(piece)); done = true; if (piece.last && a["heard"] == "quiet") why = "It's on silent, so it keeps this for later."; break } catch (e: Exception) { why = reason(e); if (final(e)) { bad = 3; break }; delay(250) } }
                if (!done) bad++; if (done && why == null) state.update { s -> if (s.sent[p] == null) s.copy(sent = s.sent + (p to null)) else s } else if (!done && bad >= 3 || done) state.update { s -> s.copy(sent = s.sent + (p to why)) } } } } }
        fun put(p: Piece) { each.forEach { it.trySend(p) }; if (watch) WatchLink.sendToWatch(app, TalkWire.text(p)) }
        fun close() = each.forEach { it.close() } }
    private fun final(e: Exception) = e.message.orEmpty().let { "unknown command" in it || "not lending" in it || "isn't taking" in it }
    private fun reason(e: Exception) = e.message.orEmpty().let { if ("unknown command" in it || "not lending" in it) "It needs the newest Ultimate+." else if ("isn't taking" in it) "It isn't taking anything from your devices." else "It didn't answer." }

    /** A message in Morse, shown there and felt or heard as dots and dashes. Null when it arrived, else why not. */
    suspend fun morse(peer: String, words: String): String? = try { if (mesh.talk(peer, mapOf("m" to Morse.clean(words)))["heard"] == "quiet") "It's on silent, so it only shows it." else null } catch (e: Exception) { reason(e) }

    // ---- what comes in ----

    private fun quiet(): Boolean { val a = app.getSystemService(AudioManager::class.java); val n = app.getSystemService(NotificationManager::class.java)
        return a.ringerMode != AudioManager.RINGER_MODE_NORMAL || n.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN } }

    fun receive(id: String, name: String, args: Map<String, String>): Map<String, String> { val who = mesh.label(id, name); val quiet = quiet(); val answer = mapOf("ok" to "1", "heard" to if (quiet) "quiet" else "1")
        args["m"]?.let { m -> val words = Morse.clean(m); check(words.isNotEmpty()) { "nothing to say" }; keep(Said(UUID.randomUUID().toString(), who, System.currentTimeMillis(), null, words, true)); notice(who, words); if (!quiet) beep(words); buzz(words); return answer }
        val p = TalkWire.piece(args) ?: throw IllegalArgumentException("that wasn't speech"); hear("$id/${p.talk}", who, p, quiet); return answer }

    /** From the watch: to the phones that are there, else out of this one. */
    fun fromWatch(p: Piece) { if (p.last) Fresh.did(app, "walkie-wrist"); val to = mesh.state.value.alive; if (to.isEmpty()) { hear("watch/${p.talk}", "Your watch", p, quiet()); return }
        val out = relays.getOrPut(p.talk) { if (relays.size > 4) relays.clear(); Out(p.talk, to, false) }; out.put(p); if (p.last) relays.remove(p.talk)?.close() }
    /** Tapped on the wrist: to the phones that are there, else it shows on this one. */
    private fun morseFromWatch(words: String) { if (words.isEmpty()) return; Fresh.did(app, "morse-wrist"); val to = mesh.state.value.alive; if (to.isEmpty()) { keep(Said(UUID.randomUUID().toString(), "Your watch", System.currentTimeMillis(), null, words, true)); notice("Your watch", words); return }; to.forEach { p -> scope.launch { morse(p, words) } } }
    private val relays = ConcurrentHashMap<String, Out>()

    private fun hear(key: String, who: String, p: Piece, quiet: Boolean) { if (key in over) return; val now = SystemClock.elapsedRealtime()
        val old = lines[key]; if (old != null) { old.queue.add(p, now); return }; if (lines.size >= 4) return
        val line = Line(who, TalkQueue()); if (lines.putIfAbsent(key, line) != null) { lines[key]?.queue?.add(p, now); return }; line.queue.add(p, now)
        thread(name = "walkie-hear") { try { play(line, quiet) } finally { over += key; if (over.size > 60) synchronized(over) { over.iterator().let { it.next(); it.remove() } }; lines.remove(key) } } }

    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private fun track() = AudioTrack.Builder().setAudioAttributes(how).setAudioFormat(AudioFormat.Builder().setSampleRate(TalkWire.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(TalkWire.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), TalkWire.PIECE * 2)).setTransferMode(AudioTrack.MODE_STREAM).build()

    private fun <T> aloud(what: (AudioTrack) -> T): T { val a = app.getSystemService(AudioManager::class.java); val f = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(how).build(); a.requestAudioFocus(f); val t = track()
        try { t.play(); return what(t) } finally { runCatching { t.stop() }; val end = SystemClock.elapsedRealtime() + 700; while (SystemClock.elapsedRealtime() < end && t.playState != AudioTrack.PLAYSTATE_STOPPED) Thread.sleep(20); Thread.sleep(260); t.release(); a.abandonAudioFocusRequest(f) } }

    private fun play(line: Line, quiet: Boolean) { val q = line.queue; state.update { it.copy(from = line.who) }
        try { val run = { t: AudioTrack? -> while (!q.done(SystemClock.elapsedRealtime())) { val b = q.take(SystemClock.elapsedRealtime()); if (b == null) Thread.sleep(20) else { level = loud(b, 0, b.size); t?.write(b, 0, b.size) } }; if (t != null) over().let { t.write(it, 0, it.size) } }
            if (quiet) run(null) else aloud { run(it) } } finally { level = 0f; state.update { it.copy(from = null) } }
        val all = q.whole(); if (all.size < TalkWire.RATE / 5) return
        keep(Said(UUID.randomUUID().toString(), line.who, System.currentTimeMillis(), all, null, !quiet)); if (quiet) buzz("K"); notice(line.who, if (quiet) "Said something while this phone was silent. Tap to hear it." else "Tap to answer.") }

    /** The little beep that says it's your turn. */
    private fun over() = ShortArray(TalkWire.RATE / 7) { val t = it / TalkWire.RATE.toDouble(); val e = minOf(1.0, it / 160.0, (TalkWire.RATE / 7 - it) / 160.0); (e * 5200 * sin(2 * PI * (if (t < 0.07) 1250 else 900) * t)).toInt().toShort() }

    private fun keep(s: Said) = state.update { it.copy(said = (listOf(s) + it.said).take(8)) }
    fun again(s: Said) { val b = s.sound ?: return; if (state.value.from != null) return; state.update { it.copy(from = s.who, said = it.said.map { o -> if (o === s) Said(o.talk, o.who, o.at, o.sound, o.words, true) else o }) }
        thread(name = "walkie-again") { try { aloud { t -> var i = 0; while (i < b.size) { val n = minOf(800, b.size - i); level = loud(b, i, n); t.write(b, i, n); i += n } } } finally { level = 0f; state.update { it.copy(from = null) } } } }
    fun forget() = state.update { it.copy(said = emptyList(), sent = emptyMap()) }

    private fun beep(words: String) = thread(name = "walkie-morse") { runCatching { aloud { t -> var on = true; Morse.times(words, 90).forEach { ms -> val n = (ms * TalkWire.RATE / 1000).toInt(); val b = ShortArray(n) { k -> if (on) (minOf(1.0, k / 80.0, (n - k) / 80.0) * 7000 * sin(2 * PI * 700 * k / TalkWire.RATE)).toInt().toShort() else 0 }; t.write(b, 0, n); on = !on } } } }
    private fun buzz(words: String) = runCatching { app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform((listOf(0L) + Morse.times(words, 90)).toLongArray(), -1)) }

    /** Not while the page is open: there it can be seen. */
    @Volatile var open = false
    private fun notice(who: String, text: String) { if (open) return; runCatching { val nm = app.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("walkie", "Walkie-talkie", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false) })
        nm.notify(52_801, NotificationCompat.Builder(app, "walkie").setSmallIcon(R.drawable.ic_stat).setContentTitle(who).setContentText(text).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(app, 528, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "walkie").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()) } }
    fun seen() { runCatching { app.getSystemService(NotificationManager::class.java).cancel(52_801) } }

    companion object { @Volatile private var one: TalkHub? = null
        fun get(c: Context) = one ?: synchronized(this) { one ?: TalkHub(c.applicationContext).also { one = it } }
        internal fun loud(b: ShortArray, from: Int, n: Int): Float { var m = 0; for (i in from until from + n) m = maxOf(m, abs(b[i].toInt())); return (m / 12_000f).coerceAtMost(1f) }
        /** What the watch sent, if it is for the walkie-talkie. */
        fun watch(c: Context, text: String): Boolean { if (text == TalkWire.HERE) { get(c).watchSeen = SystemClock.elapsedRealtime(); return true }; if (text.startsWith(TalkWire.MORSE)) { get(c).morseFromWatch(Morse.clean(text.removePrefix(TalkWire.MORSE))); return true }; val p = TalkWire.read(text) ?: return false; get(c).watchSeen = SystemClock.elapsedRealtime(); get(c).fromWatch(p); return true } }
}
