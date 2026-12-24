package app.ultimate.timeline

import org.junit.Assert.*
import org.junit.Test

class DayContrastTest {
    private fun records(d: Long,n: Int, minute: Int = 80) =
        List(n) { DayContrast.Point(Source.Photo,d,minute) }

    @Test fun matchedWindowsAndReversibleException() {
        val rows = records(30,8) + records(23,1) + records(16,3) + records(9,5) +
            records(2,20) + records(29,90) + records(23,90,120)
        val full = DayContrast.compare(rows,30,120,emptySet()).single()
        assertEquals(4.0,full.median,0.0)
        assertFalse(full.outside)
        val adjusted = DayContrast.compare(rows,30,120,setOf(2L)).single()
        assertTrue(adjusted.outside)
        assertEquals(5.0,adjusted.delta,0.0)
        assertEquals(1,adjusted.peak!!)
        assertTrue(DayContrast.compare(rows,30,120,setOf(2L,9L)).isEmpty())
    }

    @Test fun absentSourcesAndLateRecordsNeverBecomeZero() {
        val rows = records(30,3) + records(23,2) + records(16,1) + records(9,5,81) +
            DayContrast.Point(Source.Focus,9,60)
        assertTrue(DayContrast.compare(rows,30,81,emptySet()).isEmpty())
        assertTrue(DayContrast.compare(rows,30,0,emptySet()).isEmpty())
        assertEquals(2,DayContrast.compare(rows,30,82,emptySet()).single().hourly.size)
    }
}
