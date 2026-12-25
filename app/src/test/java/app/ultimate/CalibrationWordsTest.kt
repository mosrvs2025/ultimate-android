package app.ultimate

import app.ultimate.fusion.*
import org.junit.Assert.*
import org.junit.Test

class CalibrationWordsTest {
    private val k = "p|walk|stride|any"; private fun taught(vararg measured: Double) = Calibrator().also { c -> measured.forEach { c.learn(k, it, Truth(400.0, TruthKind.KnownCourse)) } }.correction(k, 0.1)
    @Test fun `it says how far along it is`() {
        assertEquals("Not taught yet. Two walks of a length you know will do it.", CalibrationWords.say(taught(), "walk")); assertEquals("One done. One more walk of a length you know.", CalibrationWords.say(taught(350.0), "walk"))
        assertTrue(CalibrationWords.say(taught(350.0, 352.0), "walk").contains("too short")); assertTrue(CalibrationWords.say(taught(460.0, 458.0), "walk").contains("too long")); assertTrue(CalibrationWords.say(taught(400.0, 401.0), "walk").contains("already close"))
    }
    @Test fun `only a length that can teach something counts`() { assertEquals(400.0, CalibrationWords.metres(" 400 ")!!, 0.0); assertEquals(52.5, CalibrationWords.metres("52,5")!!, 0.0); assertNull(CalibrationWords.metres("49")); assertNull(CalibrationWords.metres("")); assertNull(CalibrationWords.metres("NaN")) }
    @Test fun `lengths read well`() { assertEquals("400 m", CalibrationWords.length(400.0)); assertEquals("1 km", CalibrationWords.length(1000.0)); assertEquals("1.25 km", CalibrationWords.length(1250.0)) }
}
