package app.ultimate.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Recorder's live warnings, bookmarks, tags and search. */
class RecorderMathTest {
    @Test fun clippingWarnsAtOnceAndForAMomentAfter() {
        val ok = List(300) { 0.6f }
        assertTrue(RecorderMath.warning(ok, 10_000, lastClipMs = 9_500)!!.startsWith("Too loud"))
        assertNull(RecorderMath.warning(ok, 12_000, lastClipMs = 9_500))
        assertNull(RecorderMath.warning(ok, 12_000, lastClipMs = null))
    }

    @Test fun aLongSilenceWarnsButAShortPauseDoesNot() {
        val quiet12s = List(200) { 0.6f } + List(200) { 0.05f }
        assertTrue(RecorderMath.warning(quiet12s, 30_000, null)!!.startsWith("Very quiet"))
        val pause = List(300) { 0.6f } + List(50) { 0.05f }
        assertNull(RecorderMath.warning(pause, 30_000, null))
        assertNull("too little heard yet to judge", RecorderMath.warning(List(20) { 0f }, 1_000, null))
    }

    @Test fun bookmarksStayInOrderAndADoubleTapIsOne() {
        assertEquals(listOf(1_000L, 5_000L), RecorderMath.bookmark(listOf(5_000L), 1_000))
        assertEquals(listOf(5_000L), RecorderMath.bookmark(listOf(5_000L), 5_400))
    }

    @Test fun tagsAreTidy() {
        assertEquals(listOf("work", "ideas"), RecorderMath.tags(listOf(" Work", "ideas", "WORK", "  ")))
        assertEquals(12, RecorderMath.tags((1..20).map { "t$it" }).size)
    }

    @Test fun searchLooksInNamesTagsAndTranscriptsAndFavourites() {
        val a = Recording("a", "Team call", "u1", 1, 0, 0, emptyList(), tags = listOf("work"))
        val b = Recording("b", "Idea", "u2", 2, 0, 0, emptyList(), favorite = true)
        val t = mapOf("u2" to "[0:01] Buy a bigger boat")
        assertEquals(listOf(b, a), RecorderMath.search(listOf(a, b), "", false, t))
        assertEquals(listOf(a), RecorderMath.search(listOf(a, b), "work", false, t))
        assertEquals(listOf(b), RecorderMath.search(listOf(a, b), "BOAT", false, t))
        assertEquals(listOf(b), RecorderMath.search(listOf(a, b), "", true, t))
        assertEquals(emptyList<Recording>(), RecorderMath.search(listOf(a, b), "call", true, t))
    }

    @Test fun everyPresetIsARealCaptureSetting() {
        assertEquals(4, RecordQuality.entries.size)
        assertTrue(RecordQuality.entries.all { it.rate >= 16_000 && it.bitrate >= 32_000 && it.channels in 1..2 && it.blurb.isNotBlank() })
    }
}
