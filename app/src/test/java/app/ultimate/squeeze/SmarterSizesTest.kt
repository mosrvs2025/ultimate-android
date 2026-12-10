package app.ultimate.squeeze.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmarterSizesTest {
    private val hevc = Capabilities(hevc = true, av1 = false)
    private fun clip(width: Int = 1920, height: Int = 1080, fps: Float = 30f, seconds: Int = 60, videoBps: Int = 17_000_000) = Source(
        (videoBps + 128_000L) * seconds / 8, seconds * 1000L, width, height, fps, videoBps, 128_000, true, false, "video/avc",
    )

    @Test fun thirtyIsTheReferenceRate() = assertEquals(30.0, Planner.temporalRate(30.0), 1e-9)

    @Test fun sixtyFramesCostLessThanDouble() {
        val r = Planner.temporalRate(60.0) / Planner.temporalRate(30.0)
        assertTrue("ratio $r", r in 1.6..1.75)
        val p30 = Planner.plan(clip(fps = 30f, videoBps = 40_000_000), Settings(), hevc)
        val p60 = Planner.plan(clip(fps = 60f, videoBps = 40_000_000), Settings(), hevc)
        assertTrue(p60.videoBitrate < p30.videoBitrate * 1.8)
        assertTrue(p60.videoBitrate > p30.videoBitrate)
    }

    @Test fun qualityRisesWithEveryIngredientAndSaturates() {
        assertTrue(Planner.quality(1.0, 1.0, 1.0) > Planner.quality(0.66, 1.0, 1.0))
        assertTrue(Planner.quality(1.0, 1.0, 1.0) > Planner.quality(1.0, 0.5, 1.0))
        val gainLow = Planner.quality(1.0, 1.0, 1.0) - Planner.quality(1.0, 1.0, 0.5)
        val gainHigh = Planner.quality(1.0, 1.0, 3.0) - Planner.quality(1.0, 1.0, 2.5)
        assertTrue("doubling bits matters less once clean", gainHigh < gainLow)
    }

    @Test fun tightBudgetsPickASmallerCleanFrame() {
        // 4K60 for five minutes into 120 MB: the best-scoring plan drops resolution rather than keeping 4K at the floor.
        val plan = Planner.plan(clip(3840, 2160, 60f, 300, 60_000_000), Settings(mode = Mode.TargetSize, targetMb = 120), hevc)
        assertNull(plan.skipReason)
        assertTrue("side ${plan.shortSide}", plan.shortSide < 2160)
        assertTrue(plan.estimatedBytes <= 120_000_000)
    }

    @Test fun calibrationNeedsAFewResultsAndUsesTheMedian() {
        assertEquals(1.0, Calibration.factor(listOf(100L to 120L, 100L to 120L)), 0.0)
        assertEquals(1.1, Calibration.factor(listOf(100L to 110L, 100L to 105L, 100L to 140L, 100L to 112L, 100L to 108L)), 1e-9)
        assertEquals("clamped", Calibration.MAX, Calibration.factor(List(5) { 100L to 200L }), 0.0)
        assertEquals("nonsense ignored", 1.0, Calibration.factor(listOf(0L to 5L, 100L to 0L, 100L to 9_000L)), 0.0)
    }

    @Test fun anOvershootingEncoderIsAskedForLess() {
        val src = clip(seconds = 120)
        val plain = Planner.plan(src, Settings(mode = Mode.TargetSize, targetMb = 40), hevc)
        val tuned = Planner.plan(src, Settings(mode = Mode.TargetSize, targetMb = 40), hevc, calibration = 1.15)
        assertTrue(tuned.videoBitrate < plain.videoBitrate)
        // What it will actually write (planned × 1.15) now lands within the target.
        assertTrue(tuned.estimatedBytes * 1.15 <= 40_000_000)
        assertEquals("presets ignore it", Planner.plan(src, Settings(), hevc).videoBitrate, Planner.plan(src, Settings(), hevc, 1.2).videoBitrate)
    }
}
