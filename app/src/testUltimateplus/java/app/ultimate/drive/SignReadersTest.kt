package app.ultimate.drive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The real models on drawn signs. Skips where the models or a desktop build of the engine aren't there; the arithmetic round them is in RoadSignsTest. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], application = android.app.Application::class)
class SignReadersTest {
    private fun eyes(): SignEyes { val d = listOf("app/src/ultimateplus/assets/signs", "src/ultimateplus/assets/signs").map(::File).firstOrNull { File(it, "find.onnx").exists() }; assumeTrue(d != null)
        val e = runCatching { SignReaders.make(File(d, "find.onnx").readBytes(), File(d, "read.onnx").readBytes()) }; e.exceptionOrNull()?.let { println("sign engine: $it") }; assumeTrue(e.isSuccess); return e.getOrThrow() }
    private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER }
    private fun scene(w: Int, h: Int, draw: (Canvas) -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.rgb(120, 140, 120)); draw(c) }

    /** A 24 by 30 inch sign as a 1080-wide upright picture shows it from [m] metres. */
    private fun limit(m: Float, n: String) = scene(1080, 633) { c -> val s = 1371f / m; val x = 820f; val y = 300f; val p = Paint().apply { color = Color.WHITE }
        c.drawRect(x - .305f * s, y - .38f * s, x + .305f * s, y + .38f * s, p); bold.color = Color.BLACK; bold.textSize = .14f * s
        c.drawText("SPEED", x, y - .2f * s, bold); c.drawText("LIMIT", x, y - .05f * s, bold); bold.textSize = .35f * s; c.drawText(n, x, y + .28f * s, bold) }

    @Test fun readsASpeedLimit() { eyes().use { e -> for (m in listOf(8f, 12f, 16f, 20f)) { val r = e.read(limit(m, "35")); println("sign at $m m: ${r.map { it.text to it.score }} -> ${SignText.read(r)}"); if (m <= 12f) assertEquals("$m m", listOf(RoadSign(SignKind.Limit, 35)), SignText.read(r)) } } }

    @Test fun readsWordsOnTheRoad() { eyes().use { e -> val b = scene(640, 640) { c -> c.drawColor(Color.rgb(70, 70, 72)); bold.color = Color.rgb(225, 225, 220); bold.textSize = 90f; c.drawText("SIGNAL", 320f, 330f, bold) }
        assertEquals(listOf(RoadSign(SignKind.Signal)), SignText.read(e.read(b).map(SignLook.road(true, .68f)::whole))) } }

    @Test fun aPlateIsNoSign() { eyes().use { e -> val b = scene(1080, 633) { c -> c.drawRect(400f, 280f, 680f, 400f, Paint().apply { color = Color.WHITE }); bold.color = Color.BLUE; bold.textSize = 60f; c.drawText("ZZZ 0000", 540f, 362f, bold) }; assertTrue(SignText.read(e.read(b)).isEmpty()) } }
}
