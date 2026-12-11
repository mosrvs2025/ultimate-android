package app.ultimate.squeeze.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sound in Squeeze: copied as is unless the original spends far more than it needs. */
class SqueezeSoundTest {
    private val hevc = Capabilities(hevc = true, av1 = false)

    private fun clip(audioBps: Int, hasAudio: Boolean = true, seconds: Int = 120, videoBps: Int = 17_000_000) = Source(
        sizeBytes = (videoBps.toLong() + audioBps) * seconds / 8, durationMs = seconds * 1000L, width = 1920, height = 1080, fps = 30f,
        videoBitrate = videoBps, audioBitrate = audioBps, hasAudio = hasAudio, isHdr = false, mime = "video/avc",
    )

    @Test fun phoneSoundAt256IsMade128() {
        val plan = Planner.plan(clip(256_000), Settings(preset = Preset.Small), hevc)
        assertTrue(plan.reencodeAudio)
        assertEquals(Planner.SHARE_AUDIO_BPS, plan.audioBitrate)
    }

    @Test fun modestSoundIsCopiedUntouched() {
        for (bps in listOf(96_000, 128_000, 160_000)) {
            val plan = Planner.plan(clip(bps), Settings(), hevc)
            assertFalse("$bps", plan.reencodeAudio)
            assertEquals(bps, plan.audioBitrate)
        }
    }

    @Test fun keepOriginalSoundAndRemoveAudioAreRespected() {
        val kept = Planner.plan(clip(256_000), Settings(keepOriginalSound = true), hevc)
        assertFalse(kept.reencodeAudio); assertEquals(256_000, kept.audioBitrate)
        val muted = Planner.plan(clip(256_000), Settings(muteAudio = true), hevc)
        assertFalse(muted.reencodeAudio); assertEquals(0, muted.audioBitrate)
        assertFalse(Planner.plan(clip(256_000, hasAudio = false), Settings(), hevc).reencodeAudio)
    }

    @Test fun shrinkingTheSoundMakesTheFileSmaller() {
        val s = Settings(preset = Preset.Tiny)
        val shrunk = Planner.plan(clip(256_000), s, hevc)
        val kept = Planner.plan(clip(256_000), s.copy(keepOriginalSound = true), hevc)
        assertEquals(shrunk.videoBitrate, kept.videoBitrate)
        // Two minutes at 128 kbps less: 1.92 MB saved.
        assertEquals(1_920_000.0, (kept.estimatedBytes - shrunk.estimatedBytes).toDouble(), 2_000.0)
    }

    @Test fun targetSizeSpendsTheSavedBitsOnThePicture() {
        val s = Settings(mode = Mode.TargetSize, targetMb = 10)
        val shrunk = Planner.plan(clip(256_000), s, hevc)
        val kept = Planner.plan(clip(256_000), s.copy(keepOriginalSound = true), hevc)
        assertTrue("${shrunk.videoBitrate} vs ${kept.videoBitrate}", shrunk.videoBitrate > kept.videoBitrate)
    }

    @Test fun editsKeepTheDecision() {
        val plan = Planner.plan(clip(256_000), Settings(speed = 2f), hevc)
        assertTrue(plan.reencodeAudio)
        assertEquals(Planner.SHARE_AUDIO_BPS, plan.audioBitrate)
    }
}
