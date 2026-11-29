package app.ultimate.identities

import kotlin.math.abs
import kotlin.math.sqrt

/** Raw timestamped sample in the exact format recorded by SensorsScreen's CSV recorder. */
data class SensorSample(
    val ms: Long,
    val sensor: String,
    val values: FloatArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SensorSample) return false
        return ms == other.ms && sensor == other.sensor && values.contentEquals(other.values)
    }

    override fun hashCode(): Int = 31 * (31 * ms.hashCode() + sensor.hashCode()) + values.contentHashCode()
}

/**
 * Parses recordings written by `sensors/SensorsScreen.kt`'s CSV recorder (`SensorMath.csvRow`):
 * ```
 * ms,sensor,v1,v2,v3,v4,v5,v6
 * 0,"Accelerometer",0.12,-0.08,9.81
 * ```
 */
object SensorsCsvParser {
    fun parse(csv: String): List<SensorSample> {
        val out = ArrayList<SensorSample>()
        for (rawLine in csv.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("ms,")) continue
            val cols = splitCsvLine(line)
            if (cols.size < 3) continue
            val ms = cols[0].trim().toLongOrNull() ?: continue
            val sensor = cols[1].trim().trim('"')
            if (sensor.isEmpty()) continue
            val vals = ArrayList<Float>(cols.size - 2)
            for (i in 2 until cols.size) {
                cols[i].trim().toFloatOrNull()?.let { vals.add(it) }
            }
            if (vals.isEmpty()) continue
            out += SensorSample(ms, sensor, vals.toFloatArray())
        }
        return out
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out += cur.toString()
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
        }
        out += cur.toString()
        return out
    }
}

/**
 * Pure Kotlin IMU + environmental feature extractor.
 *
 * Turns short burst windows (from live hardware listeners or recorded Sensors CSV files) into
 * [MotionFeatures], [LightProximitySnapshot] and [BarometerSnapshot] for [IdentityScorer].
 */
object MotionFeatureExtractor {
    private const val GRAVITY = 9.80665

    /**
     * Extracts motion, light/proximity and barometer snapshots from a burst of [SensorSample]s.
     * [stillDurationMs] carries forward accumulated stillness across consecutive still bursts.
     */
    fun extract(
        samples: List<SensorSample>,
        stillDurationMs: Long = 0L,
        externalStepCadenceSpm: Double? = null,
    ): ExtractedBurst {
        val accels = ArrayList<SensorSample>()
        val gyros = ArrayList<SensorSample>()
        val mags = ArrayList<SensorSample>()
        val lights = ArrayList<Double>()
        val proximities = ArrayList<Double>()
        val pressures = ArrayList<Pair<Long, Double>>()
        val stepEventsMs = ArrayList<Long>()
        val stepCounterReadings = ArrayList<Pair<Long, Double>>()

        for (s in samples) {
            val key = s.sensor.lowercase(java.util.Locale.US)
            when {
                key == "accelerometer" || key.contains("accelerometer") && !key.contains("linear") ->
                    if (s.values.size >= 3) accels += s
                key.contains("gyroscope") ->
                    if (s.values.size >= 3) gyros += s
                key.contains("magnetic") ->
                    if (s.values.size >= 3) mags += s
                key == "light" || key.contains("light") ->
                    lights += s.values[0].toDouble()
                key == "proximity" || key.contains("proximity") ->
                    proximities += s.values[0].toDouble()
                key == "pressure" || key.contains("barometer") || key.contains("pressure") ->
                    pressures += s.ms to s.values[0].toDouble()
                key.contains("step detector") ->
                    stepEventsMs += s.ms
                key.contains("step counter") ->
                    stepCounterReadings += s.ms to s.values[0].toDouble()
            }
        }

        val cadenceSpm = externalStepCadenceSpm ?: computeStepCadenceSpm(stepEventsMs, stepCounterReadings)
        val motion = extractMotion(accels, gyros, mags, cadenceSpm, stillDurationMs)
        val lightLux = lights.takeIf { it.isNotEmpty() }?.let { median(it) }
        val near = proximities.takeIf { it.isNotEmpty() }?.let { median(it) < 2.5 }
        val lightProx = LightProximitySnapshot(lux = lightLux, near = near, faceDown = motion.faceDown)
        val baro = extractBarometer(pressures)

        return ExtractedBurst(motion = motion, light = lightProx, barometer = baro)
    }

    data class ExtractedBurst(
        val motion: MotionFeatures,
        val light: LightProximitySnapshot,
        val barometer: BarometerSnapshot,
    )

