package app.ultimate

import app.ultimate.speech.Ears
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EarsTest {
    @Test fun timedWordsBecomeASentence() {
        assertEquals("Hello there, how are you?", Ears.join("""[{"text":"Hello","start":0.1,"end":0.4},{"text":"there,","start":0.4,"end":0.6}][{"text":"how","start":1.0,"end":1.1},{"text":"are","start":1.1,"end":1.2},{"text":"you?","start":1.2,"end":1.4}]"""))
        assertEquals("", Ears.join("")); assertEquals("", Ears.join("[]")); assertEquals("", Ears.join("not json"))
    }
}
