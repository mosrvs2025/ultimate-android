package app.ultimate.gif

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class GifTest { private fun rgb(r: Int, g: Int, b: Int) = 0xFF shl 24 or (r shl 16) or (g shl 8) or b
    /** A made-up sunset with a ball flying across. */
    private fun scene(w: Int, h: Int, t: Int, noise: Int = 0): IntArray { val d = java.util.Random(t.toLong()); return IntArray(w * h) { i -> val x = i % w; val y = i / w; fun n() = if (noise == 0) 0 else d.nextInt(noise * 2 + 1) - noise; val bx = 10 + t * 7; if ((x - bx) * (x - bx) + (y - 30) * (y - 30) < 80) rgb(250, 240, 60) else rgb((255 - y * 180 / h + n()).coerceIn(0, 255), (120 - y * 60 / h + n()).coerceIn(0, 255), (60 + y * 120 / h + x * 40 / w + n()).coerceIn(0, 255)) } }
    private fun write(w: Int, h: Int, all: List<IntArray>, stay: Int = 8): ByteArray { val p = Palette.Maker().apply { all.forEach { seen(it) } }.make(); val o = ByteArrayOutputStream(); GifWriter(o, w, h, p).use { g -> all.forEach { g.add(it, stay) } }; return o.toByteArray() }
    /** Read back by Java's own GIF reader and laid on top of each other, the way a viewer does. */
    private fun read(b: ByteArray, w: Int, h: Int): List<IntArray> { val r = ImageIO.getImageReadersByFormatName("gif").next(); r.input = ImageIO.createImageInputStream(ByteArrayInputStream(b)); val on = IntArray(w * h); return List(r.getNumImages(true)) { i -> val m = r.read(i); val t = r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0"); val d = t.firstChild.attributes; val x0 = d.getNamedItem("imageLeftPosition").nodeValue.toInt(); val y0 = d.getNamedItem("imageTopPosition").nodeValue.toInt()
        for (y in 0 until m.height) for (x in 0 until m.width) { val c = m.getRGB(x, y); if (c ushr 24 != 0) on[(y + y0) * w + x + x0] = c }; on.copyOf() } }
    private fun off(a: IntArray, b: IntArray) = a.indices.sumOf { i -> listOf(16, 8, 0).sumOf { s -> abs((a[i] shr s and 255) - (b[i] shr s and 255)) } } / 3.0 / a.size
    @Test fun whatIsWrittenIsWhatIsSeen() { val w = 160; val h = 90; val all = List(20) { scene(w, h, it) }; val got = read(write(w, h, all), w, h); assertEquals(20, got.size); all.zip(got).forEachIndexed { i, (a, b) -> assertTrue("$i: ${off(a, b)}", off(a, b) < 4.0) } }
    @Test fun bigNoisyPicturesFillTheTableAndStillRead() { val w = 401; val h = 303; val all = List(3) { scene(w, h, it, 60) }; val got = read(write(w, h, all), w, h); all.zip(got).forEach { (a, b) -> assertTrue("${off(a, b)}", off(a, b) < 14.0) } }
    @Test fun everySizeReads() { for (w in 1..40) { val h = 41 - w; val d = java.util.Random(w.toLong()); val x = IntArray(w * h) { rgb(d.nextInt(256), d.nextInt(256), d.nextInt(256)) }; assertEquals(1, read(write(w, h, listOf(x)), w, h).size) }; for (n in 240..530) { val d = java.util.Random(n.toLong()); val x = IntArray(n) { rgb(d.nextInt(256), 0, 0) }; read(write(n, 1, listOf(x)), n, 1) } }
    @Test fun whatStandsStillCostsNothing() { val a = scene(200, 120, 1, 2); val one = write(200, 120, listOf(a)).size; val ten = write(200, 120, List(10) { a }).size; assertTrue("$one $ten", ten - one < 400); val noisy = write(200, 120, List(10) { scene(200, 120, 1).map { c -> c }.toIntArray() }).size; assertTrue(noisy < one * 2) }
    @Test fun fewColoursStayExact() { val x = IntArray(64) { if (it % 2 == 0) rgb(255, 255, 255) else rgb(0, 0, 0) }; val got = read(write(8, 8, listOf(x)), 8, 8)[0]; assertTrue(off(x, got) < 1.0) }
    @Test fun momentsAndTime() { val c = Cut(1_000, 2_000); assertEquals(24, c.moments.size); assertEquals(1_000L, c.moments.first()); assertTrue(c.moments.last() < 3_000); assertEquals(200, (0 until 24).sumOf { c.stay(it) }); Cut(0, 12_000, 0.5f).let { l -> assertEquals(Cut.MOST, l.moments.size); assertEquals(2_400, l.moments.indices.sumOf { l.stay(it) }) }; assertEquals(12, c.copy(speed = 2f).moments.size); assertEquals(48, c.copy(speed = 0.5f).moments.size)
        val b = c.copy(back = true).moments; assertEquals(46, b.size); assertEquals(b[1], b.last()); assertEquals(480 to 270, Cut.size(1920, 1080, 480)); assertEquals(300 to 200, Cut.size(300, 200, 480)) }
}
