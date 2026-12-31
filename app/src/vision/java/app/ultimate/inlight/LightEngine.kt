package app.ultimate.inlight

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The flashlight, with its steps of brightness where the phone has them. */
internal class Torch private constructor(private val m: CameraManager, private val id: String, /** 1 when it is only on or off. */ val steps: Int) { private var was = -1
    /** Throws when the camera is taken. */
    fun set(l: Double) { val n = if (l <= 0) 0 else if (steps < 2) 1 else (1 + (steps - 1) * l).roundToInt().coerceIn(1, steps); if (n == was) return; if (n == 0) m.setTorchMode(id, false) else if (steps > 1 && Build.VERSION.SDK_INT >= 33) m.turnOnTorchWithStrengthLevel(id, n) else m.setTorchMode(id, true); was = n }
    companion object { fun of(c: Context): Torch? = runCatching { val m = c.getSystemService(CameraManager::class.java); m.cameraIdList.firstNotNullOfOrNull { id -> val q = m.getCameraCharacteristics(id); if (q.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && q.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) Torch(m, id, if (Build.VERSION.SDK_INT >= 33) q.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1 else 1) else null } }.getOrNull() } }

/** Runs one session: light, sound and the reasons to stop. Whatever happens, the light goes out. */
internal class LightEngine(private val c: Context, val plan: LightPlan, private val torch: Torch?, private val sound: Boolean, private val taste: LightTaste, private val onEnd: (End) -> Unit) {
    enum class End(val say: String) { Done("Welcome back"), You("Stopped"), Turned("Stopped, because the phone moved"), Busy("The flashlight is busy: another app is using the camera"), Uneven("This phone can't keep the flashes even, so I stopped. Slow light works on it.") }
    @Volatile var seconds = 0.0; private set
    @Volatile private var run = true; private var ended = false; private val timing = LightTiming(); private val sensors = c.getSystemService(SensorManager::class.java)
    private val move = object : SensorEventListener { private var first: FloatArray? = null; private var n = 0; private var low = FloatArray(3)
        override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) { val v = e.values; val g = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); if (n == 0) low = v.copyOf(3); n++; for (i in 0..2) low[i] += (v[i] - low[i]) * 0.2f
            // The first two seconds are for finding a good place.
            if (seconds < 2) return; val f = first ?: low.copyOf().also { first = it }; if (g > 19 || g < 3) return stop(End.Turned)
            val dot = (0..2).sumOf { (low[it] * f[it]).toDouble() } / (len(low) * len(f)).coerceAtLeast(0.01); if (acos(dot.coerceIn(-1.0, 1.0)) > 0.7) stop(End.Turned) }
        private fun len(a: FloatArray) = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).toDouble() }

    fun start() { sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(move, it, SensorManager.SENSOR_DELAY_GAME) }; val begun = System.nanoTime(); fun t() = (System.nanoTime() - begun) / 1e9
        thread(name = "inner-light", priority = Thread.MAX_PRIORITY) { var why = End.Done; try { val f = Flasher(plan); var last = 0.0; while (run) { val now = t(); seconds = now; val a = plan.at(now) ?: break; if (a.hz > 0) taste.saw(a.hz, (now - last).coerceIn(0.0, 0.3)); last = now
                    val l = f.light(now); torch?.set(l); val at = now + f.next(now) + 0.0004; while (run) { val left = at - t(); if (left <= 0) break; LockSupport.parkNanos((left * 1e9).toLong().coerceAtMost(20_000_000)) }
                    if (a.hz > 0) { timing.add((t() - at) * 1000); if (!timing.good) { why = End.Uneven; break } } } } catch (_: Exception) { why = End.Busy } finally { runCatching { torch?.set(0.0) } }
            stop(why) }
        if (sound) thread(name = "inner-sound") { val rate = 44_100; val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), 8192)).setTransferMode(AudioTrack.MODE_STREAM).build()
            try { t.play(); val d = LightDrone(rate); val b = ShortArray(1_024); while (run || !d.silent) { d.fill(b, if (run) plan.at(seconds)?.strength ?: 0.0 else 0.0, seconds); if (t.write(b, 0, b.size) < 0) break } } catch (_: IllegalStateException) { } finally { runCatching { t.stop() }; t.release() } } }

    /** You saw something strong. */
    fun tap() { val t = seconds; plan.at(t - 0.7)?.let { if (it.hz > 0) taste.tap(it.hz, t) } }
    fun stop(why: End = End.You) { synchronized(this) { if (ended) return; ended = true }; run = false; sensors.unregisterListener(move); onEnd(why) }
}

/** A soft chord made on the spot. It swells with the breath, so eyes closed you still know when to breathe in. */
internal class LightDrone(private val rate: Int) { private val tones = doubleArrayOf(110.0, 164.81, 220.0, 277.18, 329.63); private val phase = DoubleArray(tones.size * 2); private var loud = 0.0; var silent = true; private set
    fun fill(b: ShortArray, strength: Double, t: Double) { val goal = if (strength <= 0) 0.0 else (0.25 + 0.75 * Breath.full(t)) * 0.16; for (i in b.indices step 2) { loud += (goal - loud) * 0.00004; var l = 0.0; var r = 0.0
            for (k in tones.indices) { val w = 1.0 / (1 + k * 0.7); phase[k * 2] = (phase[k * 2] + tones[k] * 0.9985 / rate) % 1.0; phase[k * 2 + 1] = (phase[k * 2 + 1] + tones[k] * 1.0015 / rate) % 1.0; l += w * sin(2 * PI * phase[k * 2]); r += w * sin(2 * PI * phase[k * 2 + 1]) }
            b[i] = (l * loud * 12_000).toInt().coerceIn(-32_000, 32_000).toShort(); b[i + 1] = (r * loud * 12_000).toInt().coerceIn(-32_000, 32_000).toShort() }; silent = loud < 0.0008 } }
