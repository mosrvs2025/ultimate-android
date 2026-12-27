package app.ultimate

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.squeeze.engine.SameLookTrial
import app.ultimate.squeeze.engine.VideoCompressor
import app.ultimate.squeeze.model.Codec
import app.ultimate.squeeze.model.Plan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Smart sizes with a real encoder: the pieces are cut, encoded and compared, and the whole video comes out at what was found. A made-up picture only. */
@RunWith(AndroidJUnit4::class)
class SameLookDeviceTest {
    @Test fun itTriesAndPicks() = runBlocking {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext; val dir = File(c.cacheDir, "same-test").apply { deleteRecursively(); mkdirs() }
        val src = File(dir, "moving.mp4").also { f -> i.context.assets.open("moving.mp4").use { a -> f.outputStream().use { a.copyTo(it) } } }
        val plan = Plan(Codec.H264, 480, 270, resize = false, fps = null, videoBitrate = 900_000, audioBitrate = 0, estimatedBytes = 0); val compressor = VideoCompressor(c); val said = ArrayList<String>()
        try {
            val bps = SameLookTrial(c, compressor).bitrate(Uri.fromFile(src), plan, 8_000, 1_500_000, false, dir) { said += it; Log.i("SameLook", it) }
            Log.i("SameLook", "picked $bps"); assertNotNull("it could try: $said", bps); assertTrue("$bps", bps!! in 260_000..900_000)
            // The same frames are compared: a frame off, and this moving picture would lose far more.
            val first = Regex("([\\d.]+)% lost").find(said.first())!!.groupValues[1].toDouble(); assertTrue("$first% lost at the start", first < 12)
            assertTrue("nothing left behind", dir.list()!!.toList() == listOf("moving.mp4"))
            val out = File(dir, "out.mp4"); compressor.compress(Uri.fromFile(src), out, plan.copy(videoBitrate = bps), false, true) {}
            val r = MediaMetadataRetriever(); try { r.setDataSource(out.path); val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); assertTrue("the whole video, $ms ms", ms in 7_700..8_300) } finally { r.release() }
        } finally { dir.deleteRecursively() }
        Unit
    }
}
