package app.ultimate

import app.ultimate.retouch.Develop
import app.ultimate.retouch.FILTERS
import app.ultimate.retouch.Look
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetouchTest {
    private val w = 40
    private val h = 30
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun flat(r: Int, g: Int, b: Int) = IntArray(w * h) { rgb(r, g, b) }
    private fun red(c: Int) = c shr 16 and 255
    private fun blue(c: Int) = c and 255
    private val mid = 15 * w + 20

    @Test fun aPlainLookChangesNothing() {
        val src = IntArray(w * h) { rgb(it % 256, (it * 3) % 256, (it * 7) % 256) }
        assertArrayEquals(src, Develop.apply(src, w, h, Look()))
    }

    @Test fun theDialsGoTheWayTheySay() {
        val src = flat(100, 100, 100)
        assertTrue(red(Develop.apply(src, w, h, Look(light = 0.5f))[mid]) > 100)
        assertTrue(red(Develop.apply(src, w, h, Look(light = -0.5f))[mid]) < 100)
        val warm = Develop.apply(src, w, h, Look(warmth = 0.5f))[mid]
        assertTrue(red(warm) > blue(warm))
        val grey = Develop.apply(flat(200, 60, 40), w, h, Look(mono = 1f))[mid]
        assertEquals(red(grey), blue(grey))
        val corner = Develop.apply(src, w, h, Look(vignette = 1f))
        assertTrue(red(corner[0]) < red(corner[mid]))
    }

    @Test fun everyFilterKeepsAlphaAndDoesSomething() {
        val src = IntArray(w * h) { rgb(it % 200, 90, 160) }
        for ((name, look) in FILTERS) {
            val out = Develop.apply(src, w, h, look)
            assertTrue(name, !out.contentEquals(src))
            assertTrue(name, out.all { it ushr 24 == 0xFF })
        }
        assertEquals(FILTERS.size, FILTERS.map { it.first }.distinct().size)
    }

    @Test fun piecesMatchTheWhole() {
        val src = IntArray(w * h) { rgb(it % 256, (it * 5) % 256, 80) }
        val look = FILTERS.first { it.first == "Film" }.second
        val out = IntArray(src.size)
        Develop.apply(src, w, h, look, out, 0, 11); Develop.apply(src, w, h, look, out, 11, h)
        assertArrayEquals(Develop.apply(src, w, h, look), out)
    }

    @Test fun enhanceLiftsADarkPictureAndMostlyLeavesAGoodOne() {
        val dark = IntArray(w * h) { val v = 10 + it % 60; rgb(v, v, v) }
        assertTrue(Develop.enhance(dark).light > 0.2f)
        val good = IntArray(w * h) { val v = 12 + it % 220; rgb(v, v, v) }
        val g = Develop.enhance(good)
        assertTrue(kotlin.math.abs(g.light) < 0.1f)
        assertTrue(g.contrast < 0.05f)
    }

    @Test fun smoothingSoftensSkinKeepsEdgesAndStaysInsideTheMask() {
        // Left half speckled, right half a very different colour.
        val src = IntArray(w * h) { if (it % w < 20) (if ((it + it / w) % 2 == 0) rgb(190, 140, 120) else rgb(170, 125, 105)) else rgb(20, 20, 20) }
        val mask = ByteArray(w * h) { if (it % w < 20 && it / w < 20) -1 else 0 }
        val out = Develop.smooth(src, w, h, mask, 0.8f)
        val a = 10 * w + 10
        assertTrue(kotlin.math.abs(red(out[a]) - red(out[a + 1])) < kotlin.math.abs(red(src[a]) - red(src[a + 1])))
        assertTrue(red(out[10 * w + 19]) > 150)
        assertEquals(src[25 * w + 10], out[25 * w + 10])
    }

    @Test fun paintColoursOnlyTheMask() {
        val px = flat(150, 110, 100); val mask = ByteArray(w * h) { if (it == mid) -1 else 0 }
        Develop.paint(px, mask, 0xB0203A, 0.8f)
        assertTrue(red(px[mid]) - blue(px[mid]) > 50)
        assertEquals(rgb(150, 110, 100), px[mid + 1])
    }

    @Test fun cropsStayInsideThePicture() {
        assertArrayEquals(intArrayOf(500, 0, 3000, 3000), Develop.crop(4000, 3000, 1, 1))
        assertArrayEquals(intArrayOf(0, 500, 3000, 3000), Develop.crop(3000, 4000, 1, 1))
        val c = Develop.crop(4000, 3000, 9, 16)
        assertTrue(c[2] <= 4000 && c[3] == 3000)
    }

    @Test fun savedLooksReadBack() {
        val l = Look(light = 0.25f, mono = 1f, grain = 0.3f)
        assertEquals(l, Look.read(l.text()))
        assertEquals(null, Look.read("1,2"))
        assertEquals(null, Look.read("a,b,c,d,e,f,g,h,i,j,k,l"))
    }
}
