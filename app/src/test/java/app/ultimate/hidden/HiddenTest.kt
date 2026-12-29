package app.ultimate.hidden

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Made-up places only: the middle of the ocean and whole degrees. */
@RunWith(RobolectricTestRunner::class)
class HiddenTest {
    private val spot = ByteArray(500) { it.toByte() }
    private fun piece(id: String = "test-1") = Piece(id, "Hello", "Sam", 10.0, -30.0, 6, 1_000L, 0.8f, strokes = listOf(Stroke(-1, 0.02f, floatArrayOf(0f, 0.01f, 0f, 0.1f, 0.01f, 0f, 0.2f, 0.01f, 0.1f))), words = listOf(Words("Hi", -1, 0f, 0.2f, 0.15f)))
    private fun pack(p: Piece) = ByteArrayOutputStream().also { HiddenFile.write(p, spot, it) }.toByteArray()

    @Test fun `a piece survives being sent`() {
        val (p, s) = HiddenFile.read(ByteArrayInputStream(pack(piece())))!!
        assertEquals("Hello", p.title); assertEquals("Sam", p.by); assertEquals(0.2f, p.strokes[0].points[6], 0.001f); assertEquals("Hi", p.words[0].text); assertArrayEquals(spot, s); assertFalse("a sent one isn't yours", p.mine)
    }
    @Test fun `a file that isn't one, or lies, is refused`() {
        assertNull(HiddenFile.read(ByteArrayInputStream("nothing".toByteArray())))
        assertNull(HiddenFile.read(ByteArrayInputStream(pack(piece("../../evil")))))
        assertNull(HiddenFile.read(ByteArrayInputStream(pack(piece().copy(lat = 400.0)))))
        assertNull(HiddenFile.read(ByteArrayInputStream(pack(piece().copy(strokes = listOf(Stroke(-1, 9f, FloatArray(6))))))))
        assertNull(HiddenFile.read(ByteArrayInputStream(pack(piece().copy(strokes = List(500) { Stroke(-1, 0.02f, FloatArray(6)) })))))
    }
    @Test fun `ways and distances`() {
        assertEquals(111_195.0, HiddenMath.metres(0.0, 0.0, 1.0, 0.0), 50.0); assertEquals(90.0, HiddenMath.bearing(0.0, 0.0, 0.0, 1.0), 0.1)
        assertEquals("east", HiddenMath.compass(90.0)); assertEquals("north", HiddenMath.compass(359.0)); assertEquals("40 m", HiddenMath.far(44.0)); assertEquals("1.2 km", HiddenMath.far(1_230.0))
        assertTrue(HiddenMath.close(piece(), 30.0, 10)); assertFalse(HiddenMath.close(piece(), 200.0, 10))
    }
    @Test fun `after dark means dark there`() {
        val p = piece().copy(lat = 0.0, lon = 0.0, shows = Shows.Dark); val noon = 1_782_820_800_000L // 30 June 2026, 12:00 UTC
        assertFalse(HiddenMath.open(p, noon)); assertTrue(HiddenMath.open(p, noon + 12 * 3_600_000)); assertTrue(HiddenMath.open(p.copy(shows = Shows.Always), noon))
    }
    @Test fun `paint lands on the wall you look at`() {
        val at = HiddenMath.onWall(floatArrayOf(0.1f, 1f, 0f), floatArrayOf(0f, -1f, 0f))!!; assertEquals(0.1f, at[0], 1e-4f); assertEquals(0.01f, at[1], 1e-4f)
        assertNull("away from the wall", HiddenMath.onWall(floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, 1f, 0f))); assertNull("along it", HiddenMath.onWall(floatArrayOf(0f, 1f, 0f), floatArrayOf(1f, 0f, 0f)))
        val l = mutableListOf<Float>(); assertTrue(HiddenMath.add(l, floatArrayOf(0f, 0f, 0f))); assertFalse("a still hand adds nothing", HiddenMath.add(l, floatArrayOf(0.001f, 0f, 0f))); assertTrue(HiddenMath.add(l, floatArrayOf(0.1f, 0f, 0f)))
    }
    @Test fun `a line becomes a ribbon that knows how far along it is`() {
        val r = HiddenMath.ribbon(piece().strokes[0], 0f, 1f); assertEquals(3 * 16, r.size); assertEquals(0f, r[7], 0f); assertEquals(1f, r.last(), 0f); assertEquals(-1f, r[6], 0f); assertEquals(1f, r[14], 0f)
        assertEquals(0, HiddenMath.ribbon(Stroke(-1, 0.02f, FloatArray(3)), 0f, 1f).size)
    }
    @Test fun `kept, found once, and a returning piece stays yours`() {
        val d = Files.createTempDirectory("hidden").toFile(); val s = HiddenStore(d); s.keep(piece(), spot); assertTrue(s.pieces.value.single().mine)
        assertTrue(s.bring(ByteArrayInputStream(pack(piece())))!!.mine); assertEquals(1, s.pieces.value.size)
        val other = s.bring(ByteArrayInputStream(pack(piece("test-2"))))!!; assertFalse(other.mine); s.found("test-2", 5_000); s.found("test-2", 9_000)
        val again = HiddenStore(d); assertEquals(5_000L, again.pieces.value.first { it.id == "test-2" }.foundAt); assertArrayEquals(spot, again.spot("test-2")); again.remove("test-2"); assertEquals(1, HiddenStore(d).pieces.value.size)
    }
}
