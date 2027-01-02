package app.ultimate.retouch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.nio.ByteBuffer

/** Where one face is: its points, 0..1 across and down the picture. Used only to know where skin, lips and cheeks are. */
internal class Face(val x: FloatArray, val y: FloatArray)

internal object Faces {
    private val OVAL = intArrayOf(10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109)
    private val EYE_A = intArrayOf(33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246)
    private val EYE_B = intArrayOf(362, 382, 381, 380, 374, 373, 390, 249, 263, 466, 388, 387, 386, 385, 384, 398)
    private val BROW_A = intArrayOf(70, 63, 105, 66, 107, 55, 65, 52, 53, 46)
    private val BROW_B = intArrayOf(300, 293, 334, 296, 336, 285, 295, 282, 283, 276)
    private val LIPS = intArrayOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185)
    private val MOUTH = intArrayOf(78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308, 415, 310, 311, 312, 13, 82, 81, 80, 191)
    private const val CHEEK_A = 205
    private const val CHEEK_B = 425

    /** The faces in a picture, found on this phone with the model that is already in the app. */
    fun find(c: Context, b: Bitmap): List<Face> {
        val options = FaceLandmarker.FaceLandmarkerOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build()).setNumFaces(6).build()
        val image = BitmapImageBuilder(if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)).build()
        return try { FaceLandmarker.createFromOptions(c, options).use { m -> m.detect(image).faceLandmarks().map { p -> Face(FloatArray(p.size) { p[it].x() }, FloatArray(p.size) { p[it].y() }) } } } finally { image.close() }
    }

    private fun path(f: Face, at: IntArray, w: Int, h: Int) = Path().apply { at.forEachIndexed { i, n -> val px = f.x[n] * w; val py = f.y[n] * h; if (i == 0) moveTo(px, py) else lineTo(px, py) }; close() }

    private fun mask(w: Int, h: Int, draw: Canvas.() -> Unit): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8); Canvas(b).draw()
        val row = b.rowBytes; val all = ByteArray(row * h); b.copyPixelsToBuffer(ByteBuffer.wrap(all)); b.recycle()
        return if (row == w) all else ByteArray(w * h) { all[it / w * row + it % w] }
    }

    private fun soft(w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; if (w >= 1f) maskFilter = BlurMaskFilter(w, BlurMaskFilter.Blur.NORMAL) }
    private fun wide(f: Face, w: Int) = kotlin.math.abs(f.x[454] - f.x[234]) * w

    /** Skin of the faces: the face's outline without eyes, brows and mouth. */
    fun skin(faces: List<Face>, w: Int, h: Int) = mask(w, h) { for (f in faces) {
        val size = wide(f, w); drawPath(path(f, OVAL, w, h), soft(size * 0.02f))
        val out = soft(size * 0.012f).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT); style = Paint.Style.FILL_AND_STROKE; strokeWidth = size * 0.025f }
        for (part in listOf(EYE_A, EYE_B, BROW_A, BROW_B, LIPS)) drawPath(path(f, part, w, h), out)
    } }

    fun lips(faces: List<Face>, w: Int, h: Int) = mask(w, h) { for (f in faces) {
        val p = path(f, LIPS, w, h); p.op(path(f, MOUTH, w, h), Path.Op.DIFFERENCE); drawPath(p, soft(wide(f, w) * 0.006f))
    } }

    fun cheeks(faces: List<Face>, w: Int, h: Int) = mask(w, h) { for (f in faces) { val size = wide(f, w)
        for (n in intArrayOf(CHEEK_A, CHEEK_B)) drawCircle(f.x[n] * w, f.y[n] * h, size * 0.09f, soft(size * 0.09f).apply { alpha = 170 })
    } }
}
