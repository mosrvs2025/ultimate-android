package app.ultimate.timeline

import org.junit.Assert.*
import org.junit.Test

class PlaybackMemoryTest {
    private val p = PlaybackMemory.Play("Test","Source","Player",500000,600000)

    @Test fun sameMetadataAndNoDoubleCounting() {
        val rows = PlaybackMemory.recall(p,listOf(p,p,p.copy(detail="Different"),p.copy(app="Other"),
            p.copy(start=900000,end=900000)),listOf(PlaybackMemory.Window(400000,550000),
            PlaybackMemory.Window(520000,580000),PlaybackMemory.Window(600000,700000)),emptyList())
        assertEquals(2,rows.size)
        assertEquals(0L,rows.first().drivingMs)
        assertEquals(80000L,rows.last().drivingMs)
    }

    @Test fun windowBoundariesAndDuplicateTimes() {
        val row = PlaybackMemory.recall(p,emptyList(),emptyList(),listOf(800000L to Source.Photo,
            200000L to Source.Focus,199999L to Source.Focus,200000L to Source.Focus,500000L to Source.Watched)).single()
        assertEquals(mapOf(Source.Focus to 2),row.nearby)
    }
}
