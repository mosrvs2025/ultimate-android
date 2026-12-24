package app.ultimate.glow

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** What Electric feels and sounds like: a crackle up to the strike, then three surges, in time with the light. Made here, not a recording. */
object GlowBuzz {
    private const val RATE = 22_050
    const val SECONDS = 1.9f

    /** How strong the current is at [s] seconds, 0..1. The light, the buzz and the sound all follow this one curve. */
    fun surge(s: Float): Float {
        if (s < 0f) return 0f
        val rise = if (s < GlowMath.STRIKE) 0.35f + 0.35f * s / GlowMath.STRIKE else 0f
        return maxOf(rise, GlowMath.SURGES.maxOf { (at, how) -> if (s < at) 0f else how * exp(-(s - at) * 5.5f) }).coerceIn(0f, 1f)
    }

    /** 16-bit mono. A mains hum with teeth, broken up by crackle, silent at both ends so it doesn't click. */
    fun sound(): ShortArray = ShortArray((RATE * SECONDS).toInt()) { i ->
        val s = i / RATE.toFloat(); val saw = 2f * ((s * 120f) % 1f) - 1f; val teeth = 0.55f * saw + 0.3f * sin(s * 2 * PI.toFloat() * 240f) + 0.25f * (2f * ((s * 361f) % 1f) - 1f)
        val slot = (s * 190f).toInt(); val crackle = if (GlowMath.rnd(slot, 5) > 0.62f) (GlowMath.rnd(i, 7) * 2f - 1f) * exp(-(s * 190f - slot) * 4f) else 0f
        val ends = minOf(1f, s / 0.004f, (SECONDS - s) / 0.2f)
        ((teeth * 0.5f + crackle * 0.7f) * surge(s) * ends * 0.5f * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
    }

    /** The same curve for the motor, in steps of 20 ms. */
    fun feel(): Pair<LongArray, IntArray> { val n = (SECONDS / 0.02f).toInt(); return LongArray(n) { 20L } to IntArray(n) { i -> val v = surge(i * 0.02f); if (v < 0.08f) 0 else (60 + 195 * v).toInt().coerceAtMost(255) } }

    /** Sound only when the phone isn't silenced, on a call, or playing something. The buzz follows Android's own setting for notifications. */
    fun mayListen(ringer: Int, mode: Int, music: Boolean, disturb: Int) = ringer == AudioManager.RINGER_MODE_NORMAL && mode == AudioManager.MODE_NORMAL && !music && disturb <= NotificationManager.INTERRUPTION_FILTER_ALL

    suspend fun play(c: Context, g: GlowChoice) {
        if (g.style != GlowStyle.Electric) return
        if (g.feel) runCatching {
            val (t, a) = feel()
            // Android ignores a plain vibration from an app that isn't in front; plugging in is news, so it counts as a notification.
            c.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(t, a, -1), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        }
        if (!g.sound) return
        val am = c.getSystemService(AudioManager::class.java); val quiet = runCatching { c.getSystemService(NotificationManager::class.java).currentInterruptionFilter }.getOrDefault(1)
        if (!mayListen(am.ringerMode, am.mode, am.isMusicActive, quiet)) return
        val track = withContext(Dispatchers.Default) {
            runCatching {
                val pcm = sound()
                AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build().also { it.write(pcm, 0, pcm.size); it.play() }
            }.getOrNull()
        } ?: return
        try { delay((SECONDS * 1000).toLong() + 200) } finally { runCatching { track.release() } }
    }
    fun stop(c: Context) { runCatching { c.getSystemService(Vibrator::class.java).cancel() } }
    internal fun loudest(a: ShortArray) = a.maxOf { abs(it.toInt()) }
}
