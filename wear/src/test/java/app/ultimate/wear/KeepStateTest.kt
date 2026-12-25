package app.ultimate.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepStateTest {
    @Test fun `a heart rate only counts once it has settled`() {
        assertNull(KeepState.steady(listOf(0, 0, 140, 70, 71, 72))); assertEquals(72, KeepState.steady(listOf(0, 140, 90, 71, 72, 73)))
    }
    @Test fun `a beat is two thumps, the first the stronger`() { assertTrue(KeepState.beat(0.1f) > KeepState.beat(0.32f)); assertTrue(KeepState.beat(0.32f) > 0.5f); assertTrue(KeepState.beat(0.8f) < 0.01f) }
}
