package app.ultimate.echo

import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import org.junit.Assert.assertTrue
import org.junit.Test

/** Left or right must be looked for where the echo really is in the sound, not where the ruler says the hand is. Made-up profiles. */
class BearingDelayTest {
    private fun right(cal: EchoCalibration, raw: Boolean): Double {
        val r = Random(7); var ok = 0; var n = 0
        for (cm in 10..80 step 5) for (lag in listOf(-3, -2, 2, 3)) repeat(10) {
            val at = cm / 100.0 / Sonar.M_PER_SAMPLE; val body = at + 70
            fun heard(shift: Double, bodyShift: Double) = FloatArray(700) { i -> fun hump(c: Double, h: Double) = h * exp(-(i - c) * (i - c) / 32)
                (hump(at + shift, 1.0) + hump(body + bodyShift, 0.7) + abs(r.nextGaussian()) * 0.03).toFloat() }
            val a = heard(0.0, 0.0); val b = heard(lag.toDouble(), -lag.toDouble())
            val around = ((if (raw) cm / 100.0 else cal.apply(cm / 100.0)) / Sonar.M_PER_SAMPLE).toInt()
            val got = Bearing.lag(a, b, around, span = 12, maxLag = 4); n++
            if ((if (abs(got) < 0.4) 0 else if (got > 0) 1 else -1) == (if (lag > 0) 1 else -1)) ok++
        }
        return ok / n.toDouble()
    }
    @Test fun theRawDelayFindsTheSideEvenWhenTheRulerIsOff() {
        for (cal in listOf(EchoCalibration(0.0, 1.0, 1.0, 5), EchoCalibration(0.03, 1.05, 1.0, 5), EchoCalibration(0.08, 1.1, 1.0, 5), EchoCalibration(-0.05, 0.9, 1.0, 5))) {
            val now = right(cal, true); val before = right(cal, false)
            println("offset ${cal.offsetM} gain ${cal.gain}: raw %.0f%%, calibrated %.0f%%".format(now * 100, before * 100))
            assertTrue("$cal: $now", now > 0.97); assertTrue(now >= before)
        }
    }
}
