package app.ultimate.drive

import android.graphics.Bitmap
import android.media.Image
import java.nio.ByteBuffer

/** Turns a camera picture in YUV 4:2:0 (any row and pixel stride) into colours, for the road-watch frames that come from a preview. */
object Yuv {
    fun toBitmap(img: Image): Bitmap {
        val (y, u, v) = img.planes
        val px = toArgb(img.width, img.height, y.buffer, y.rowStride, y.pixelStride, u.buffer, v.buffer, u.rowStride, u.pixelStride)
        return Bitmap.createBitmap(px, img.width, img.height, Bitmap.Config.ARGB_8888)
    }

    /** BT.601 limited range, the camera's usual YUV. */
    fun toArgb(w: Int, h: Int, y: ByteBuffer, yRow: Int, yPix: Int, u: ByteBuffer, v: ByteBuffer, uvRow: Int, uvPix: Int): IntArray {
        val out = IntArray(w * h)
        for (row in 0 until h) {
            val yBase = row * yRow; val uvBase = (row shr 1) * uvRow
            for (col in 0 until w) {
                val yy = ((y.get(yBase + col * yPix).toInt() and 0xff) - 16).coerceAtLeast(0) * 1192
                val i = uvBase + (col shr 1) * uvPix
                val uu = (u.get(i).toInt() and 0xff) - 128
                val vv = (v.get(i).toInt() and 0xff) - 128
                val r = ((yy + 1634 * vv + 512) shr 10).coerceIn(0, 255)
                val g = ((yy - 833 * vv - 400 * uu + 512) shr 10).coerceIn(0, 255)
                val b = ((yy + 2066 * uu + 512) shr 10).coerceIn(0, 255)
                out[row * w + col] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}
