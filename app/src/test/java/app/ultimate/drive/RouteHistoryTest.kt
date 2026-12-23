package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class RouteHistoryTest {
    private fun trip(start: Long, duration: Long, offset: Double) =
        Trip(start,start+duration,2000.0,duration,0L,12f,0,0,0,0,0,0,0,
            (0..20).map { i -> 34.0 + offset * minOf(i,20-i,4)/4 to (-119.0 + i*0.001) })

    @Test fun comparesOnlyPastAlternatives() {
        val t = trip(900000,120000,0.0)
        val other = trip(1,140000,0.004)
        assertEquals(RouteHistory.Comparison(2,150000), RouteHistory.compare(t,listOf(
            other,trip(200000,160000,0.004),t,trip(1000000,200000,0.004),trip(500000,180000,0.0001))))
        assertNull(RouteHistory.compare(t,listOf(other.copy(route=other.route.reversed()),other.copy(route=other.route.take(3)))))
    }
}
