package app.ultimate.health

import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    private fun set(ex: Exercise, day: Long, n: Int, camera: Boolean = true) =
        WorkoutSet("example", ex.name, 100, day, if (ex.timed) 0 else n, if (ex.timed) n else 0, null, camera)

    @Test fun manualAndCameraShareOnlyTheirOwnDayAndGoal() {
        val p = Exercise.PUSH_UP
        val sets = listOf(set(p, 7, 12), set(p, 7, 5, false), set(p, 6, 44), set(Exercise.PLANK, 7, 35))
        assertEquals(17, Training.total(sets, 7, p))
        assertEquals(35, Training.total(sets, 7, Exercise.PLANK))
        assertEquals(0, Training.total(sets, 8, p))
        assertTrue(Training.crossed(16, 17, 17))
        assertFalse(Training.crossed(17, 18, 17))
        assertFalse(Training.crossed(0, 1, 0))
    }

    @Test fun replayCodecBoundsAndMissingPoints() {
        assertNull(MotionStrip.decode('!'))
        assertEquals(0.5f, MotionStrip.decode(MotionStrip.encode(.5f))!!, .005f)
        val strip = MotionStrip()
        strip.sample(1000L, null, false)
        assertEquals("", strip.data())
    }

    @Test fun recapUsesSecondsForPlanksAndNoIdentifiers() {
        val text = Training.prompt(set(Exercise.PLANK, 7, 20), 15, 30, 60)
        assertTrue(text.contains("Set 20. Today 30."))
        assertFalse(text.contains("example"))
    }
}
