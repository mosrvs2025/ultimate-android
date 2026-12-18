package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** Preview frames for road watch arrive as YUV with padded rows and interleaved colour; the colours must come out right. */
class YuvTest {
    private fun rgb(p: Int) = Triple((p shr 16) and 0xff, (p shr 8) and 0xff, p and 0xff)

    /** A 4x2 picture: left half one colour, right half another, rows padded to 8 bytes and colour interleaved (pixel stride 2) like most phones. */
    private fun picture(left: Triple<Int, Int, Int>, right: Triple<Int, Int, Int>): IntArray {
        val w = 4; val h = 2; val yRow = 8; val uvRow = 8
        val y = ByteBuffer.allocate(yRow * h); val u = ByteBuffer.allocate(uvRow); val v = ByteBuffer.allocate(uvRow)
        for (r in 0 until h) for (c in 0 until w) y.put(r * yRow + c, (if (c < 2) left.first else right.first).toByte())
        for (c in 0 until 2) { val s = if (c == 0) left else right; u.put(c * 2, s.second.toByte()); v.put(c * 2, s.third.toByte()) }
        return Yuv.toArgb(w, h, y, yRow, 1, u, v, uvRow, 2)
    }

    @Test fun greyWhiteAndBlackStayGreyWhiteAndBlack() {
        val px = picture(Triple(235, 128, 128), Triple(16, 128, 128))
        assertEquals(Triple(255, 255, 255), rgb(px[0])); assertEquals(Triple(0, 0, 0), rgb(px[3]))
        val grey = rgb(picture(Triple(126, 128, 128), Triple(126, 128, 128))[5])
        assertEquals(128, grey.first); assertEquals(grey.first, grey.second); assertEquals(grey.first, grey.third)
    }

    @Test fun redAndBlueComeOutRedAndBlue() {
        val px = picture(Triple(81, 90, 240), Triple(41, 240, 110))
        val red = rgb(px[4]); val blue = rgb(px[7])
        assertTrue("$red", red.first > 240 && red.second < 15 && red.third < 15)
        assertTrue("$blue", blue.third > 240 && blue.first < 15 && blue.second < 15)
        assertEquals(0xff, px[0] ushr 24)
    }
}
