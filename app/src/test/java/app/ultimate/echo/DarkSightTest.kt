package app.ultimate.echo

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/** Turning round in made-up rooms: bare walls, a floor and a ceiling, the clock wobble a real phone has, an unsteady arm and a compass that is a little off. */
class DarkSightTest {
    private val matched = Sonar.Matched()
    private fun turn(w: Double, d: Double, x: Double, y: Double, walls: Boolean = true, noise: Double = 0.002, seconds: Double = 20.0, wall: Double = 0.7, seed: Long = 1): DarkSight {
        val rnd = Random(seed); val see = DarkSight(); val n = (seconds / (Sonar.PERIOD / Sonar.RATE.toDouble())).toInt()
        val block = FloatArray(Sonar.PERIOD); val re = DoubleArray(Sonar.PERIOD); val im = DoubleArray(Sonar.PERIOD)
        for (q in 0 until n) {
            val th = q * 2 * PI / n; val arm = 0.4 + 0.03 * sin(q * 9.0 / n); val px = x + arm * cos(th); val py = y + arm * sin(th)
            val paths = ArrayList<Pair<Double, Double>>(); paths += 0.0 to 1.0
            if (walls) for (i in -2..2) for (j in -2..2) { val b = abs(i) + abs(j); if (b == 0 || b > 2) continue
                val ix = i * w + if (i % 2 == 0) px else w - px; val iy = j * d + if (j % 2 == 0) py else d - py; val far = hypot(ix - px, iy - py)
                paths += far / 2 to 0.10 / far * wall.pow(b) * 10.0.pow(-0.6 * far / 20) * (0.55 + 0.45 * cos(atan2(iy - py, ix - px) - th)) }
            for (h in listOf(2.6, 2.4)) paths += h / 2 to 0.10 / h * 0.4
            paths += arm to 0.02
            val slip = 700 + rnd.nextGaussian() * 0.35; val gain = 1 + rnd.nextGaussian() * 0.03
            for (k in block.indices) block[k] = (rnd.nextGaussian() * noise).toFloat()
            for ((m, a) in paths) { val from = slip + m / Sonar.M_PER_SAMPLE; val first = from.toInt(); for (k in first..first + Sonar.CHIRP + 1) { val p = k % Sonar.PERIOD; block[p] += (a * gain * Sonar.at(k - from)).toFloat() } }
            matched.profile(block, re, im); see.add(th + Math.toRadians(rnd.nextGaussian() * 1.5), re, im)
        }
        return see
    }
    private fun off(p: DarkPicture, metres: Double, degrees: Double) = p.found().filter { !it.corner && abs(it.metres - metres) < 0.25 && DarkSight.apart(it.way, Math.toRadians(degrees)) < 0.3 }

    @Test fun aDarkBedroomShowsItsFourWalls() {
        val p = turn(3.6, 4.2, 1.6, 1.9).look()!!; val seen = p.found()
        for ((m, deg) in listOf(2.0 to 0.0, 2.3 to 90.0, 1.6 to 180.0, 1.9 to 270.0)) { val f = off(p, m, deg); assertTrue("wall at $m m, $deg°: $seen", f.isNotEmpty()); assertTrue("$f", abs(f[0].metres - m) < 0.12 && DarkSight.apart(f[0].way, Math.toRadians(deg)) < 0.14) }
        assertTrue("arm ${p.arm}", abs(p.arm - 0.4) <= 0.101)
        assertTrue("only walls and corners: $seen", seen.count { !it.corner } == 4)
    }
    @Test fun aLivingRoomToo() { val p = turn(5.5, 7.0, 2.4, 3.0, seed = 4).look()!!; for ((m, deg) in listOf(3.1 to 0.0, 4.0 to 90.0, 2.4 to 180.0, 3.0 to 270.0)) assertTrue("$m m, $deg°: ${p.found()}", off(p, m, deg).isNotEmpty()) }
    @Test fun withNoWallsItFindsNone() { for (s in 1L..4L) { val p = turn(4.0, 4.0, 2.0, 2.0, walls = false, seed = s).look()!!; assertTrue("${p.found()} sharp ${p.sharp}", p.found().isEmpty()) } }
    @Test fun halfATurnClaimsNothing() {
        val see = DarkSight(); val re = DoubleArray(Sonar.PERIOD); val im = DoubleArray(Sonar.PERIOD); re[700] = 1.0
        repeat(60) { see.add(it * PI / 60, re, im) }; assertTrue(see.look() == null)
        repeat(60) { see.add(it * PI / 60, re, im) }; assertTrue(see.look(0.4)!!.found().isEmpty())
    }
}