    private fun extractMotion(
        accels: List<SensorSample>,
        gyros: List<SensorSample>,
        mags: List<SensorSample>,
        stepCadenceSpm: Double,
        priorStillDurationMs: Long,
    ): MotionFeatures {
        val gyroRms = if (gyros.isEmpty()) 0.0 else {
            var sumSq = 0.0
            for (g in gyros) {
                val x = g.values[0].toDouble(); val y = g.values[1].toDouble(); val z = g.values[2].toDouble()
                sumSq += x * x + y * y + z * z
            }
            sqrt(sumSq / gyros.size)
        }

        val magStats = if (mags.isEmpty()) 0.0 to 0.0 else {
            val nMag = mags.size
            var sumX = 0.0; var sumY = 0.0; var sumZ = 0.0; var sumNorm = 0.0
            for (m in mags) {
                val x = m.values[0].toDouble(); val y = m.values[1].toDouble(); val z = m.values[2].toDouble()
                sumX += x; sumY += y; sumZ += z
                sumNorm += sqrt(x * x + y * y + z * z)
            }
            val meanX = sumX / nMag; val meanY = sumY / nMag; val meanZ = sumZ / nMag
            var varSum = 0.0
            for (m in mags) {
                val dx = m.values[0].toDouble() - meanX
                val dy = m.values[1].toDouble() - meanY
                val dz = m.values[2].toDouble() - meanZ
                varSum += dx * dx + dy * dy + dz * dz
            }
            (sumNorm / nMag) to sqrt(varSum / nMag)
        }

        if (accels.isEmpty()) {
            val regime = when {
                stepCadenceSpm >= 45.0 -> MotionRegime.Walking
                else -> MotionRegime.Unknown
            }
            return MotionFeatures(
                regime = regime,
                sampleCount = 0,
                stepCadenceSpm = stepCadenceSpm,
                gyroRmsRadS = gyroRms,
                magMeanUt = magStats.first,
                magStdUt = magStats.second,
                stillDurationMs = if (regime == MotionRegime.Still) priorStillDurationMs else 0L,
            )
        }

        val sorted = accels.sortedBy { it.ms }
        val n = sorted.size
        val magnitudes = DoubleArray(n)
        var meanX = 0.0; var meanY = 0.0; var meanZ = 0.0
        for (i in 0 until n) {
            val x = sorted[i].values[0].toDouble()
            val y = sorted[i].values[1].toDouble()
            val z = sorted[i].values[2].toDouble()
            meanX += x; meanY += y; meanZ += z
            magnitudes[i] = sqrt(x * x + y * y + z * z)
        }
        meanX /= n; meanY /= n; meanZ /= n
        val meanMag = magnitudes.average()
        val detrended = DoubleArray(n) { magnitudes[it] - meanMag }
        var sumSq = 0.0
        var peak = 0.0
        for (d in detrended) {
            sumSq += d * d
            val a = abs(d)
            if (a > peak) peak = a
        }
        val std = sqrt(sumSq / n)

        val spanSec = ((sorted.last().ms - sorted.first().ms) / 1000.0).coerceAtLeast(0.0)
        val dominantFreq = estimateDominantFreqHz(detrended, spanSec)

        // Orientation: flat on table/nightstand if gravity lies nearly along +/-Z.
        val flat = abs(meanZ) >= 8.2 && abs(meanX) <= 3.0 && abs(meanY) <= 3.0
        val faceDown = flat && meanZ <= -8.0

        val regime = classifyRegime(
            accelStd = std,
            accelPeak = peak,
            dominantFreqHz = dominantFreq,
            stepCadenceSpm = stepCadenceSpm,
            gyroRms = gyroRms,
            magStdUt = magStats.second,
        )

        val stillMs = if (regime == MotionRegime.Still) {
            priorStillDurationMs + (spanSec * 1000.0).toLong()
        } else {
            0L
        }

        return MotionFeatures(
            regime = regime,
            sampleCount = n,
            accelStdMps2 = std,
            accelPeakMps2 = peak,
            dominantFreqHz = dominantFreq,
            stepCadenceSpm = stepCadenceSpm,
            gyroRmsRadS = gyroRms,
            magMeanUt = magStats.first,
            magStdUt = magStats.second,
            faceDown = faceDown,
            flat = flat,
            stillDurationMs = stillMs,
        )
    }

