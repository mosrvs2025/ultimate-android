package app.ultimate

import app.ultimate.core.QrLuma
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The camera scanner reads a QR out of a frame's brightness plane, including padded rows as cameras give them. Synthetic frames only. */
class QrLumaTest {
    private fun frame(text: String, w: Int, h: Int, stride: Int, scale: Int = 6): ByteArray {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 4))
        val y = ByteArray(stride * h) { 0xC8.toByte() } // a grey background, as a screen photographed is
        val ox = (w - m.width * scale) / 2; val oy = (h - m.height * scale) / 2
        for (r in 0 until m.height * scale) for (c in 0 until m.width * scale) if (m.get(c / scale, r / scale)) y[(oy + r) * stride + ox + c] = 0x20
        return y
    }

    @Test fun aLookCodeIsReadFromAFrame() {
        val code = "ULOOK1:Phosphor|Terminal|Mono|Terminal|Numbered|Plain|AsIs|6|false|Lists"
        assertEquals(code, QrLuma.decode(frame(code, 640, 480, 640), 640, 480))
        assertEquals("rows padded past the width, as many cameras give them", code, QrLuma.decode(frame(code, 640, 480, 704), 640, 480, 704))
    }

    @Test fun aFrameWithoutACodeGivesNothing() {
        assertNull(QrLuma.decode(ByteArray(640 * 480) { 0x80.toByte() }, 640, 480))
    }
}
