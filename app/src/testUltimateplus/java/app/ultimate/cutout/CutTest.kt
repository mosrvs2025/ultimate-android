package app.ultimate.cutout

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A made-up place: sky, grass and a red ball. */
internal object Meadow {
    const val W = 900; const val H = 1200; const val X = 450f; const val Y = 760f; const val R = 130f
    fun draw(ball: Boolean = true): Bitmap { val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val dice = java.util.Random(3)
        val p = IntArray(W * H) { i -> val y = i / W; val n = dice.nextInt(26) - 13; if (y < 560) Color.rgb(120 + y / 12 + n / 6, 170 + y / 16 + n / 6, 235 + n / 6) else Color.rgb(70 + n, 140 + n + (y - 560) / 14, 58 + n) }
        b.setPixels(p, 0, W, 0, 0, W, H); if (ball) Canvas(b).drawCircle(X, Y, R, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(214, 40, 48) }); return b }
    /** Stands in for the model, which doesn't run off a phone: it sees the red. */
    val eye = object : Cutter { override fun at(b: Bitmap, x: Float, y: Float, w: Int, h: Int): Veil? { val s = Bitmap.createScaledBitmap(b, w, h, true); val p = IntArray(w * h); s.getPixels(p, 0, w, 0, 0, w, h); return Veil.of(FloatArray(p.size) { if (Color.red(p[it]) > Color.green(p[it]) + 50) 1f else 0f }, w, h, x, y) } }
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class CutTest {
    private fun pick(b: Bitmap): Veil { val v = Veil.over(b.width, b.height); return Meadow.eye.at(b, Meadow.X / b.width, Meadow.Y / b.height, v.w, v.h)!! }

    @Test fun onlyWhatHangsTogetherWithTheTouchIsPicked() {
        val w = 60; val h = 40; val p = FloatArray(w * h); for (y in 5..15) for (x in 5..15) p[y * w + x] = 0.9f; for (y in 25..35) for (x in 40..55) p[y * w + x] = 0.95f; p[2 * w + 50] = 0.45f
        val v = Veil.of(p, w, h, 10.5f / w, 10.5f / h)!!; assertEquals(255, v[10 * w + 10]); assertEquals("the other one", 0, v[30 * w + 45]); assertEquals("a faint smear", 0, v[2 * w + 50])
        assertNull("nothing there", Veil.of(p, w, h, 0.5f, 0.05f)); assertNotNull("just beside it", Veil.of(p, w, h, 17f / w, 10.5f / h)) }

    @Test fun rubbingAddsAndTakesAway() { val v = Veil(100, 100); assertTrue(v.empty); assertNull(v.box()); v.rub(0.2f, 0.5f, 0.8f, 0.5f, 0.05f, true); assertEquals(255, v[50 * 100 + 50]); assertEquals(0, v[20 * 100 + 50])
        v.box()!!.let { assertEquals(0.15f, it.left, 0.02f); assertEquals(0.85f, it.right, 0.02f) }; v.rub(0.5f, 0.3f, 0.5f, 0.7f, 0.1f, false); assertEquals(0, v[50 * 100 + 50]); assertEquals(255, v[50 * 100 + 22])
        val o = Veil(100, 100); o.rub(0.5f, 0.5f, 0.5f, 0.5f, 0.2f, true); assertEquals(255, v.with(o, true)[50 * 100 + 50]); assertEquals(0, v.with(o, true).with(o, false)[50 * 100 + 50]) }

    @Test fun aCutPieceIsOnlyThePieceAndKeepsItsColors() { val b = Meadow.draw(); val v = pick(b); val p = Cuts.piece(b, v, Behind.Nothing, false)!!
        assertEquals(2 * Meadow.R, p.width.toFloat(), 8f); assertEquals("a corner is see-through", 0, Color.alpha(p.getPixel(2, 2))); assertEquals(Color.rgb(214, 40, 48), p.getPixel(p.width / 2, p.height / 2))
        val edge = Cuts.piece(b, v, Behind.Nothing, true)!!; assertTrue(edge.width > p.width); assertEquals("a white rim", Color.WHITE, edge.getPixel(edge.width / 2, 2))
        val white = Cuts.piece(b, v, Behind.White, false)!!; assertEquals(b.width to b.height, white.width to white.height); assertEquals(Color.WHITE, white.getPixel(10, 10)); assertEquals(Color.rgb(214, 40, 48), white.getPixel(Meadow.X.toInt(), Meadow.Y.toInt())) }

    /** How far the erased part is from how the place looks without the ball, on average. */
    private fun off(b: Bitmap): Double { val t = Meadow.draw(false); var s = 0.0; var n = 0; for (y in 640..880 step 8) for (x in 330..570 step 8) { var a = 0; var c = 0; for (dy in 0..7) for (dx in 0..7) { a += Color.red(b.getPixel(x + dx, y + dy)) - Color.red(t.getPixel(x + dx, y + dy)); c += Color.green(b.getPixel(x + dx, y + dy)) - Color.green(t.getPixel(x + dx, y + dy)) }; s += abs(a / 64.0) + abs(c / 64.0); n++ }; return s / n }

    @Test fun erasingLeavesGrassAndNothingElseChanges() { val b = Meadow.draw(); val was = Meadow.draw(); val t = System.nanoTime(); val (at, old) = Cuts.erase(b, pick(b), PatchFill)!!; println("built in: ${(System.nanoTime() - t) / 1_000_000} ms, off ${off(b)}")
        assertTrue("off by ${off(b)}", off(b) < 8); for (y in 560 until 1200 step 3) for (x in 0 until 900 step 3) assertFalse("red at $x,$y", Color.red(b.getPixel(x, y)) > Color.green(b.getPixel(x, y)) + 40)
        for ((x, y) in listOf(5 to 5, 890 to 1190, 250 to 760, 450 to 580)) assertEquals("$x,$y", was.getPixel(x, y), b.getPixel(x, y))
        Canvas(b).drawBitmap(old, at.left.toFloat(), at.top.toFloat(), null); assertTrue("undone", b.sameAs(was)) }

    @Test fun aHoleOverEverythingDoesNotBreakIt() { val px = IntArray(40 * 40) { 0x336699 }; PatchFill.fill(px, BooleanArray(1600) { true }, 40, 40).also { assertEquals(1600, it.size) }; val thin = BooleanArray(1600) { it / 40 in 4..35 }; val o = PatchFill.fill(px, thin, 40, 40); assertTrue(o.all { it == 0x336699 }) }

    /** With the real download, on a computer that has it: SMART_ERASER=/path/to/inpainting_lama_2025jan.onnx */
    @Test fun theSmartEraserWorksWithItsRealFile() { val f = System.getenv("SMART_ERASER")?.let { java.io.File(it) }; Assume.assumeTrue(f?.exists() == true); val b = Meadow.draw(); val t = System.nanoTime(); Cuts.erase(b, pick(b), SmartFill.from(f!!)); println("smart: ${(System.nanoTime() - t) / 1_000_000} ms, off ${off(b)}"); assertTrue("off by ${off(b)}", off(b) < 8) }
}
