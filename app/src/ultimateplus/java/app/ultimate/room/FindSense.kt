package app.ultimate.room

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import app.ultimate.find.FindWire
import app.ultimate.watch.WatchLink
import java.util.concurrent.Executors

/** What you hear and feel while you are led to a thing: a ping from its direction, a buzz here and on the watch, and a few words. Lives as long as the search. */
internal class FindSense(private val c: Context) {
    private val out = Executors.newSingleThreadExecutor()
    private var track: AudioTrack? = null; private var voice: TextToSpeech? = null; @Volatile private var talks = false; @Volatile private var closed = false
    private var felt: FindWire.Way? = null; private var feltAt = 0L; private var said = ""; private var saidAt = 0L

    init { voice = TextToSpeech(c.applicationContext) { talks = it == TextToSpeech.SUCCESS } }

    fun ping(aim: Aim, echoes: List<Ping.Bounce>) { if (!closed) out.execute { runCatching {
        val s = Ping.render(aim, echoes)
        val t = track ?: AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(Ping.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(maxOf(s.size * 2, AudioTrack.getMinBufferSize(Ping.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT))).build().also { track = it; it.play() }
        t.write(s, 0, s.size, AudioTrack.WRITE_NON_BLOCKING)
    } } }

    /** The watch and the phone buzz when the way changes, and now and then while it stays the same. */
    fun feel(aim: Aim, now: Long) {
        val w = aim.way; val again = when (w) { FindWire.Way.Here -> Long.MAX_VALUE; FindWire.Way.Ahead -> Ping.every(aim.away).coerceAtLeast(500); else -> 1_800L }
        if (w == felt && (again == Long.MAX_VALUE || now - feltAt < again) || now - feltAt < 350) return
        felt = w; feltAt = now; val b = FindWire.buzz(w)
        runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(b, -1)) }
        runCatching { WatchLink.sendToWatch(c, FindWire.send(w, if (aim.here) 0 else aim.steps)) }
    }
    fun say(aim: Aim, now: Long) { val t = aim.words(); if (t == said || now - saidAt < 3_500 || !talks) return; said = t; saidAt = now; speak(listOfNotNull(t, aim.far()).joinToString(". ")) }
    fun speak(text: String) { if (talks) runCatching { voice?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "find") } }
    fun quiet() { runCatching { voice?.stop() } }
    fun close() { closed = true; runCatching { voice?.shutdown() }; out.execute { runCatching { track?.release() }; track = null }; out.shutdown() }
}
