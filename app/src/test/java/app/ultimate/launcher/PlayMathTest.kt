package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayMathTest {
    @Test fun stretchGetsHarderAndStops() {
        assertEquals(0f, PlayMath.stretch(0f, 60f), 0f)
        val a = PlayMath.stretch(50f, 60f); val b = PlayMath.stretch(100f, 60f)
        assertTrue(a in 10f..30f); assertTrue("each bit gives less", b - a < a)
        assertTrue(PlayMath.stretch(100_000f, 60f) <= 60f)
        assertEquals("the same both ways", -a, PlayMath.stretch(-50f, 60f), 0.001f)
        assertEquals(0f, PlayMath.stretch(50f, 0f), 0f)
    }

    @Test fun leansWithTheHandButNeverTopples() {
        var l = 0f; repeat(200) { l = PlayMath.lean(l, 90f) }
        assertTrue("$l", l in 5f..7f)
        assertTrue(PlayMath.lean(0f, -10f) < 0f)
        repeat(60) { l = PlayMath.lean(l, 0f) }; assertEquals("straight again at rest", 0f, l, 0.01f)
    }
}
