package app.ultimate.wear

import app.ultimate.air.Finger
import org.junit.Assert.assertEquals
import org.junit.Test

class TapsTest {
    @Test fun itSaysWhatItFeltAndWhatThePhoneSaw() {
        assertEquals("Tap a table with one finger", TapsTalk.title(null, false, true)); assertEquals("I felt that", TapsTalk.title(null, true, true))
        assertEquals("Ring finger", TapsTalk.title(Finger.Ring, true, true)); assertEquals("This watch can't feel taps", TapsTalk.title(null, false, false))
    }
}
