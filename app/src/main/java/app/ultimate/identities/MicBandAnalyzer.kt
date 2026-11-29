package app.ultimate.identities

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure, zero-retention acoustic spectrum-band summarizer (opt-in, default OFF).
 *
 * Computes ONLY overall loudness (dBFS) and four coarse fractional spectrum bands:
 *  - low (< 150 Hz: vehicle engine/road rumble, HVAC)
 *  - speech (300..3000 Hz: voices, indoor chatter)
 *  - midHigh (3000..6000 Hz: clatter, gym/street ambience)
 *  - high (> 6000 Hz: hiss, air)
 *
 * Privacy contract:
 *  - [extractAndScrub] ALWAYS zeros the caller's PCM array in a finally block before returning.
 *  - Never keeps a field referencing PCM samples, never writes files, never touches the network.
 */
object MicBandAnalyzer {
    private val LOW_FREQS = doubleArrayOf(65.0, 100.0, 140.0)
    private val SPEECH_FREQS = doubleArrayOf(400.0, 900.0, 1_600.0, 2_500.0)
    private val MID_HIGH_FREQS = doubleArrayOf(3_500.0, 5_000.0)
    private val HIGH_FREQS = doubleArrayOf(6_500.0, 7_400.0)

    /**
     * Extracts [AudioBands] from [pcm] (16-bit signed mono) and immediately zeros [pcm] in-place
     * so no raw audio buffer can linger in memory.
     */
    fun extractAndScrub(pcm: ShortArray, sampleRateHz: Int = 16_000): AudioBands? {
        try {
            if (pcm.size < 64 || sampleRateHz < 8_000) return null
            val n = pcm.size
            var sumSq = 0.0
            for (i in 0 until n) {
                val x = pcm[i] / 32768.0
                sumSq += x * x
            }
            val rms = sqrt(sumSq / n)
            val rmsDb = if (rms <= 1e-9) -90.0 else (20.0 * log10(rms)).coerceIn(-90.0, 0.0)

            val nyquist = sampleRateHz / 2.0
            fun bandEnergy(freqs: DoubleArray): Double {
                var acc = 0.0
                var count = 0
                for (f in freqs) {
                    if (f < nyquist * 0.95) {
                        acc += goertzelPower(pcm, sampleRateHz, f)
                        count++
                    }
                }
                return if (count == 0) 0.0 else acc / count
            }

            val eLow = bandEnergy(LOW_FREQS)
            val eSpeech = bandEnergy(SPEECH_FREQS)
            val eMidHigh = bandEnergy(MID_HIGH_FREQS)
            val eHigh = bandEnergy(HIGH_FREQS)
            val total = (eLow + eSpeech + eMidHigh + eHigh).coerceAtLeast(1e-12)
            return AudioBands(
                rmsDb = rmsDb,
                lowBand = (eLow / total).coerceIn(0.0, 1.0),
                speechBand = (eSpeech / total).coerceIn(0.0, 1.0),
                midHighBand = (eMidHigh / total).coerceIn(0.0, 1.0),
                highBand = (eHigh / total).coerceIn(0.0, 1.0),
            )
        } finally {
            pcm.fill(0)
        }
    }

    /** Single-frequency Goertzel power estimate on a Hann-windowed 16-bit PCM frame. */
    private fun goertzelPower(pcm: ShortArray, sampleRateHz: Int, freqHz: Double): Double {
        val n = pcm.size
        val omega = 2.0 * PI * freqHz / sampleRateHz
        val coeff = 2.0 * cos(omega)
        var q1 = 0.0
        var q2 = 0.0
        val invDenom = if (n > 1) 1.0 / (n - 1) else 1.0
        for (i in 0 until n) {
            val w = 0.5 * (1.0 - cos(2.0 * PI * i * invDenom))
            val x = (pcm[i] / 32768.0) * w
            val q0 = coeff * q1 - q2 + x
            q2 = q1
            q1 = q0
        }
        val power = q1 * q1 + q2 * q2 - q1 * q2 * coeff
        return (power / (n.toDouble() * n.toDouble())).coerceAtLeast(0.0)
    }
}
