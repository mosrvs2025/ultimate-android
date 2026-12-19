package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class BlueprintTrackTest {
    @Test fun preservesGapsPeaksAndBoundaries() {
        val t = BlueprintTrack(100,500,"lx",4)
        t.add(99,987f)
        t.add(100,0f)
        t.add(315,9f)
        t.add(301,3f)
        t.add(500,4f)
        t.add(501,100f)
        assertEquals(315L,t.peak)
        assertTrue(t.bins[1].isNaN())
        assertEquals(9f,t.bins[2],0f)
        assertEquals(4f,t.bins.last(),0f)
        assertEquals(0f,t.min,0f)
    }
}
