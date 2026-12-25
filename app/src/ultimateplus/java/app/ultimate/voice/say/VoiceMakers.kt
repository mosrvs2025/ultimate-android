package app.ultimate.voice.say

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Runs Kokoro on the phone's processor with ONNX Runtime (MIT). */
object VoiceMakers {
    /** Only the processors every recent phone has; the engine isn't packed for others. */
    fun able(c: Context) = android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a") && android.os.Process.is64Bit()

    fun open(c: Context, model: File): VoiceMaker {
        val env = OrtEnvironment.getEnvironment()
        val s = OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().div(2).coerceIn(2, 4)); o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); env.createSession(model.path, o) }
        return object : VoiceMaker {
            override fun make(ids: LongArray, style: FloatArray, speed: Float): FloatArray =
                OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { i ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(style), longArrayOf(1, style.size.toLong())).use { st ->
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(speed)), longArrayOf(1)).use { sp ->
                            s.run(mapOf("input_ids" to i, "style" to st, "speed" to sp)).use { r -> (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } }
                        }
                    }
                }
            override fun close() { s.close() }
        }
    }
}
