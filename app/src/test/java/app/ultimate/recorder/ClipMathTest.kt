package app.ultimate.recorder

import app.ultimate.speech.Line
import app.ultimate.speech.TranscriptDoc
import app.ultimate.speech.TranscriptEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Choosing, looping and saving a clip; what it carries over from the recording it came from. */
class ClipMathTest {
    @Test fun aRangeIsOrderedInsideTheRecordingAndAtLeastASecond() {
        assertEquals(1_000L to 4_000L, ClipMath.range(4_000, 1_000, 10_000))
        assertEquals(9_000L to 10_000L, ClipMath.range(9_000, 99_000, 10_000))
        assertNull(ClipMath.range(5_000, 5_500, 10_000))
        assertEquals(0L to 30_000L, ClipMath.initial(0, 600_000))
        assertEquals("near the end it takes what is left", 9_000L to 10_000L, ClipMath.initial(9_800, 10_000))
    }

    @Test fun draggingMovesTheNearerEdgeAndKeepsASecondBetween() {
        assertTrue(ClipMath.nearerIsStart(1_200, 1_000, 9_000)); assertTrue(!ClipMath.nearerIsStart(8_000, 1_000, 9_000))
        assertEquals(500L to 9_000L, ClipMath.drag(1_000, 9_000, 500, true, 10_000))
        assertEquals("the start can't pass the end", 8_000L to 9_000L, ClipMath.drag(1_000, 9_000, 9_500, true, 10_000))
        assertEquals(1_000L to 10_000L, ClipMath.drag(1_000, 9_000, 12_000, false, 10_000))
    }

    @Test fun playbackLoopsInsideTheClip() {
        assertEquals(2_000L, ClipMath.loop(5_000, 2_000, 5_000)); assertNull(ClipMath.loop(3_000, 2_000, 5_000))
        assertEquals("playing from well before the clip jumps into it", 2_000L, ClipMath.loop(0, 2_000, 5_000))
    }

    @Test fun aClipKeepsItsBookmarksWaveformAndTranscript() {
        assertEquals(listOf(500L, 2_000L), ClipMath.bookmarks(listOf(100L, 1_500L, 3_000L, 9_000L), 1_000, 4_000))
        assertEquals(30, ClipMath.peaks(List(100) { it / 100f }, 30_000, 60_000, 100_000).size)
        assertTrue(ClipMath.peaks(emptyList(), 0, 1, 2).isEmpty())
        assertEquals("Call (clip 1:00–1:30)", ClipMath.name("Call", 60_000, 90_000))
        val d = TranscriptDoc("parent", listOf(Line(0, 4_000, "a", 0), Line(4_000, 9_000, "b", 1), Line(9_000, 12_000, "c")), listOf("A", "B"), durationMs = 12_000, coveredMs = 12_000)
        val s = TranscriptEdit.slice(d, 5_000, 10_000, "clip")
        assertEquals("clip", s.uri); assertEquals(listOf("b", "c"), s.lines.map { it.text })
        assertEquals(0L, s.lines[0].startMs); assertEquals(4_000L, s.lines[0].endMs); assertEquals(5_000L, s.lines[1].endMs)
        assertEquals(1, s.lines[0].speaker); assertEquals(listOf("A", "B"), s.speakers); assertEquals(5_000L, s.durationMs)
    }
}
