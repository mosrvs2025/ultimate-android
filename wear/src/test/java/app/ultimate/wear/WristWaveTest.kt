package app.ultimate.wear

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Simulated arms at 25 readings a second. */
class WristWaveTest {
    /** [hz] swings a second pushing [push] m/s² sideways, with gravity [x] along the forearm; how many waves were seen. */
    private fun arm(d: WristWave, x: Float, hz: Float, push: Float, seconds: Float, from: Long = 0, z: Float = 1f): Int =
        (0 until (seconds * 25).toInt()).count { i -> d.feed(x, 1f + push * sin(2 * PI * hz * i / 25).toFloat(), z, from + i * 40L) }

    @Test fun aRaisedHandGoingSideToSideIsAWave() {
        for (hz in listOf(1.6f, 2f, 2.5f, 3f, 4f)) assertEquals("$hz a second", 1, arm(WristWave(), 9.4f, hz, 7f, 2.6f))
        assertEquals("the right wrist reads the other way", 1, arm(WristWave(-1), -9.4f, 2.5f, 7f, 2.6f))
    }
    @Test fun anArmThatHangsOrLiesOrWalksIsNot() {
        assertEquals("hanging and shaking", 0, arm(WristWave(), -9.4f, 2.5f, 7f, 6f)); assertEquals("walking", 0, arm(WristWave(), -9f, 0.9f, 5f, 20f))
        assertEquals("typing on a table", 0, arm(WristWave(), 0.5f, 3f, 5f, 20f, z = 9.7f)); assertEquals("held up and slow", 0, arm(WristWave(), 9.4f, 0.8f, 7f, 20f))
        assertEquals("held up and nearly still", 0, arm(WristWave(), 9.4f, 2.5f, 1.5f, 20f))
    }
    @Test fun oneSwingOrTwoIsNotEnoughAndALongWaveIsNotTen() {
        assertEquals(0, arm(WristWave(), 9.4f, 2.5f, 7f, 0.7f)); assertTrue(arm(WristWave(), 9.4f, 2.5f, 7f, 8f) in 1..2)
    }
    @Test fun theFirstTryLearnsWhichWristItIsOn() {
        val d = WristWave(1).apply { learning = true }; assertEquals(1, arm(d, -9.4f, 2.5f, 7f, 2.6f)); assertEquals(-1, d.up); assertFalse(d.learning)
        assertEquals("then only that way up", 0, arm(d, 9.4f, 2.5f, 7f, 5f, from = 20_000)); assertEquals(1, arm(d, -9.4f, 2.5f, 7f, 5f, from = 40_000))
    }
    @Test fun itListensOnlyWhileThePhoneAsksAndRunsOutByItself() {
        val l = WaveLease(); assertEquals(0L, l.left(0)); l.hear("wave:listen", 1_000); assertTrue(l.left(2_000) > 0); assertEquals(0L, l.left(1_000 + WaveLease.LEASE))
        l.hear("wave:listen", 100_000); l.hear("wave:rest", 101_000); assertEquals(0L, l.left(101_000)); l.tryOut(200_000); assertEquals(WaveLease.TRY, l.left(200_000))
    }
}
