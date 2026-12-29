package app.ultimate.paper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Made-up pages on made-up desks. */
object Desk {
    fun page(w: Int = 850, h: Int = 1100): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { val c = Canvas(this); c.drawColor(Color.rgb(248, 247, 243)); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 28, 32); textSize = 46f; isFakeBoldText = true }
        c.drawText("Maple Street Library", 90f, 130f, p); p.isFakeBoldText = false; p.textSize = 27f; val l = listOf("Dear Sam Example,", "", "Two books on your card are due back soon:", "The Quiet Orchard, and Knots for Beginners.", "", "Please return or renew them by January 14, 2027.", "You can renew twice, at the desk or by phone.", "", "Late books cost 10 cents a day.", "", "Thank you for reading with us."); l.forEachIndexed { i, t -> c.drawText(t, 90f, 220f + i * 48f, p) }
        p.color = Color.rgb(30, 90, 170); c.drawRect(90f, 880f, 360f, 960f, p); p.color = Color.WHITE; c.drawText("Card 0000", 130f, 930f, p) }
    fun on(q: Quad, dark: Int = Color.rgb(92, 66, 48), page: Bitmap = page(), w: Int = 1200, h: Int = 1600, shade: Boolean = true, seed: Int = 1): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(dark); val r = Random(seed); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Grain of the wood, and a pen lying there.
        repeat(160) { p.color = Color.argb(40, r.nextInt(60), r.nextInt(50), r.nextInt(40)); p.strokeWidth = 1f + r.nextInt(5); val y = r.nextInt(h).toFloat(); c.drawLine(0f, y, w.toFloat(), y + r.nextInt(-30, 30), p) }; p.color = Color.rgb(20, 40, 120); p.strokeWidth = 16f; c.drawLine(w * 0.02f, h * 0.2f, w * 0.07f, h * 0.6f, p)
        val m = Matrix(); m.setPolyToPoly(floatArrayOf(0f, 0f, page.width.toFloat(), 0f, page.width.toFloat(), page.height.toFloat(), 0f, page.height.toFloat()), 0, q.corners.flatMap { listOf(it.x * w, it.y * h) }.toFloatArray(), 0, 4); c.drawBitmap(page, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        if (shade) c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, h.toFloat(), w.toFloat(), 0f, Color.argb(120, 20, 10, 0), Color.argb(0, 0, 0, 0), Shader.TileMode.CLAMP) }) }
    val LEAN = Quad(Spot(0.18f, 0.14f), Spot(0.86f, 0.19f), Spot(0.92f, 0.88f), Spot(0.10f, 0.83f))
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperTest {
    private val c get() = ApplicationProvider.getApplicationContext<Context>()
    private fun near(want: Quad, got: Quad?, by: Float = 0.004f) { assertNotNull("no sheet found", got); assertTrue("off by ${got!!.far(want)}: $got", got.far(want) < by) }

    @Test fun findsASheet() {
        near(Desk.LEAN, PaperStore.find(Desk.on(Desk.LEAN))); near(Desk.LEAN, PaperStore.find(Desk.on(Desk.LEAN, Color.rgb(170, 160, 150))))
        val straight = Quad(Spot(0.1f, 0.1f), Spot(0.9f, 0.1f), Spot(0.9f, 0.9f), Spot(0.1f, 0.9f)); near(straight, PaperStore.find(Desk.on(straight)))
        val turned = Quad(Spot(0.30f, 0.12f), Spot(0.93f, 0.36f), Spot(0.70f, 0.90f), Spot(0.07f, 0.66f)); near(turned, PaperStore.find(Desk.on(turned)))
        val receipt = Quad(Spot(0.36f, 0.12f), Spot(0.62f, 0.13f), Spot(0.64f, 0.90f), Spot(0.35f, 0.89f)); near(receipt, PaperStore.find(Desk.on(receipt, page = Desk.page(400, 1300))))
    }
    /** A real sheet [tall] times as high as wide, leaned back and sideways, as a phone's camera sees it. */
    fun seen(tall: Double, back: Double, side: Double, spin: Double, w: Int = 1200, h: Int = 1600): Quad { val f = 0.75 * h; fun p(x: Double, y: Double): Spot { val x1 = x * Math.cos(spin) - y * Math.sin(spin); val y1 = x * Math.sin(spin) + y * Math.cos(spin); val y2 = y1 * Math.cos(back); val z2 = y1 * Math.sin(back); val x3 = x1 * Math.cos(side) + z2 * Math.sin(side); val z3 = -x1 * Math.sin(side) + z2 * Math.cos(side) + 1.6 * tall; return Spot((x3 / z3 * f / w + 0.5).toFloat(), (y2 / z3 * f / h + 0.5).toFloat()) }
        return Quad(p(-0.5, -tall / 2), p(0.5, -tall / 2), p(0.5, tall / 2), p(-0.5, tall / 2)) }
    @Test fun aLeaningPageKeepsItsShape() { for (tall in listOf(11 / 8.5, 297 / 210.0, 1.0, 2.6)) for ((b, s, r) in listOf(Triple(0.0, 0.0, 0.0), Triple(0.5, 0.0, 0.1), Triple(-0.45, 0.3, -0.2), Triple(0.2, -0.5, 0.05))) { val q = seen(tall, b, s, r); assertEquals("$tall leaned $b $s $r", tall.toFloat(), q.shape(1200, 1600)!!, 0.02f); val (w, h) = q.flat(1200, 1600); assertEquals(tall, h.toDouble() / w, 0.02) }
        val q = seen(11 / 8.5, 0.5, 0.2, 0.1); near(q, PaperStore.find(Desk.on(q))); assertEquals("a whole photo keeps its own shape", 1200 to 1560, Quad.WHOLE.flat(1200, 1560)) }
    /** Sixty sheets leaning every way on four tables, with grain and a pen beside them. The first version got 52 of these wrong. */
    @Test fun findsThemLeaningOnAnyTable() { val r = Random(7); val missed = ArrayList<String>(); val tables = listOf(Color.rgb(92, 66, 48), Color.rgb(60, 62, 66), Color.rgb(150, 120, 90), Color.rgb(185, 175, 165))
        repeat(60) { n -> val q = seen(listOf(11 / 8.5, 297 / 210.0, 2.4)[n % 3], r.nextDouble(-0.6, 0.6), r.nextDouble(-0.5, 0.5), r.nextDouble(-0.4, 0.4)); if (q.corners.any { it.x !in 0.01f..0.99f || it.y !in 0.01f..0.99f }) return@repeat
            val far = PaperStore.find(Desk.on(q, tables[n % 4], seed = n))?.far(q); if (far == null || far > 0.01f) missed += "$n: $far" }
        assertTrue("missed ${missed.size}: $missed", missed.size <= 1) }
    @Test fun seesNoSheetWhereThereIsNone() {
        val r = Random(4); assertNull(PageFinder.find(ByteArray(240 * 320) { (120 + r.nextInt(-9, 9)).toByte() }, 240, 320)); assertNull(PageFinder.find(ByteArray(240 * 320), 240, 320))
        val wood = Desk.on(Quad(Spot(0f, 0f), Spot(0.01f, 0f), Spot(0.01f, 0.01f), Spot(0f, 0.01f))); assertNull(PaperStore.find(wood))
    }
    @Test fun quickEnoughToFollow() { val b = Desk.on(Desk.LEAN); PaperStore.find(b); val t = System.nanoTime(); repeat(10) { PaperStore.find(b) }; val ms = (System.nanoTime() - t) / 1e7; println("PageFinder: %.1f ms a picture".format(ms)); assertTrue("$ms ms", ms < 200) }
    @Test fun takesOneWhenHeldStill() {
        val s = Steady(900); val q = Desk.LEAN; assertEquals(0f, s.see(q, 0)); assertTrue(s.see(q, 500) in 0.5f..0.6f); assertEquals(1f, s.see(q, 950)); s.took()
        assertEquals("not again on the same page", 0f, s.see(q, 5_000)); s.see(null, 5_100); s.see(q, 5_200); assertEquals(1f, s.see(q, 6_200))
        val shaky = Steady(900); var t = 0L; repeat(20) { i -> t += 200; val o = if (i % 2 == 0) 0f else 0.05f; assertTrue(shaky.see(q.with(0, Spot(q.a.x + o, q.a.y)), t) < 1f) }
    }
    @Test fun flattensAndTakesOutTheShadow() {
        val flat = PaperStore.flatten(Desk.on(Desk.LEAN), Desk.LEAN, Look.Clean, 1000); fun lum(x: Float, y: Float) = flat.getPixel((x * flat.width).toInt(), (y * flat.height).toInt()).let { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3 }
        for (x in listOf(0.05f, 0.5f, 0.95f)) for (y in listOf(0.04f, 0.70f, 0.96f)) assertTrue("paper at $x,$y is ${lum(x, y)}", lum(x, y) > 235)
        val card = flat.getPixel((0.12f * flat.width).toInt(), (0.84f * flat.height).toInt()); assertTrue("the blue card stays blue: ${Integer.toHexString(card)}", Color.blue(card) > Color.red(card) + 60)
        var ink = 0; for (y in (flat.height * 0.09).toInt() until (flat.height * 0.13).toInt()) for (x in 0 until flat.width) if (Color.green(flat.getPixel(x, y)) < 70) ink++; assertTrue("$ink", ink > 300)
        File("build/paper").mkdirs(); mapOf("before" to Desk.on(Desk.LEAN), "clean" to flat, "ink" to PaperStore.flatten(Desk.on(Desk.LEAN), Desk.LEAN, Look.Ink, 1000)).forEach { (n, b) -> File("build/paper/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun pdf(name: String, vararg pages: String, password: String = "", turn: Int = 0, picture: Bitmap? = null): Uri { PDFBoxResourceLoader.init(c); val f = File(c.cacheDir, name)
        PDDocument().use { d -> for (t in pages) { val p = PDPage(PDRectangle.LETTER); p.rotation = turn; d.addPage(p); PDPageContentStream(d, p).use { s -> if (picture != null) s.drawImage(JPEGFactory.createFromImage(d, picture, 0.97f), 50f, 50f, 500f, 500f); s.beginText(); s.setFont(PDType1Font.HELVETICA, 20f); s.newLineAtOffset(72f, 700f); s.showText(t); s.endText() } }
            if (password.isNotEmpty()) d.protect(com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(password, password, com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission())); d.save(f) }; return Uri.fromFile(f) }
    private fun made(store: PaperStore, s: List<Sheet>, weight: Weight = Weight.Normal, password: String = "") = File.createTempFile("out", ".pdf", c.cacheDir).also { f -> f.outputStream().use { Pdfs.write(c, store, s, it, weight, "Test", password) } }

    @Test fun mergesSplitsAndKeepsTextAsText() { val store = PaperStore(c); val a = store.pdf(pdf("a.pdf", "first page", "second page")); val b = store.pdf(pdf("b.pdf", "third page")); assertEquals(2, a.size)
        val f = made(store, listOf(b[0], a[1], a[0])); PDDocument.load(f).use { assertEquals(3, it.numberOfPages); assertEquals("Test", it.documentInformation.title) }
        assertEquals(listOf("third page", "second page", "first page"), (0..2).map { Pdfs.text(c, f, it) }); val one = made(store, listOf(a[1])); PDDocument.load(one).use { assertEquals(1, it.numberOfPages) }; assertEquals("second page", Pdfs.text(c, one, 0)) }
    @Test fun aPhotoAndAPdfInOne() { val store = PaperStore(c); val p = store.photo(Desk.on(Desk.LEAN)); near(Desk.LEAN, p.quad); val f = made(store, listOf(p) + store.pdf(pdf("a.pdf", "typed"))); PDDocument.load(f).use { d -> assertEquals(2, d.numberOfPages); assertEquals(612f, d.getPage(0).mediaBox.width, 1f); assertTrue(d.getPage(0).mediaBox.height > 600) }; assertTrue("${f.length()}", f.length() in 20_000..2_500_000) }
    @Test fun passwords() { val store = PaperStore(c); val u = pdf("l.pdf", "secret", password = "maple"); val e = runCatching { store.pdf(u) }.exceptionOrNull() as Pdfs.Locked; assertFalse(e.tried); assertTrue((runCatching { store.pdf(u, "oak") }.exceptionOrNull() as Pdfs.Locked).tried)
        val s = store.pdf(u, "maple"); assertEquals("secret", Pdfs.text(c, store.file(s[0]), 0)); val f = made(store, s, password = "birch"); assertTrue(runCatching { PDDocument.load(f) }.isFailure); PDDocument.load(f, "birch").use { assertEquals(1, it.numberOfPages); assertEquals(256, it.encryption.length) } }
    @Test fun inkLandsWhereYouPutIt() { val box = PDRectangle(600f, 800f); fun p(r: Int) = Pdfs.place(Spot(0.25f, 0.10f), box, r)
        assertEquals(150f to 720f, p(0)); val (x9, y9) = p(90); assertEquals(60f, x9, 0.1f); assertEquals(200f, y9, 0.1f); val (x8, y8) = p(180); assertEquals(450f, x8, 0.1f); assertEquals(80f, y8, 0.1f); val (x7, y7) = p(270); assertEquals(540f, x7, 0.1f); assertEquals(600f, y7, 0.1f)
        val s = Sheet("a", "b", ink = listOf(Stroke(listOf(Spot(0.2f, 0.1f)), 0.01f, 0))); assertEquals(Spot(0.9f, 0.2f), s.turned().ink[0].points[0]); var t = s; repeat(4) { t = t.turned() }; assertEquals(0, t.turn); assertTrue(t.ink[0].points[0].let { abs(it.x - 0.2f) < 1e-4 && abs(it.y - 0.1f) < 1e-4 }) }
    @Test fun signsAPdf() { val store = PaperStore(c); val a = store.pdf(pdf("a.pdf", "sign here", turn = 90))[0].copy(ink = listOf(Stroke(listOf(Spot(0.5f, 0.5f), Spot(0.7f, 0.5f)), 0.01f, 0xFF14213D.toInt()))); val f = made(store, listOf(a)); assertEquals("sign here", Pdfs.text(c, f, 0)); val g = made(store, listOf(a.copy(ink = emptyList()))); assertTrue(f.length() > g.length()); PDDocument.load(f).use { assertEquals(90, it.getPage(0).rotation) } }
    @Test fun smallIsSmaller() { val r = Random(2); val b = Bitmap.createBitmap(2400, 2400, Bitmap.Config.ARGB_8888); val px = IntArray(2400 * 2400) { i -> val v = ((i % 2400) / 12 + (i / 2400) / 14 + r.nextInt(30)).coerceIn(0, 255); Color.rgb(v, 255 - v, 120) }; b.setPixels(px, 0, 2400, 0, 0, 2400, 2400)
        val store = PaperStore(c); val s = store.pdf(pdf("big.pdf", "words stay", picture = b)); val was = made(store, s).length(); val f = made(store, s, Weight.Small); assertTrue("$was to ${f.length()}", f.length() < was / 3); assertEquals("words stay", Pdfs.text(c, f, 0)) }
    @Test fun aSplitKeepsTheFileUntilBothAreGone() { val store = PaperStore(c); val s = store.pdf(pdf("a.pdf", "one", "two")); store.put(Paper("p", "All", 1, s)); store.put(Paper("q", "Part", 2, listOf(s[1].copy(id = "x")))); val f = store.file(s[0]); store.remove("p"); assertTrue(f.exists()); store.remove("q"); assertFalse(f.exists()) }
    @Test fun comesBackAsItWas() { val p = Paper("id", "Letter \"home\"", 5, listOf(Sheet("a", "a.jpg", quad = Quad(Spot(0.1f, 0.2f), Spot(0.9f, 0.2f), Spot(0.9f, 0.8f), Spot(0.1f, 0.8f)), look = Look.Ink, turn = 3, ink = listOf(Stroke(listOf(Spot(0.5f, 0.25f)), 0.5f, -5))))); assertEquals(p, PaperJson.read(PaperJson.write(p))) }
    @Test fun aSignatureKeepsItsShape() { val drawn = listOf(Stroke(listOf(Spot(0.2f, 0.4f), Spot(0.6f, 0.8f), Spot(0.4f, 0.6f), Spot(0.6f, 0.4f)), 0.012f, 1)); val (t, h) = Autograph.tight(drawn, 0.45f)!!; assertEquals(0.45f, h, 0.001f); val on = Autograph.on(t, h, Spot(0.5f, 0.5f), 0.4f, 1.3f)[0].points; assertEquals(0.4f, on.maxOf { it.x } - on.minOf { it.x }, 0.001f); assertEquals(0.4f * 0.45f / 1.3f, on.maxOf { it.y } - on.minOf { it.y }, 0.001f); assertNull(Autograph.tight(emptyList(), 0.45f)) }
    @Test fun aGoodFileName() { assertEquals("a-b-c.pdf", fileName("a/b:c")); assertEquals("Scan.pdf", fileName("..")) }
    @Test fun theCameraPictureIsTurnedUpright() { val b = java.nio.ByteBuffer.wrap(ByteArray(8 * 2) { it.toByte() }); val (o, w, h) = upright(b, 8, 1, 4, 2, 90, 300); assertEquals(2 to 4, w to h); assertEquals(listOf<Byte>(8, 0, 9, 1, 10, 2, 11, 3), o.toList()) }
}
