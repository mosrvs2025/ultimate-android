package app.ultimate.orb

import org.junit.Assert.*
import org.junit.Test

class PeelMotionTest {
    @Test fun pullIsBoundedAndSoftensNearRelease() {
        assertEquals(0f, PeelMotion.tension(-8f), 0f)
        assertEquals(0.75f, PeelMotion.tension(15f), 0f)
        assertEquals(1f, PeelMotion.tension(90f), 0f)
    }

    @Test fun keepTapsAndSmallPullsButFreeSwipes() {
        assertTrue(PeelMotion.holds(0f, 6f, 8f))
        assertTrue(PeelMotion.holds(29f, -12f, 8f))
        assertFalse(PeelMotion.holds(30f, 0f, 8f))
        assertFalse(PeelMotion.holds(5f, -20f, 8f))
    }
}
