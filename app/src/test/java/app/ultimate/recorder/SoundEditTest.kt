package app.ultimate.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Taking out silences and drawing a spectrogram. */
class SoundEditTest {
    private fun levels(vararg parts: Pair<Int, Float>) = parts.flatMap { (n, v) -> List(n) { v } }.toFloatArray()

    @Test fun longSilencesAreShortenedAndShortPausesKept() {
        // 2 s talk, 0.5 s pause, 2 s talk, 5 s silence, 1 s talk (in 100 ms steps).
        val l = levels(20 to 900f, 5 to 30f, 20 to 900f, 50 to 30f, 10 to 900f)
        val keep = SilencePlan.keep(l)
        assertEquals(listOf(0L until 4_700L, 9_300L until 10_500L), keep)
        assertEquals(5_900L, SilencePlan.length(keep))
        assertEquals("a short pause is untouched", 2_200L, SilencePlan.map(2_200, keep))
        assertEquals("speech after the cut moves earlier", 4_700L, SilencePlan.map(9_300, keep))
        assertNull("inside the cut", SilencePlan.map(7_000, keep))
    }

    @Test fun silenceAtTheEdgesIsTakenOutEntirely() {
        val keep = SilencePlan.keep(levels(30 to 20f, 10 to 900f, 30 to 20f))
        assertEquals(listOf(2_800L until 4_200L), keep)
        assertEquals(emptyList<LongRange>(), SilencePlan.keep(levels(40 to 10f)))
        assertEquals("all talk is all kept", listOf(0L until 3_000L), SilencePlan.keep(levels(30 to 900f)))
    }

    @Test fun aLineThatSpansACutIsJoinedAcrossIt() {
        val keep = listOf(0L until 4_700L, 9_300L until 10_500L)
        assertEquals(4_000L to 5_200L, SilencePlan.mapSpan(4_000, 9_800, keep))
        assertNull(SilencePlan.mapSpan(5_000, 9_000, keep))
    }

    @Test fun aToneShowsUpAtItsPitch() {
        val pcm = ShortArray(16_000) { (sin(2 * PI * 1_000 * it / 16_000) * 12_000).toInt().toShort() }
        val s = Spectro.compute(pcm)
        assertEquals((16_000 - 512) / 256 + 1, s.size); assertEquals(256, s[0].size)
        val loudest = s[10].indices.maxBy { s[10][it] }
        assertEquals(1_000.0, Spectro.hz(loudest), 40.0)
        assertTrue("well above the rest", s[10][loudest] - s[10][200] > 40)
        assertTrue(Spectro.compute(ShortArray(100)).isEmpty())
    }
}
