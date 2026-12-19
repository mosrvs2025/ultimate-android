package app.ultimate.drive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector

/**
 * Finds vehicles, bikes and people in a picture, on the phone: MediaPipe's object detector with EfficientDet-Lite0
 * (Apache-2.0, trained on COCO), the same model Room scan uses. Nothing is sent anywhere.
 */
class RoadDetector private constructor(private val od: ObjectDetector) : AutoCloseable {
    /** What is in [upright] (the picture the right way up), as boxes in fractions of it. */
    fun detect(upright: Bitmap): List<Seen> = read(upright) { it }

    /** Keep the backing pixels alive until the last consumer (signal colour / closer scan) finishes. */
    internal fun <T> read(upright: Bitmap, useResult: (List<Seen>) -> T): T {
        val w = upright.width.toFloat(); val h = upright.height.toFloat()
        val input = BitmapImageBuilder(upright).build()
        try {
            val result = od.detect(input)
            return useResult(result.detections().mapNotNull { d ->
                val c = d.categories().maxByOrNull { it.score() } ?: return@mapNotNull null
                val kind = RoadKind.of(c.categoryName()) ?: return@mapNotNull null
                val b = d.boundingBox()
                Seen(kind, (b.left / w).coerceIn(0f, 1f), (b.top / h).coerceIn(0f, 1f), (b.right / w).coerceIn(0f, 1f), (b.bottom / h).coerceIn(0f, 1f), c.score())
            })
        } finally { input.close() }
    }

    /** More input pixels per object in portrait. Extra detections are visual hints only. */
    fun closer(frame: Bitmap, full: List<Seen>, hood: Float): List<Seen> {
        if (frame.width >= frame.height) return emptyList()
        val band = DashHealth.band(frame.width,frame.height)
        val crop = Bitmap.createBitmap(frame,0,band.top,frame.width,band.height)
        return try {
            detect(crop).filter { it.top > .015f && it.bottom < .985f &&
                (it.kind.vehicle || it.kind == RoadKind.Person) && it.score >= .5f }
                .map { band.restore(it,frame.height) }
                .filter { s -> s.top < hood && full.none { RoadFilter.iou(it,s) >= .35f } }
        } finally { if (crop !== frame) crop.recycle() }
    }

    override fun close() { runCatching { od.close() } }

    companion object {
        const val MODEL = "efficientdet_lite0.tflite"

        /** Why the detector last failed to start, for the message and the tests. */
        @Volatile var lastError: String? = null

        /** The detector, or null when this phone can't run it (or the model is missing from this build). */
        fun create(context: Context): RoadDetector? = runCatching {
            ObjectDetector.createFromOptions(context, ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                .setRunningMode(RunningMode.IMAGE).setMaxResults(12).setScoreThreshold(0.4f)
                .setCategoryAllowlist(RoadKind.entries.map { it.label }).build())
        }.onFailure { lastError = "${it.javaClass.simpleName}: ${it.message}"; android.util.Log.w("RoadDetector", "detector didn't start", it) }
            .getOrNull()?.let { lastError = null; RoadDetector(it) }

        /** The camera's frame turned the right way up (the sensor's frames come sideways on most phones). */
        fun upright(frame: Bitmap, rotationDegrees: Int): Bitmap =
            if (rotationDegrees % 360 == 0) frame
            else Bitmap.createBitmap(frame, 0, 0, frame.width, frame.height, Matrix().apply { postRotate(rotationDegrees.toFloat()) }, true)
    }
}

