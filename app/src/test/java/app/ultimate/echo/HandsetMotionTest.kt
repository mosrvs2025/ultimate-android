package app.ultimate.echo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsetMotionTest {
    @Test fun slideWithoutRotationAndOutOfOrderEvents() {
        val gate = HandsetMotion()
        assertFalse(gate.moving(0))
        gate.sample(100_000_000, false, 1.3f)
        gate.sample(50_000_000, true, 0.4f)
        gate.sample(200_000_000, false, 0.2f)
        assertTrue(gate.moving(319_999_999))
        assertFalse(gate.moving(320_000_000))
    }

    @Test fun gyroAloneAndRestart() {
        val gate = HandsetMotion()
        gate.sample(1, true, 0.2f)
        assertFalse(gate.moving(2))
        gate.sample(3, true, 0.5f)
        assertTrue(gate.moving(4))
        gate.reset()
        assertFalse(gate.moving(5))
    }
}
