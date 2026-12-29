package app.ultimate.fix

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.io.File
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class FixTest {
    /** Only makes every dot four times as wide, so what comes out can be checked dot by dot. */
    private val plain = object : Lens { override fun look(rgb: FloatArray, side: Int) = FloatArray(rgb.size * 16) { i -> val n = side * side * 16; val c = i / n; val y = i % n / (side * 4); val x = i % (side * 4); rgb[c * side * side + y / 4 * side + x / 4] } }
    private fun off(a: Int, b: Int) = maxOf(abs((a shr 16 and 255) - (b shr 16 and 255)), abs((a shr 8 and 255) - (b shr 8 and 255)), abs((a and 255) - (b and 255)))
    @Test fun theSquaresFitTogether() { for ((w, h) in listOf(300 to 170, 128 to 128, 1 to 5, 129 to 3)) { val d = java.util.Random(4); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); for (y in 0 until h) for (x in 0 until w) b.setPixel(x, y, 0xFF shl 24 or d.nextInt(0xFFFFFF)); val u = Sharpen.up(b, plain) { true }!!; assertEquals(w * 4 to h * 4, u.width to u.height); for (y in 0 until h * 4 step 3) for (x in 0 until w * 4 step 3) assertTrue("$x $y", off(b.getPixel(x / 4, y / 4), u.getPixel(x, y)) <= 1) } }
    @Test fun itStops() { assertNull(Sharpen.up(Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888), plain) { it < 0.2f }) }
    private fun view(): Bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); val p = Paint(1); p.shader = LinearGradient(0f, 0f, 0f, 160f, 0xFF1040C0.toInt(), 0xFFF8F8F0.toInt(), Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null; p.color = 0xFF000000.toInt(); c.drawRect(0f, 120f, 90f, 160f, p); p.color = 0xFF20A030.toInt(); c.drawCircle(170f, 110f, 34f, p); p.color = 0xFFD02020.toInt(); c.drawCircle(60f, 60f, 20f, p) }
    private fun mean(a: Bitmap, b: Bitmap): Double { var s = 0L; for (y in 0 until a.height) for (x in 0 until a.width) s += off(a.getPixel(x, y), b.getPixel(x, y)); return s.toDouble() / a.width / a.height }
    @Test fun fadedColoursComeBack() { val good = view(); val old = good.copy(Bitmap.Config.ARGB_8888, true); for (y in 0 until 160) for (x in 0 until 240) { val c = old.getPixel(x, y); old.setPixel(x, y, 0xFF shl 24 or ((90 + (c shr 16 and 255) * 0.6).toInt() shl 16) or ((70 + (c shr 8 and 255) * 0.5).toInt() shl 8) or (60 + (c and 255) * 0.45).toInt()) }
        val was = mean(good, old); val now = mean(good, Faded.fix(old.copy(Bitmap.Config.ARGB_8888, true))); assertTrue("$was then $now", now < was * 0.45) }
    @Test fun goodAndFlatPicturesAreLeftAlone() { val g = view(); assertTrue("${mean(g, Faded.fix(g.copy(Bitmap.Config.ARGB_8888, true)))}", mean(g, Faded.fix(g.copy(Bitmap.Config.ARGB_8888, true))) < 22); val fog = Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF9A9AA0.toInt()) }; val f = Faded.fix(fog).getPixel(9, 9); assertTrue(Integer.toHexString(f), off(f, f and 0xFF shl 16 or (f and 0xFF shl 8) or (f and 0xFF)) < 40) }
    /** With the real file: SHARPEN=app/src/ultimateplus/assets/fix/sharpen.onnx */
    @Test fun theRealLens() { val f = System.getenv("SHARPEN")?.let(::File); assumeTrue(f != null); val good = view(); val small = Bitmap.createScaledBitmap(good, 60, 40, true); val t = System.nanoTime(); val u = EsrganLens(f!!.readBytes()).use { Sharpen.up(small, it) { true }!! }; val a = mean(good, u); val plain = Bitmap.createScaledBitmap(small, 240, 160, true)
        // An edge should be steeper than when it is only enlarged, and the picture as a whole still the same picture.
        fun edge(x: Bitmap) = (70 until 110).maxOf { off(x.getPixel(it, 145), x.getPixel(it + 1, 145)) }
        println("SHARPEN ${(System.nanoTime() - t) / 1_000_000} ms, off by $a, steepest step ${edge(u)}, only enlarged ${edge(plain)}"); assertTrue("$a", a < 5); assertTrue("${edge(u)} ${edge(plain)}", edge(u) > edge(plain) * 1.5) }
}
