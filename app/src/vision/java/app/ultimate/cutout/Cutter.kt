package app.ultimate.cutout

import android.content.Context
import android.graphics.Bitmap
import app.ultimate.alfie.ModelFile
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter
import java.nio.ByteOrder

/** Finds the thing at a spot in a picture (0 to 1 each way). Null when there is nothing it can tell apart. */
internal interface Cutter : AutoCloseable { fun at(b: Bitmap, x: Float, y: Float, w: Int, h: Int): Veil?; override fun close() = Unit }

/** Magic Touch by Google (Apache 2.0), six megabytes and in the app. Nothing leaves the phone. */
internal class MagicCutter(c: Context) : Cutter {
    private val s = InteractiveSegmenter.createFromOptions(c, InteractiveSegmenter.InteractiveSegmenterOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath("magic_touch.tflite").build()).setOutputConfidenceMasks(true).setOutputCategoryMask(false).build())
    override fun at(b: Bitmap, x: Float, y: Float, w: Int, h: Int): Veil? {
        val small = Bitmap.createScaledBitmap(b, w, h, true).let { if (it === b || it.config != Bitmap.Config.ARGB_8888) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        val image = BitmapImageBuilder(small).build()
        try { s.segment(image, InteractiveSegmenter.RegionOfInterest.create(NormalizedKeypoint.create(x, y))).let { r -> val m = r.confidenceMasks().orElse(null)?.lastOrNull() ?: return null
            val f = ByteBufferExtractor.extract(m).order(ByteOrder.nativeOrder()).asFloatBuffer(); val p = FloatArray(m.width * m.height); f.rewind(); f.get(p); return Veil.of(p, m.width, m.height, x, y)?.let { if (it.w == w && it.h == h) it else Veil(w, h).with(it, true) } }
        } finally { image.close() }
    }
    override fun close() = s.close()
}

/** LaMa by Roman Suvorov and others (Apache 2.0), packed by OpenCV. It imagines what was behind a thing. */
internal object EraserFile : ModelFile("https://huggingface.co/opencv/inpainting_lama/resolve/aee6d22f0a13e5e35af1c9a1c3afd62841fc6f3f/inpainting_lama_2025jan.onnx",
    "inpainting_lama_2025jan.onnx", 92_591_623L, "7df918ac3921d3daf0aae1d219776cf0dc4e4935f035af81841b40adcf74fdf2", "eraser", 5_300_000_000L) {
    override val title get() = "Smart eraser"; override val why = "So things vanish from your photos more cleanly"
}
