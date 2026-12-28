package app.ultimate.frame

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import java.io.File

/** One of the frame's pictures, made for a round little screen. Must match the watch's PicsActivity. */
object WristPic {
    const val PATH = "/ultimate/pic"; const val ASK = "pics:"; const val SIDE = 450
    /** A message to the watch can't be larger than 100 KB. */
    const val MOST = 90_000

    /** "place\thow many\twords\n" and then the picture. No picture when there are none. */
    fun encode(at: Int, of: Int, words: String?, jpeg: ByteArray?): ByteArray = "$at\t$of\t${words.orEmpty().replace(Regex("[\\t\\n]"), " ").take(60)}\n".toByteArray() + (jpeg ?: ByteArray(0))
    /** The middle of it, square, and small enough to send. */
    fun small(f: File): ByteArray? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = generateSequence(1) { it * 2 }.first { minOf(o.outWidth, o.outHeight) / (it * 2) < SIDE } })!!
        // People are more often in the upper half of a tall picture than in the exact middle.
        val s = minOf(b.width, b.height); val x = (b.width - s) / 2; val y = ((b.height - s) * 0.4f).toInt(); val r = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888); Canvas(r).drawBitmap(b, Rect(x, y, x + s, y + s), Rect(0, 0, SIDE, SIDE), Paint(Paint.FILTER_BITMAP_FLAG))
        listOf(82, 70, 55, 40, 25).firstNotNullOfOrNull { q -> ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray().takeIf { it.size <= MOST } }
    }.getOrNull()
}
