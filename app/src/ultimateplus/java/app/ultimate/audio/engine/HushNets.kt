package app.ultimate.audio.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.nio.FloatBuffer

/** GTCRN by Xiaobin Rong and others (MIT), half a megabyte and in the app, on ONNX Runtime. Nothing leaves the phone. */
object HushNets {
    /** Only the processors every recent phone has; the engine isn't packed for others. */
    fun able() = android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a") && android.os.Process.is64Bit()
    fun open(c: Context): HushNet = make(c.assets.open("hush/gtcrn.onnx").use { it.readBytes() })
    internal fun make(b: ByteArray): HushNet = Net(b)

    private class Net(b: ByteArray) : HushNet {
        private val env = OrtEnvironment.getEnvironment()
        private val s = OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(1); o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); env.createSession(b, o) }
        private val names = listOf("conv_cache", "tra_cache", "inter_cache"); private val shapes = listOf(longArrayOf(2, 1, 16, 16, 33), longArrayOf(2, 3, 1, 1, 16), longArrayOf(2, 1, 33, 16))
        private var kept = shapes.map { FloatArray(it.fold(1L, Long::times).toInt()) }
        override fun step(from: FloatArray, to: FloatArray) {
            val t = ArrayList<OnnxTensor>(4)
            try { t += OnnxTensor.createTensor(env, FloatBuffer.wrap(from), longArrayOf(1, 257, 1, 2)); kept.forEachIndexed { i, k -> t += OnnxTensor.createTensor(env, FloatBuffer.wrap(k), shapes[i]) }
                s.run(mapOf("mix" to t[0], names[0] to t[1], names[1] to t[2], names[2] to t[3])).use { r -> (r[0] as OnnxTensor).floatBuffer.get(to); kept.forEachIndexed { i, k -> (r[i + 1] as OnnxTensor).floatBuffer.get(k) } }
            } finally { t.forEach { it.close() } }
        }
        override fun close() { runCatching { s.close() } }
    }
}
