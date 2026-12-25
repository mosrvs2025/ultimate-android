package app.ultimate

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.speech.Segment
import app.ultimate.studio.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A whole film made and exported by the real media pipeline (the CI emulator): two plain-coloured pictures become clips, the second gets
 * captions, the cut a fade, and a label sits over part of it. The finished file is then looked at, moment by moment.
 */
@RunWith(AndroidJUnit4::class)
class StudioFilmTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun photosFadeCaptionsAndTextAllLandAtTheRightMoments() = runBlocking {
        val dir = File(context.cacheDir, "film-test").apply { deleteRecursively(); mkdirs() }
        fun plain(c: Int) = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        suspend fun clip(name: String, c: Int, from: Long) = StudioClip(id = name, uri = Uri.fromFile(StillMaker.fromBitmap(context, plain(c), dir)).toString(), name = name, sourceMs = StillMaker.LONGEST_MS, startMs = from, endMs = from + 3_000, still = true)
        val red = clip("red", Color.rgb(200, 0, 0), 0)
        // Captions are in the file's own time: 1.5 s after this clip's start at 4 s, for one second.
        val blue = clip("blue", Color.rgb(0, 0, 200), 4_000).copy(join = Join.Fade, captions = listOf(Segment(5_500, 6_500, "HELLO THERE")), captionStyle = CaptionStyle.Box)
        val p = StudioProject(name = "Film test", shape = CanvasShape.Square, clips = listOf(red, blue),
            layers = listOf(StudioLayer(kind = LayerKind.Text, text = "WIDE", startMs = 1_000, endMs = 2_000, fx = 0.5f, fy = 0.3f, size = 2f, color = 0x00FF00, style = LayerStyle.Label)))
        val out = StudioRenderer(context).export(p, {}, {}) {}
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, Uri.parse(out.uri))
            val length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertTrue("six seconds, not $length", length in 5_800..6_300)
            fun at(ms: Long) = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!
            fun Bitmap.mid(): Int = getPixel(width / 2, height / 2)
            fun Bitmap.count(x0: Int, x1: Int, y0: Int, y1: Int, f: (Int) -> Boolean): Int { var n = 0; for (x in width * x0 / 100 until width * x1 / 100 step 4) for (y in height * y0 / 100 until height * y1 / 100 step 4) if (f(getPixel(x, y))) n++; return n }
            assertTrue("red first", at(500).mid().let { Color.red(it) > 120 && Color.blue(it) < 90 })
            assertTrue("then blue", at(4_300).mid().let { Color.blue(it) > 120 && Color.red(it) < 90 })
            assertTrue("dark at the cut", at(3_000).mid().let { Color.red(it) + Color.green(it) + Color.blue(it) < 150 })
            val green = { c: Int -> Color.green(c) > 140 && Color.red(c) < 120 && Color.blue(c) < 120 }
            assertTrue("the label shows in its time", at(1_500).count(20, 80, 20, 40, green) > 50)
            assertEquals("and not before", 0, at(500).count(0, 100, 0, 100, green)); assertEquals("nor after", 0, at(2_500).count(0, 100, 0, 100, green))
            val white = { c: Int -> Color.red(c) > 170 && Color.green(c) > 170 }
            assertTrue("the caption shows 1.5 s into the second clip", at(5_000).count(0, 100, 60, 100, white) > 10)
            assertEquals("not before", 0, at(4_200).count(0, 100, 60, 100, white)); assertEquals("nor after", 0, at(5_800).count(0, 100, 60, 100, white))
        } finally { r.release(); context.contentResolver.delete(Uri.parse(out.uri), null, null); dir.deleteRecursively() }
        Unit
    }
}
