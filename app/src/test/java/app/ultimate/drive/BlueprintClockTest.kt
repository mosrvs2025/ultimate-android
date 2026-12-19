package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class BlueprintClockTest {
    @Test fun staleSpeedDisappearsEvenWithoutAnotherCallback() {
        val last = 42_686_589_000L
        assertTrue(BlueprintClock.fresh(last, last + BlueprintClock.TTL - 1))
        assertFalse(BlueprintClock.fresh(last, last + BlueprintClock.TTL))
        assertFalse(BlueprintClock.fresh(last, 59_994_722_000L))
        assertFalse(BlueprintClock.fresh(last, last - 1))
        assertFalse(BlueprintClock.fresh(null, last))
        assertFalse(BlueprintClock.fresh(0L, 1L))
    }
    @Test fun rowBoundaryIsNotAnEdge() {
        val flat = FrameStats.measure(intArrayOf(0,0,255,255),2)
        assertEquals(0.0,flat.detail,0.01)
        assertEquals(50.0,flat.whitePct,0.01)
        assertEquals(50.0,flat.darkPct,0.01)
        assertEquals(255.0,FrameStats.measure(intArrayOf(0,255),2).detail,0.01)
    }
    @Test fun historyIsBoundedAndSnapshotIndependent() {
        val h = History<String>(2, 10)
        h.add(0,"a"); h.add(3,"b")
        val frozen = h.read(10,0)
        h.add(10,"c")
        assertEquals(1, h.overflow)
        assertEquals(listOf("a","b"), frozen)
        assertEquals(listOf("c"), h.read(11,4))
        assertTrue(h.read(21,0).isEmpty())
    }
}
