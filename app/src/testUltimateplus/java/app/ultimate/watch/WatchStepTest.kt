package app.ultimate.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStepTest {
    @Test fun everyStepSaysWhatToDo() {
        assertNull(WatchStep.of(null)); assertNull(WatchStep.of("something new"))
        assertEquals(WatchStep.Kind.Busy, WatchStep.of("sending")!!.kind); assertNull("not known yet, so no number", WatchStep.of("receiving")!!.part)
        WatchStep.of("got:40")!!.let { assertEquals("40% there", it.title); assertEquals(0.4f, it.part!!, 0.001f) }
        assertEquals(1f, WatchStep.of("got:900")!!.part!!, 0f)
        for (s in listOf("confirm", "needs-permission")) WatchStep.of(s)!!.let { assertEquals(WatchStep.Kind.You, it.kind); assertTrue("open Ultimate+ on the watch" in it.about.replace("Open", "open")) }
        assertEquals(WatchStep.Kind.Done, WatchStep.of("installed")!!.kind); assertEquals("The transfer stopped", WatchStep.of("failed:the transfer stopped")!!.about)
    }
}
