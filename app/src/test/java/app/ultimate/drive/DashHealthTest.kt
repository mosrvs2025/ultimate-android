package app.ultimate.drive

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class DashHealthTest {
    @Test fun staleFramesNeverReportClearRoad() {
        assertTrue(DashHealth.fresh(2499L,1000L))
        assertFalse(DashHealth.fresh(2500L,1000L))
        assertFalse(DashHealth.fresh(900L,1000L))
        assertEquals("Waiting for new frames",DashHealth.summary(true,42,false,0))
        assertFalse(DashHealth.progressLost(6999L,1000L))
        assertTrue(DashHealth.progressLost(7000L,1000L))
    }
    @Test fun cropKeepsBothSidesAndPreservesDetectionCoordinates() {
        for ((w,h) in listOf(360 to 640,480 to 640,640 to 360,360 to 884)) {
            val b = DashHealth.band(w,h)
            assertTrue(b.top >= 0 && b.top+b.height <= h)
            val raw = Seen(RoadKind.Person,0.88f,0.3f,1f,0.82f,0.8f)
            val restored = b.restore(raw,h)
            assertEquals(raw.left,restored.left,0f)
            assertEquals(raw.right,restored.right,0f)
            assertEquals(raw.top,b.y(restored.top,h),0.0001f)
            assertEquals(raw.bottom,b.y(restored.bottom,h),0.0001f)
        }
    }
    private fun tone(hz: Int) = ShortArray(1600) { (900*sin(2*PI*it*hz/16000)).toInt().toShort() }
    @Test fun recurringToneIsRequiredAndFiresOnce() {
        val detector = CabinTone()
        val target = tone(1954)
        val blank = ShortArray(1600)
        val other = tone(1100)
        repeat(40) { assertFalse(detector.sample(other)) }
        repeat(12) { assertFalse(detector.sample(target)) }
        repeat(30) { assertFalse(detector.sample(blank)) }
        repeat(5) { assertFalse(detector.sample(target)) }
        assertTrue(detector.sample(target))
        repeat(40) { assertFalse(detector.sample(blank)) }
        repeat(20) { assertFalse(detector.sample(target)) }
    }
}
