package app.ultimate

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.episode.EpisodeMakerProbe
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** One scene of an episode, filmed by the real media pipeline (the CI emulator) and looked at: it moves, it fades, it has sound, and it is as long as it should be. */
@RunWith(AndroidJUnit4::class)
class EpisodeFilmTest {
    @Test fun aSceneBecomesAVideoWithAVoice() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext; val f = File(c.cacheDir, "episode-test.mp4"); val r = MediaMetadataRetriever()
        try { EpisodeMakerProbe.film(c, f); r.setDataSource(f.path); val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); assertTrue("four seconds, not $ms", ms in 3_800..4_300); assertEquals("yes", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
            assertEquals("720 1280", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) + " " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
            fun at(t: Long) = r.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!
            fun Bitmap.lit(): Int { var n = 0; for (x in 0 until width step 8) for (y in height / 5 until height * 4 / 5 step 8) if (Color.green(getPixel(x, y)) > 110) n++; return n }
            val dark = at(0).lit(); val early = at(1_200).lit(); val late = at(3_000).lit(); assertTrue("starts dark: $dark", dark < 60); assertTrue("the towers grow: $early to $late", late > early + 60)
        } finally { r.release(); f.delete() }; Unit }
}
