package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class BumpHistoryTest {
    private val now = RoadEvent(RoadEventKind.Bump,100,0.0,0.0,1f,10f)
    private val older = now.copy(atMs=10,strength=0.5f)
    @Test fun saysItPlainly() { assertEquals("harder than on your last 3 drives here (1.00 g, usually 0.50 g)", BumpHistory.say(BumpHistory.Match(3,0.5f,1f))); assertTrue(BumpHistory.say(BumpHistory.Match(4,1f,1.1f)).startsWith("about the same")) }
    @Test fun matchOncePerDrive() {
        val two = listOf(1L to older,1L to older,2L to older)
        assertNull(BumpHistory.compare(now,two + listOf(3L to older.copy(mps=13f),
            4L to older.copy(lat=0.01),5L to now,6L to older.copy(strength=Float.NaN))))
        assertEquals(BumpHistory.Match(3,0.5f,1f),BumpHistory.compare(now,two + (3L to older.copy(strength=2f))))
        assertNull(BumpHistory.compare(now.copy(mps=0f),two))
    }
}
