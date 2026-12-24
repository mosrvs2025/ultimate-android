package app.ultimate.keys

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.Vibrator
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The sounds of the keys, made here from sums rather than recordings, and the buzz. Silent whenever the phone is. */
class KeySounds(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java); private val buzzer = context.getSystemService(Vibrator::class.java)
    private var pool: SoundPool? = null; private var kind = KeySound.Off; private var ids: List<Int> = emptyList()

    fun wear(k: KeySound) {
        if (k == kind) return; close(); kind = k; if (k == KeySound.Off) return
        val p = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build(); pool = p
        ids = runCatching { waves(k).mapIndexed { i, w -> val f = File(context.cacheDir, "keys/${k.name}$i-$MADE.wav"); if (!f.exists()) { f.parentFile?.mkdirs(); f.writeBytes(wav(w)) }; p.load(f.path, 1) } }.getOrDefault(emptyList())
    }

    /** [spot]: how far to the right the key is, 0 to 1. The music goes up from left to right. */
    fun play(k: Key?, spot: Float) {
        val p = pool ?: return; if (ids.isEmpty() || audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val i = if (kind == KeySound.Music) (spot * ids.size).toInt().coerceIn(0, ids.size - 1) else Random.nextInt(ids.size)
        val low = kind != KeySound.Music && k != null && k.act != Act.Type
        p.play(ids[i], 0.5f, 0.5f, 1, 0, if (kind == KeySound.Music) 1f else (if (low) 0.82f else 0.96f + Random.nextFloat() * 0.08f))
    }
    fun buzz(level: Int) { if (level <= 0) return; runCatching { buzzer?.vibrate(VibrationEffect.createPredefined(when (level) { 1 -> VibrationEffect.EFFECT_TICK; 2 -> VibrationEffect.EFFECT_CLICK; else -> VibrationEffect.EFFECT_HEAVY_CLICK })) } }
    fun close() { pool?.release(); pool = null; ids = emptyList(); kind = KeySound.Off }

    companion object {
        private const val RATE = 44_100; private const val MADE = 1
        fun waves(k: KeySound): List<FloatArray> = when (k) {
            KeySound.Off -> emptyList()
            KeySound.Click -> List(3) { n -> make(0.035f) { t -> (noise() * exp(-t * 420) * 0.8f + tone(2_600f + n * 180, t) * exp(-t * 260) * 0.35f) } }
            KeySound.Thock -> List(3) { n -> make(0.09f) { t -> tone(172f + n * 12, t) * exp(-t * 58) * 0.85f + tone(410f + n * 20, t) * exp(-t * 110) * 0.3f + noise() * exp(-t * 520) * 0.35f } }
            KeySound.Drop -> List(4) { n -> make(0.11f) { t -> val f = 560f + n * 90; sin(2 * PI.toFloat() * (f * t + 2_400f * t * t)) * exp(-t * 42) * 0.7f } }
            // Five notes that always sound right together, whatever is typed.
            KeySound.Music -> List(12) { n -> val f = 261.63f * 2f.pow((intArrayOf(0, 2, 4, 7, 9)[n % 5] + 12 * (n / 5)) / 12f); make(0.6f) { t -> (tone(f, t) + tone(f * 2, t) * 0.35f * exp(-t * 6) + tone(f * 4, t) * 0.12f * exp(-t * 18)) * exp(-t * 6.5f) * 0.5f * (t * 400).coerceAtMost(1f) } }
        }
        private fun noise() = Random.nextFloat() * 2 - 1
        private fun tone(f: Float, t: Float) = sin(2 * PI.toFloat() * f * t)
        private fun make(s: Float, f: (Float) -> Float): FloatArray { val n = (s * RATE).toInt(); return FloatArray(n) { i -> val end = ((n - i) / 200f).coerceAtMost(1f); (f(i / RATE.toFloat()) * end).coerceIn(-1f, 1f) } }
        fun wav(a: FloatArray): ByteArray {
            val b = java.nio.ByteBuffer.allocate(44 + a.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + a.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(a.size * 2)
            a.forEach { b.putShort((it * 32_000).toInt().toShort()) }; return b.array()
        }
    }
}
