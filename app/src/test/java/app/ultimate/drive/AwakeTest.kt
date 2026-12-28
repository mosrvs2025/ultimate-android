package app.ultimate.drive

import app.ultimate.drive.Awake.Look
import app.ultimate.drive.Awake.State
import app.ultimate.drive.Awake.Tell
import org.junit.Assert.*
import org.junit.Test

class AwakeTest {
    private class Drive(var mps: Float? = 15f) { val a = Awake(); var t = 10_000L; val told = ArrayList<Pair<Long, Tell>>()
        fun go(ms: Long, trying: Boolean = false, look: (Long) -> Look?) { val end = t + ms; val from = t; while (t < end) { a.feed(t, look(t - from), mps, trying)?.let { told += (t - from) to it }; t += 160 } } }
    private val open = Look(0.1f, 0.12f, 0.02f); private val shut = Look(0.9f, 0.88f, 0.02f)
    /** A blink of a third of a second every four. */ private fun blinks(ms: Long) = if (ms % 4_000 < 330) shut else open

    @Test fun `awake is quiet`() { val d = Drive(); d.go(20 * 60_000L) { blinks(it) }; assertEquals(emptyList<Any>(), d.told); assertEquals(State.Watching, d.a.state) }
    @Test fun `eyes shut wakes you, and again while they stay shut`() { val d = Drive(); d.go(30_000) { blinks(it) }; d.go(5_000) { shut }; assertEquals(listOf(Tell.Wake, Tell.Wake), d.told.map { it.second }); assertTrue("${d.told}", d.told[0].first in 1_500..1_700 && d.told[1].first in 3_900..4_300) }
    @Test fun `a long blink isn't sleep, nor is a wink`() { val d = Drive(); d.go(1_300) { shut }; d.go(5_000) { open }; d.go(4_000) { Look(0.95f, 0.1f, 0f) }; assertTrue(d.told.isEmpty()) }
    @Test fun `standing still it lets you rest`() { val d = Drive(0f); d.go(10_000) { shut }; assertTrue(d.told.isEmpty()); assertEquals(State.Waiting, d.a.state) }
    @Test fun `but it can be tried while parked`() { val d = Drive(0f); d.go(2_000, trying = true) { shut }; assertEquals(listOf(Tell.Wake), d.told.map { it.second }) }
    @Test fun `in a tunnel it goes on watching`() { val d = Drive(); d.go(5_000) { open }; d.mps = null; d.go(30_000) { open }; d.go(2_000) { shut }; assertEquals(listOf(Tell.Wake), d.told.map { it.second }) }
    @Test fun `without ever a speed it doesn't start`() { val d = Drive(null); d.go(5_000) { shut }; assertTrue(d.told.isEmpty()) }
    @Test fun `a head that drops with its eyes shut`() { val d = Drive(); d.go(5_000) { open }; d.go(600) { shut }; d.go(3_000) { null }; assertEquals(Tell.Wake, d.told.first().second); val e = Drive(); e.go(5_000) { open }; e.go(20_000) { null }; assertTrue("looking away isn't sleep", e.told.isEmpty()); assertEquals(State.NoFace, e.a.state) }
    @Test fun `eyes that fall shut more and more`() { val d = Drive(); d.go(90_000) { if (it % 4_000 < 900) shut else open }; assertEquals(listOf(Tell.Tired), d.told.map { it.second }) }
    @Test fun `three yawns, and not again right away`() { val d = Drive(); d.go(8 * 60_000L) { if (it % 60_000 in 20_000..23_500) blinks(it).copy(jaw = 0.8f) else blinks(it) }; assertEquals(listOf(Tell.Tired), d.told.map { it.second }); val e = Drive(); e.go(8 * 60_000L) { blinks(it).copy(jaw = if (it % 1_000 < 400) 0.8f else 0.1f) }; assertTrue("talking and singing", e.told.isEmpty()) }
    @Test fun `it says when it can't see your eyes`() { val d = Drive(); d.go(80_000) { open }; assertEquals(State.Watching, d.a.state); d.go(20_000) { open }; assertEquals(State.NoEyes, d.a.state); d.go(400) { shut }; assertEquals(State.Watching, d.a.state) }
    @Test fun `narrow eyes are learned`() { val d = Drive(); val narrow = Look(0.36f, 0.35f, 0f); d.go(3 * 60_000L) { if (it % 4_000 < 330) shut else narrow }; d.go(5_000) { Look(0.6f, 0.6f, 0f) }; assertTrue(d.told.isEmpty()); d.go(2_000) { shut }; assertEquals(listOf(Tell.Wake), d.told.map { it.second }) }
}
