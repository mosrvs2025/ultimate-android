package app.ultimate.audio.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditModelTest {
    private val whole = Edit.whole(1000)

    /** The source frame heard at each output frame, for checking cuts end to end. */
    private fun sources(e: Edit): List<Long> = (0 until e.length).map { f -> e.locate(f)!!.let { (i, off) -> e.clips[i].start + off } }

    @Test fun trimKeepsOnlyThePick() {
        val e = EditOps.trim(whole, Span(200, 500))
        assertEquals(300, e.length)
        assertEquals(200L, sources(e).first()); assertEquals(499L, sources(e).last())
    }

    @Test fun deleteClosesTheGap() {
        val e = EditOps.delete(whole, Span(100, 300))
        assertEquals(800, e.length)
        val src = sources(e)
        assertEquals(99L, src[99]); assertEquals(300L, src[100])
        assertEquals(listOf(100L), e.cuts())
    }

    @Test fun deletingEverythingIsRefused() {
        assertEquals(whole, EditOps.delete(whole, Span(0, 1000)))
    }

    @Test fun editsWorkOnTheEditedTimeline() {
        // Take out 100..300, then delete 100..200 of what is left: that is source 300..400.
        val e = EditOps.delete(EditOps.delete(whole, Span(100, 300)), Span(100, 200))
        assertEquals(700, e.length)
        assertEquals(400L, sources(e)[100])
    }

    @Test fun silenceKeepsLengthAndZeroesVolume() {
        val e = EditOps.silence(whole, Span(400, 600))
        assertEquals(1000, e.length)
        val (i, off) = e.locate(500)!!
        assertEquals(0f, e.clips[i].gainAt(off), 0f)
        val (j, o2) = e.locate(100)!!
        assertEquals(1f, e.clips[j].gainAt(o2), 0f)
    }

    @Test fun fadeInRisesFromSilenceToFull() {
        val e = EditOps.fadeIn(whole, Span(0, 400))
        fun g(f: Long) = e.locate(f)!!.let { (i, off) -> e.clips[i].gainAt(off) }
        assertEquals(0f, g(0), 0.001f)
        assertTrue(g(100) < g(200)); assertTrue(g(200) < g(300))
        assertEquals(1f, g(500), 0.001f)
        // A gentle curve: a quarter of the way in is well under a quarter of full volume.
        assertTrue(g(100) < 0.15f)
    }

    @Test fun fadeOutFallsToSilence() {
        val e = EditOps.fadeOut(whole, Span(600, 1000))
        fun g(f: Long) = e.locate(f)!!.let { (i, off) -> e.clips[i].gainAt(off) }
        assertEquals(1f, g(500), 0.001f)
        assertTrue(g(700) > g(900))
        assertTrue(g(999) < 0.01f)
    }

    @Test fun louderMultipliesOnlyThePick() {
        val e = EditOps.gain(whole, Span(0, 500), 2f)
        assertEquals(2f, e.clips[e.locate(10)!!.first].g0, 0f)
        assertEquals(1f, e.clips[e.locate(900)!!.first].g0, 0f)
    }

    @Test fun repeatPlaysThePickTwice() {
        val e = EditOps.duplicate(whole, Span(100, 200))
        assertEquals(1100, e.length)
        val src = sources(e)
        assertEquals(100L, src[100]); assertEquals(100L, src[200]); assertEquals(200L, src[300])
    }

    @Test fun normalizeLiftsTheLoudestToTheTarget() {
        val peaks = FloatArray(10) { 0.25f }
        val e = EditOps.normalize(whole, peaks, 100, 0.95f)
        assertEquals(3.8f, e.clips[0].g0, 0.01f)
    }

    @Test fun pausesAreShortenedNotRemovedOutright() {
        // 10 blocks of 100 frames at 1000 frames a second: loud, then 0.6 s quiet, then loud.
        val peaks = floatArrayOf(0.5f, 0.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0.5f, 0.5f)
        val e = EditOps.removePauses(whole, peaks, 100, 1000, quiet = 0.05f, minMs = 400, keepMs = 200)
        // 600 frames of quiet become 200.
        assertEquals(600, e.length)
        // Words on either side are untouched.
        assertEquals(0L, sources(e).first()); assertEquals(999L, sources(e).last())
    }

    @Test fun shortPausesStay() {
        val peaks = floatArrayOf(0.5f, 0.5f, 0f, 0f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f)
        assertEquals(whole, EditOps.removePauses(whole, peaks, 100, 1000, quiet = 0.05f, minMs = 400, keepMs = 200))
    }

    @Test fun undoAndRedoWalkTheHistory() {
        val h = EditHistory(whole)
        assertFalse(h.canUndo)
        val a = EditOps.trim(whole, Span(0, 500)); h.push(a, "Keep")
        val b = EditOps.silence(a, Span(0, 100)); h.push(b, "Silence")
        assertEquals("Silence", h.undoLabel)
        assertEquals(a, h.undo()); assertEquals(whole, h.undo())
        assertFalse(h.canUndo)
        assertEquals("Keep", h.redoLabel)
        assertEquals(a, h.redo())
        // A new edit after undoing drops what could have been redone.
        h.push(EditOps.delete(a, Span(0, 10)), "Delete")
        assertFalse(h.canRedo)
    }

    @Test fun renderAppliesVolumesAndSmoothsCuts() {
        val src = ShortArray(1000) { 1000 }
        val read = { from: Long, n: Int, into: ShortArray -> for (k in 0 until n) into[k] = src[(from + k).toInt()] }
        val e = EditOps.gain(whole, Span(0, 1000), 2f)
        val out = ShortArray(200); val scratch = ShortArray(200)
        assertEquals(100, EditRender.render(e, 400, 100, 1, out, scratch, read))
        assertTrue(out.take(100).all { it.toInt() == 2000 })
        // Next to a cut the sound is faded in, so it never clicks.
        val cut = EditOps.delete(whole, Span(100, 300))
        EditRender.render(cut, 100, 200, 1, out, scratch, read)
        assertEquals(0, out[0].toInt())
        assertTrue(out[EditRender.EDGE / 2] in 300..700)
        assertEquals(1000, out[EditRender.EDGE + 1].toInt())
    }

    @Test fun renderStopsAtTheEnd() {
        val out = ShortArray(400); val scratch = ShortArray(400)
        assertEquals(100, EditRender.render(whole, 900, 200, 2, out, scratch) { _, n, into -> for (k in 0 until n * 2) into[k] = 1 })
    }

    @Test fun waveShowsTheEditedSound() {
        val peaks = FloatArray(10) { if (it < 5) 0.2f else 0.8f }
        val e = EditOps.delete(whole, Span(0, 500))
        val cols = EditWave.columns(e, peaks, 100, 0, e.length, 5)
        assertTrue(cols.all { it == 0.8f })
        assertTrue(EditWave.columns(EditOps.silence(whole, Span(0, 1000)), peaks, 100, 0, 1000, 4).all { it == 0f })
    }

    @Test fun locateIsNullPastTheEnd() {
        assertNull(whole.locate(1000)); assertNull(whole.locate(-1))
    }

    @Test fun timesReadNaturally() {
        assertEquals("0:05.3", EditTime.of(5300, 1000))
        assertEquals("1:02:03", EditTime.of(3_723_000, 1000))
    }

    @Test fun savedNamesSayEdited() {
        assertEquals("Interview (edited)", EditNames.suggest("Interview.mp3"))
        assertEquals("Interview (edited)", EditNames.suggest("Interview (edited).mp3"))
    }
}
