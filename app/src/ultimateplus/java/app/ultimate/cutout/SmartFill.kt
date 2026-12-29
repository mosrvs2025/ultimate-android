package app.ultimate.cutout

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.nio.FloatBuffer

/** LaMa on ONNX Runtime. It needs a bit over a gigabyte while it works, so it is loaded for one job and let go right after. */
internal class SmartFill private constructor(private val file: File) : Filler {
    override val view = 3.4f; /* Seeing less, it paints a grey smudge. */ override val side = 512; override val most = 512
    override fun fill(rgb: IntArray, hole: BooleanArray, w: Int, h: Int): IntArray {
        require(w == side && h == side); val n = w * h; val env = OrtEnvironment.getEnvironment()
        val x = FloatArray(n * 3) { i -> (rgb[i % n] shr (16 - 8 * (i / n)) and 255) / 255f }; val m = FloatArray(n) { if (hole[it]) 1f else 0f }
        OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().div(2).coerceIn(1, 4)); o.setCPUArenaAllocator(false)
            env.createSession(file.absolutePath, o).use { s -> OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 3, h.toLong(), w.toLong())).use { a -> OnnxTensor.createTensor(env, FloatBuffer.wrap(m), longArrayOf(1, 1, h.toLong(), w.toLong())).use { b ->
                s.run(mapOf("image" to a, "mask" to b)).use { r -> val f = FloatArray(n * 3); (r[0] as OnnxTensor).floatBuffer.get(f)
                    return IntArray(n) { p -> if (!hole[p]) rgb[p] else (0..2).fold(0) { c, k -> (c shl 8) or (f[k * n + p] + 0.5f).toInt().coerceIn(0, 255) } } } } } } }
    }
    companion object {
        const val CAN = true
        /** Null when it isn't here, or there is no room for it just now. */
        fun of(c: Context): Filler? { if (!EraserFile.ready(c)) return null; app.ultimate.ai.ModelUse.mark(c, "eraser"); val m = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; return if (m.lowMemory || m.availMem < 1_500_000_000L) null else SmartFill(EraserFile.file(c)) }
        fun from(f: File): Filler = SmartFill(f)
    }
}
