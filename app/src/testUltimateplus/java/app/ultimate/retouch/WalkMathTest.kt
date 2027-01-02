package app.ultimate.retouch

import org.junit.Assert.*
import org.junit.Test

class WalkMathTest {
    @Test fun theModelGetsWholePatchesWithTheLongSideAt518() {
        assertEquals(518 to 392, WalkMath.size(4000, 3000))
        assertEquals(392 to 518, WalkMath.size(3000, 4000))
        val (w, h) = WalkMath.size(6000, 100)
        assertTrue(w % 14 == 0 && h == 14)
    }

    @Test fun pixelsComeOutByColorNotByPixel() {
        val x = WalkMath.input(intArrayOf(0xFF0000, 0x00FF00))
        assertEquals(6, x.size)
        assertTrue(x[0] > 2f && x[1] < -2f)   // red: on, then off
        assertTrue(x[2] < -2f && x[3] > 2f)   // green: off, then on
    }

    @Test fun nearestIsWhiteAndAFlatPictureStaysFlat() {
        assertEquals(listOf(0xFF000000.toInt(), -1), WalkMath.grey(floatArrayOf(2f, 9f)).toList())
        assertTrue(WalkMath.grey(floatArrayOf(3f, 3f, 3f)).all { it == 0xFF808080.toInt() })
    }

    @Test fun lookingStopsAtTheEdges() {
        assertEquals(0f to -0f, WalkMath.look(0f, 0f))
        assertEquals(0.35f to -0.22f, WalkMath.look(9f, 9f))
    }

    @Test fun onlyWellFormedMessagesFromTheWatchCount() {
        assertEquals(WalkLinks.Said.Save, WalkLinks.parse("walk:save"))
        assertEquals(WalkLinks.Said.Look(1f, -0.5f), WalkLinks.parse("walk:400:-50"))
        assertNull(WalkLinks.parse("walk:a:1"))
        assertNull(WalkLinks.parse("walkie:1:2"))
        assertFalse(WalkLinks.receive("walkie:1:2"))
    }
}
