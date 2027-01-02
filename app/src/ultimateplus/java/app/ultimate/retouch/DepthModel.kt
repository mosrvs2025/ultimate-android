package app.ultimate.retouch

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import app.ultimate.alfie.ModelFile
import java.io.File
import java.nio.FloatBuffer

/** Depth Anything V2 Small (Apache 2.0): how near every part of a photo is. */
internal object DepthFile : ModelFile("https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model_quantized.onnx",
    "depth_anything_v2_small_q.onnx", 27_258_801L, "fcf51f1b230362b28690bb9d1809bf0431f29cad20534e3f589bd7285547f20d", "depth", 3_000_000_000L) {
    override val title get() = "Walk into a photo"; override val why = "So you can look around inside your photos"
}

internal object DepthModel {
    /** A grey picture of [photo]: white is nearest. The model is loaded for one photo and let go. */
    fun of(file: File, photo: Bitmap): Bitmap {
        val (w, h) = WalkMath.size(photo.width, photo.height)
        val small = Bitmap.createScaledBitmap(photo, w, h, true)
        val rgb = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        if (small !== photo) small.recycle()
        val env = OrtEnvironment.getEnvironment()
        OrtSession.SessionOptions().use { o ->
            o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().div(2).coerceIn(1, 4)); o.setCPUArenaAllocator(false)
            env.createSession(file.absolutePath, o).use { s ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(WalkMath.input(rgb)), longArrayOf(1, 3, h.toLong(), w.toLong())).use { x ->
                    s.run(mapOf(s.inputNames.first() to x)).use { r ->
                        val d = FloatArray(w * h).also { (r[0] as OnnxTensor).floatBuffer.get(it) }
                        return Bitmap.createBitmap(WalkMath.grey(d), w, h, Bitmap.Config.ARGB_8888)
                    }
                }
            }
        }
    }

    fun ready(c: Context) = DepthFile.ready(c)
}
