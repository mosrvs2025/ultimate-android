package app.ultimate

import app.ultimate.home.FirstRunState
import app.ultimate.home.FirstStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstRunTest {
    @Test fun oneButtonWalksThroughBoth() {
        var s = FirstRunState()
        assertEquals("Turn Alfie on", s.button)
        s = s.copy(done = setOf(FirstStep.Alfie)); assertEquals("Use this home screen", s.button); assertEquals("I'm here now!", s.title)
        s = s.copy(done = FirstStep.entries.toSet()); assertNull(s.next); assertEquals("Take me home", s.button)
    }

    @Test fun eitherCanBeLeftOut() {
        val s = FirstRunState(passed = setOf(FirstStep.Alfie)); assertEquals(FirstStep.Home, s.next); assertEquals("One more thing.", s.title)
        val none = s.copy(passed = FirstStep.entries.toSet()); assertNull(none.next); assertEquals("Let's go", none.button)
        // Switched on in Android's settings after passing over it: it counts as done.
        assertEquals("Take me home", none.copy(done = setOf(FirstStep.Home)).button)
    }
}
