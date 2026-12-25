package app.ultimate.studio

import app.ultimate.speech.Segment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioMotionTest {
    private fun clip(id: String, ms: Long = 4_000, start: Long = 0, speed: Float = 1f, uri: String = "content://$id") = StudioClip(id = id, uri = uri, name = id, sourceMs = 20_000, startMs = start, endMs = start + ms, speed = speed)
    private fun text(id: String, a: Long, b: Long) = StudioLayer(id = id, kind = LayerKind.Text, text = id, startMs = a, endMs = b)

    @Test fun aFadeIsBlackAtTheCutOnBothSidesAndGoneAwayFromIt() {
        val c = clip("a", start = 1_000)
        assertEquals("first frame after the cut", 1f, Moves.at(c, Join.Fade, Join.Cut, 1_000).black, 0.001f)
        assertEquals("last frame before the next cut", 1f, Moves.at(c, Join.Cut, Join.Fade, 5_000).black, 0.001f)
        assertEquals("the middle is untouched", Shot(), Moves.at(c, Join.Fade, Join.Spin, 3_000))
        assertEquals(0.5f, Moves.at(c, Join.Fade, Join.Cut, 1_125).black, 0.01f)
    }

    @Test fun joinTimingIsOnTheFilmsClockWhateverTheSpeed() {
        val fast = clip("a", ms = 8_000, speed = 2f)   // 4 s of film
        assertEquals("250 ms of film is 500 ms of the file", 0f, Moves.at(fast, Join.Flash, Join.Cut, 500).white, 0.001f)
        assertEquals(0.5f, Moves.at(fast, Join.Flash, Join.Cut, 250).white, 0.01f)
    }

    @Test fun aDriftNeverShowsTheEdgeOfThePicture() {
        val c = clip("a")
        Motion.entries.forEach { m -> (0L..4_000L step 100).forEach { t -> val s = Moves.at(c.copy(motion = m), Join.Cut, Join.Cut, t); assertTrue("$m at $t", kotlin.math.abs(s.dx) <= s.scale - 1f + 0.0001f) } }
    }

    @Test fun theFirstClipHasNothingToComeFrom() {
        val p = StudioProject(clips = listOf(clip("a").copy(join = Join.Zoom), clip("b").copy(join = Join.Slide)))
        assertEquals(Join.Cut to Join.Slide, Moves.joins(p, p.clips[0])); assertEquals(Join.Slide to Join.Cut, Moves.joins(p, p.clips[1]))
        assertTrue(Moves.moves(p, p.clips[0])); assertFalse(Moves.moves(StudioProject(clips = listOf(p.clips[0])), p.clips[0]))
    }

    @Test fun theExportClockCountsFromTheFirstFrameWhereverTheClipSitsInTheFilm() {
        val k = ExportClock(3_000); assertEquals(3_000L, k.sourceMs(12_000_000)); assertEquals(3_500L, k.sourceMs(12_500_000))
        val first = ExportClock(0); assertEquals(0L, first.sourceMs(0)); assertEquals(40L, first.sourceMs(40_000))
    }

    @Test fun splittingLeavesThePiecesWithAPlainCut() {
        val c = clip("a").copy(join = Join.Fade)
        assertEquals(listOf(Join.Fade, Join.Cut), Timeline.split(c, 2_000).map { it.join })
        assertEquals(listOf(Join.Fade, Join.Cut), Timeline.removeRanges(c, listOf(1_000L..1_999L)).map { it.join })
    }

    @Test fun looksGoFromNothingToFullStrengthAndNoirHasNoColour() {
        val n = clip("a").copy(look = Look.Noir)
        assertTrue(Grade.of(clip("a")).plain); assertTrue(Grade.of(n.copy(lookAmount = 0f)).plain)
        val rows = Grade.of(n).rows()
        assertArrayEquals("red and blue come out the same", rows[0], rows[2], 0.0001f); assertEquals("grey keeps its brightness", 1f, rows[0].take(3).sum(), 0.001f)
        assertTrue(Grade.of(clip("a").copy(warmth = 0.5f)).let { it.red > 1f && it.blue < 1f })
    }

    @Test fun textStaysWithItsFootageWhenAnEarlierClipIsRemovedOrTrimmedOrMoved() {
        val a = clip("a"); val b = clip("b"); val c = clip("c")
        val p = StudioProject(clips = listOf(a, b, c), layers = listOf(text("t", 5_000, 7_000)))   // 1 s into b
        fun after(clips: List<StudioClip>) = Follow.layers(p, p.copy(clips = clips)).single().let { it.startMs to it.endMs }
        assertEquals(1_000L to 3_000L, after(listOf(b, c)))
        assertEquals(3_000L to 5_000L, after(listOf(a.copy(endMs = 2_000), b, c)))
        assertEquals(1_000L to 3_000L, after(listOf(b, a, c)))
        assertEquals("a faster clip brings its text with it", 4_500L to 5_500L, after(listOf(a, b.copy(speed = 2f), c)))
        assertEquals("added clips push it along", 9_000L to 11_000L, after(listOf(clip("n"), a, b, c)))
        assertEquals("its own clip gone: it stays where it was", 5_000L to 7_000L, after(listOf(a, c)))
    }

    @Test fun textStaysWithItsFootageThroughASplitAndACutPause() {
        val b = clip("b", ms = 10_000)
        val p = StudioProject(clips = listOf(b), layers = listOf(text("t", 6_000, 8_000)))
        val split = p.copy(clips = Timeline.split(b, 5_000)); assertEquals(6_000L, Follow.layers(p, split).single().startMs)
        val cut = p.copy(clips = Timeline.removeRanges(b, listOf(2_000L..3_999L))); assertEquals(4_000L to 6_000L, Follow.layers(p, cut).single().let { it.startMs to it.endMs })
    }

    @Test fun textOverTheWholeFilmStaysOverTheWholeFilmAndNewTextIsLeftAlone() {
        val p = StudioProject(clips = listOf(clip("a"), clip("b")), layers = listOf(text("all", 0, 8_000)))
        val q = p.copy(clips = p.clips + clip("c"), layers = p.layers + text("new", 9_000, 10_000))
        assertEquals(listOf(0L to 12_000L, 9_000L to 10_000L), Follow.layers(p, q).map { it.startMs to it.endMs })
    }

    @Test fun barsThatShareTimeGetTheirOwnRows() {
        val p = StudioProject(clips = listOf(clip("a", 10_000)), layers = listOf(text("a", 0, 3_000), text("b", 1_000, 4_000), text("c", 3_000, 5_000)))
        assertEquals(mapOf("a" to 0, "b" to 1, "c" to 0), Layers.rows(p))
        assertEquals("moved bars keep their length and stay inside", 8_000L to 10_000L, Layers.moveTo(text("x", 0, 2_000), 9_500, 10_000).let { it.startMs to it.endMs })
        assertEquals(-170f, Layers.clamp(text("x", 0, 2_000).copy(angle = 190f), 10_000).angle, 0.01f)
    }

    @Test fun newClipsGoToTheNearestCut() {
        val p = StudioProject(clips = listOf(clip("a"), clip("b")))
        assertEquals(listOf(0, 1, 1, 2), listOf(500L, 2_500L, 5_000L, 7_900L).map { Timeline.insertIndex(p, it) }); assertEquals(0, Timeline.insertIndex(StudioProject(), 0))
    }

    @Test fun comingAndGoingEndsSettledAndNeverVanishesForGood() {
        LayerAnim.entries.forEach { a ->
            val l = text("t", 1_000, 4_000).copy(anim = a)
            assertEquals("$a settles", LayerPose(), LayerMoves.at(l, 2_500))
            assertTrue("$a stays drawable", (1_000L..4_000L step 20).all { LayerMoves.at(l, it).scale > 0f })
        }
        assertEquals(0f, LayerMoves.at(text("t", 0, 3_000).copy(anim = LayerAnim.Fade), 0).alpha, 0f)
    }

    @Test fun everythingNewIsSavedAndOldFilmsStillOpen() {
        val c = clip("a").copy(look = Look.Teal, lookAmount = 0.4f, contrast = 0.2f, saturation = -0.3f, warmth = 0.5f, motion = Motion.PanLeft, join = Join.Spin, still = true, captions = listOf(Segment(0, 500, "hi")))
        val p = StudioProject(clips = listOf(c), layers = listOf(text("t", 0, 2_000).copy(angle = 12f, style = LayerStyle.Glow, anim = LayerAnim.Pop)))
        assertEquals(p, StudioJson.decode(StudioJson.encode(p)))
        val old = org.json.JSONObject(StudioJson.encode(p)).also { j -> j.getJSONArray("clips").getJSONObject(0).apply { listOf("lookAmount", "contrast", "saturation", "warmth", "motion", "join", "still").forEach(::remove) } }.toString()
        assertEquals(StudioClip(id = "a", uri = c.uri, name = "a", sourceMs = 20_000, endMs = 4_000, look = Look.Teal, captions = c.captions), StudioJson.decode(old).clips[0])
    }

    @Test fun photosAreShrunkEvenlyAndNeverBlownUp() {
        assertEquals(1920 to 1440, StillMaker.size(4000, 3000)); assertEquals(1440 to 1920, StillMaker.size(3000, 4000)); assertEquals(640 to 480, StillMaker.size(641, 481))
    }

    @Test fun aStillSaysNothingAboutTheQualityToExportAt() {
        assertEquals(ExportPlanner.plan(listOf(SourceInfo("video/hevc", 4_000_000, 9_000)), 1080), ExportPlanner.plan(listOf(SourceInfo("video/hevc", 4_000_000, 9_000), SourceInfo(null, null, 0)), 1080))
    }
}
