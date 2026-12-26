package app.ultimate.echo

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the dial turns: the phone's media volume or its brightness. */
class HandWorks(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val most get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    fun canLight() = Settings.System.canWrite(context)
    fun read(job: HandJob): Double = when (job) {
        HandJob.Volume -> audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / most
        HandJob.Light -> runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255.0 }.getOrDefault(0.5)
        else -> 0.0
    }
    /** Sets it. True when that changed something, so the hand can feel a step. */
    fun set(job: HandJob, level: Double): Boolean = when (job) {
        HandJob.Volume -> { val v = (level * most).roundToInt(); if (v == audio.getStreamVolume(AudioManager.STREAM_MUSIC)) false else runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }.isSuccess }
        HandJob.Light -> { val v = (level * 255).roundToInt().coerceIn(1, 255); val was = (read(job) * 255).roundToInt()
            if (v == was || !canLight()) false else runCatching {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, v)
            }.isSuccess && v / 13 != was / 13 }
        else -> false
    }

    companion object {
        /** Echo listens for its own chirp, which plays at the media volume: any quieter than this and it would go deaf. */
        const val QUIETEST = 0.25
        fun least(job: HandJob) = when (job) { HandJob.Volume -> QUIETEST; HandJob.Light -> 0.02; else -> 0.0 }
    }
}

/** A soft voice for [AirNotes]: it slides between notes and fades in and out. All of it far below the band Echo listens in. */
class AirVoice(private val scope: CoroutineScope) {
    @Volatile var hz = 0.0
    @Volatile var loud = 0f
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            val rate = 48_000; val n = 960
            val track = runCatching { AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), n * 4)).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build() }.getOrNull() ?: return@launch
            val out = ShortArray(n); val synth = AirSynth(rate)
            try { track.play(); while (isActive) { synth.fill(out, hz, loud); if (track.write(out, 0, n) < 0) break } }
            finally { runCatching { track.stop() }; track.release() }
        }
    }
    fun stop() { job?.cancel(); job = null; loud = 0f }
}

/** The sound itself: a few soft harmonics. Pure, so its loudness and its highest tone are tested. */
class AirSynth(private val rate: Int) {
    private var phase = 0.0; private var f = 0.0; private var g = 0.0
    fun fill(out: ShortArray, hz: Double, loud: Float) {
        val slide = 1 - exp(-1.0 / (0.025 * rate)); val swell = 1 - exp(-1.0 / (0.06 * rate))
        for (i in out.indices) {
            if (hz > 0) f = if (f == 0.0 || g < 0.001) hz else f + (hz - f) * slide
            g += (loud - g) * swell
            phase += 2 * PI * f / rate; if (phase > 2 * PI) phase -= 2 * PI
            val s = sin(phase) * 0.62 + sin(2 * phase) * 0.22 + sin(3 * phase) * 0.10 + sin(4 * phase) * 0.06
            out[i] = (s * g * 0.42 * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