    /**
     * Classifies motion regime cleanly from IMU + step features:
     *  - Still: low accel std (< 0.22 m/s²) and low gyro (< 0.18 rad/s) and no walking steps.
     *  - ActiveExercise: high energy (std > 3.2 m/s² with high peaks/gyro) or running cadence (> 155 spm).
     *  - Walking: step cadence 45..155 spm with matching gait motion, OR periodic 1.3..2.7 Hz bounce (std 1.1..4.2).
     *  - VehicleVibration: broadband / higher-freq (>= 3.0 Hz) cabin vibration (std 0.22..2.2, low steps)
     *    OR low-amplitude bump motion paired with moving magnetic field variance (magStd >= 2.8 µT).
     *  - Rocking: slow gentle oscillation (0.15..1.1 Hz, std 0.20..1.05, low steps and gyro).
     */
    fun classifyRegime(
        accelStd: Double,
        accelPeak: Double,
        dominantFreqHz: Double,
        stepCadenceSpm: Double,
        gyroRms: Double,
        magStdUt: Double,
    ): MotionRegime {
        if (accelStd < 0.22 && gyroRms < 0.18 && stepCadenceSpm < 15.0) {
            return MotionRegime.Still
        }
        if ((accelStd > 3.2 && (accelPeak > 5.8 || gyroRms > 0.9)) || stepCadenceSpm > 155.0) {
            return MotionRegime.ActiveExercise
        }
        if (stepCadenceSpm in 45.0..155.0 && accelStd >= 0.55) {
            return MotionRegime.Walking
        }
        if (stepCadenceSpm < 20.0 && accelStd in 0.22..2.4 &&
            (dominantFreqHz >= 3.0 || (magStdUt >= 2.8 && gyroRms < 0.75))
        ) {
            return MotionRegime.VehicleVibration
        }
        if (accelStd in 1.05..4.5 && dominantFreqHz in 1.3..2.7 && (stepCadenceSpm >= 25.0 || gyroRms >= 0.22)) {
            return MotionRegime.Walking
        }
        if (stepCadenceSpm < 15.0 && accelStd in 0.20..1.1 && dominantFreqHz in 0.15..1.15 && gyroRms < 0.65) {
            return MotionRegime.Rocking
        }
        return if (accelStd < 0.30) MotionRegime.Still else MotionRegime.Unknown
    }

    /**
     * Estimates dominant frequency (Hz) from detrended acceleration magnitude using a
     * Hann-windowed Discrete Fourier Transform over [0.2 Hz .. Nyquist]. Immune to the
     * subharmonic locking that affects global autocorrelation on multi-tone cabin vibration.
     */
    private fun estimateDominantFreqHz(detrended: DoubleArray, spanSec: Double): Double {
        val n = detrended.size
        if (n < 8 || spanSec < 0.5) return 0.0
        val fs = (n - 1) / spanSec
        val maxBin = (n / 2).coerceAtMost(64)
        if (maxBin < 1) return 0.0

        // Apply Hann window once to suppress spectral leakage on short bursts.
        val windowed = DoubleArray(n)
        val invDenom = if (n > 1) 1.0 / (n - 1) else 1.0
        var totalEnergy = 0.0
        for (i in 0 until n) {
            val w = 0.5 * (1.0 - kotlin.math.cos(2.0 * kotlin.math.PI * i * invDenom))
            val v = detrended[i] * w
            windowed[i] = v
            totalEnergy += v * v
        }
        if (totalEnergy < 1e-6) return 0.0

        var bestFreq = 0.0
        var bestPower = -1.0
        var weightedFreqSum = 0.0
        var powerSum = 0.0
        val twoPiOverN = 2.0 * kotlin.math.PI / n

        for (k in 1..maxBin) {
            val freq = k * fs / n
            if (freq < 0.2) continue
            var re = 0.0
            var im = 0.0
            for (i in 0 until n) {
                val angle = twoPiOverN * k * i
                re += windowed[i] * kotlin.math.cos(angle)
                im -= windowed[i] * kotlin.math.sin(angle)
            }
            val power = re * re + im * im
            weightedFreqSum += freq * power
            powerSum += power
            if (power > bestPower) {
                bestPower = power
                bestFreq = freq
            }
        }
        if (powerSum <= 1e-12) return 0.0
        // If spectrum is strongly peaked (periodic gait or rocking), return peak; for broadband vibration
        // where power is spread across many bins, blend toward spectral centroid.
        val peakShare = bestPower / powerSum
        return if (peakShare >= 0.25) bestFreq else (weightedFreqSum / powerSum)
    }

    private fun computeStepCadenceSpm(
        stepEventsMs: List<Long>,
        stepCounterReadings: List<Pair<Long, Double>>,
    ): Double {
        if (stepCounterReadings.size >= 2) {
            val sorted = stepCounterReadings.sortedBy { it.first }
            val dtSec = (sorted.last().first - sorted.first().first) / 1000.0
            val deltaSteps = (sorted.last().second - sorted.first().second).coerceAtLeast(0.0)
            if (dtSec >= 1.5) return (deltaSteps / dtSec) * 60.0
        }
        if (stepEventsMs.size >= 2) {
            val sorted = stepEventsMs.sorted()
            val dtSec = (sorted.last() - sorted.first()) / 1000.0
            if (dtSec >= 1.0) return ((sorted.size - 1) / dtSec) * 60.0
        }
        return 0.0
    }

    private fun extractBarometer(pressures: List<Pair<Long, Double>>): BarometerSnapshot {
        if (pressures.isEmpty()) return BarometerSnapshot()
        val sorted = pressures.sortedBy { it.first }
        val med = median(sorted.map { it.second })
        val dtMin = (sorted.last().first - sorted.first().first) / 60_000.0
        val deltaPerMin = if (sorted.size >= 2 && dtMin >= 0.05) {
            (sorted.last().second - sorted.first().second) / dtMin
        } else {
            null
        }
        return BarometerSnapshot(pressureHpa = med, deltaHpaPerMin = deltaPerMin)
    }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }
}
