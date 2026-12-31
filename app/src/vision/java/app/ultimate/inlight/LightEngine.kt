package app.ultimate.inlight

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** The flashlight, with its steps of brightness where the phone has them. */
internal class Torch private constructor(private val m: CameraManager, private val id: String, /** 1 when it is only on or off. */ val steps: Int) { private var was = -1
    /** Throws when the camera is taken. */
    fun set(l: Double) { val n = if (l <= 0) 0 else if (steps < 2) 1 else (1 + (steps - 1) * l).roundToInt().coerceIn(1, steps); if (n == was) return; if (n == 0) m.setTorchMode(id, false) else if (steps > 1 && Build.VERSION.SDK_INT >= 33) m.turnOnTorchWithStrengthLevel(id, n) else m.setTorchMode(id, true); was = n }
    companion object { fun of(c: Context): Torch? = runCatching { val m = c.getSystemService(CameraManager::class.java); m.cameraIdList.firstNotNullOfOrNull { id -> val q = m.getCameraCharacteristics(id); if (q.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && q.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) Torch(m, id, if (Build.VERSION.SDK_INT >= 33) q.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1 else 1) else null } }.getOrNull() } }

/** Runs one session: light, music, a few words, and the reasons to stop. Whatever happens, the light goes out. */
internal class LightEngine(private val c: Context, val plan: LightPlan, private val torch: Torch?, private val score: Score?, private val ears: Boolean, private val taste: LightTaste, private val onSay: (String) -> Unit, private val onEnd: (End) -> Unit) {
    enum class End(val title: String, val more: String) { Done("Welcome back", "Take a moment before you get up."), You("Stopped", "Take a moment before you get up."), Moved("I stopped the light", "The phone turned away from you, or got shaken."), Busy("The flashlight is taken", "Another app is using the camera. Close it and try again.") }
    @Volatile var seconds = 0.0; private set
    /** Seconds it really flashed. */ @Volatile var flashed = 0.0; private set
    @Volatile private var run = true; private var ended = false; private val sensors = c.getSystemService(SensorManager::class.java); private val audio = c.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper()); private val held = Held()
    private val move = object : SensorEventListener { override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) { if (held.feel(e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble(), seconds)) stop(End.Moved) } }
    /** Whatever else plays makes room, and comes back after. */
    private val alone = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(PLAY).setOnAudioFocusChangeListener { }.build()

    fun start() { sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(move, it, SensorManager.SENSOR_DELAY_GAME) }; if (score != null) audio.requestAudioFocus(alone); val begun = System.nanoTime(); fun t() = (System.nanoTime() - begun) / 1e9
        thread(name = "inner-light", priority = Thread.MAX_PRIORITY) { var why = End.Done; var part = -1
            try { runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY) }
                LightRun(plan, { torch?.set(it) }, { t().also { now -> seconds = now; plan.at(now)?.let { a -> if (a.part != part) { part = a.part; plan.parts[part].say?.let { s -> main.post { if (run) onSay(s) } } } } } },
                    { at -> while (run) { val left = at - t(); if (left <= 0) break; LockSupport.parkNanos((left * 1e9).toLong().coerceAtMost(20_000_000)) } }, { run }, { hz, s -> flashed += s; taste.saw(hz.coerceIn(LightRules.SLOWEST, LightRules.FASTEST), s) }).run()
            } catch (_: Exception) { why = End.Busy } finally { runCatching { torch?.set(0.0) } }
            stop(why) }
        if (score != null) thread(name = "inner-sound") { val rate = 44_100; val out = runCatching { AudioTrack.Builder().setAudioAttributes(PLAY).setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT) * 2, 16_384)).setTransferMode(AudioTrack.MODE_STREAM).build() }.getOrNull() ?: return@thread
            try { out.play(); val m = LightMusic(rate, score, ears); val b = ShortArray(2_048); while (run || !m.silent) { m.fill(b, seconds, plan.at(seconds)?.hz ?: 0.0, run); if (out.write(b, 0, b.size) < 0) break } } catch (_: IllegalStateException) { } finally { runCatching { out.stop() }; out.release(); audio.abandonAudioFocusRequest(alone) } } }

    /** You saw something strong. */
    fun tap() { val t = seconds; plan.at(t - 0.7)?.let { if (it.hz > 0) taste.tap(it.hz, t) } }
    fun stop(why: End = End.You) { synchronized(this) { if (ended) return; ended = true }; run = false; sensors.unregisterListener(move); onEnd(why) }
    private companion object { val PLAY: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build() }
}
