package app.ultimate.drive

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer
import kotlin.math.ceil

/** PP-OCRv3 (Apache-2.0, PaddlePaddle) on ONNX Runtime: one small model finds text, one reads it. Both are in the app, and nothing leaves the phone. */
object SignReaders {
    /** Only the processors every recent phone has; the engine isn't packed for others. */
    fun able() = android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a") && android.os.Process.is64Bit()
    fun open(c: Context): SignEyes? = if (!able()) null else runCatching { c.assets.run { make(open("signs/find.onnx").use { it.readBytes() }, open("signs/read.onnx").use { it.readBytes() }) } }
        .onFailure { android.util.Log.w("SignReaders", "sign reader didn't start", it) }.getOrNull()

    internal fun make(find: ByteArray, read: ByteArray): SignEyes = Eyes(find, read)

    private class Eyes(find: ByteArray, read: ByteArray) : SignEyes {
        private val env = OrtEnvironment.getEnvironment()
        private fun load(b: ByteArray) = OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(2); o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); env.createSession(b, o) }
        private val finder = load(find); private val reader = load(read)
        private val letters = reader.metadata.customMetadata["character"].orEmpty().split("\n")

        override fun read(b: Bitmap): List<RoadWord> {
            val (w, h) = SignMath.size(b.width, b.height, b.width.coerceIn(480, 1088))
            val map = run(finder, pixels(b, w, h) { v, c -> (v - MEAN[c]) / SPREAD[c] }, w, h).first
            return SignMath.spots(map, w, h).filter { it.bottom - it.top <= h / 3 }.sortedByDescending { it.score }.take(MOST).mapNotNull { s ->
                val x = s.left * b.width / w; val y = s.top * b.height / h; val cw = ((s.right - s.left) * b.width / w).coerceIn(1, b.width - x); val ch = ((s.bottom - s.top) * b.height / h).coerceIn(1, b.height - y)
                if (cw < 6 || ch < 6) return@mapNotNull null
                val part = Bitmap.createBitmap(b, x, y, cw, ch); val rw = ceil(48f * cw / ch).toInt().coerceIn(16, 480)
                val (p, shape) = try { run(reader, pixels(part, rw, 48, 320) { v, _ -> v * 2f - 1f }, maxOf(rw, 320), 48) } finally { if (part !== b) part.recycle() }
                val (t, sure) = SignMath.text(p, shape[1].toInt(), shape[2].toInt(), letters)
                if (t.isBlank()) null else RoadWord(t, sure, x.toFloat() / b.width, y.toFloat() / b.height, (x + cw).toFloat() / b.width, (y + ch).toFloat() / b.height)
            }
        }

        private fun run(s: OrtSession, x: FloatArray, w: Int, h: Int): Pair<FloatArray, LongArray> = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 3, h.toLong(), w.toLong())).use { t ->
            s.run(mapOf("x" to t)).use { r -> (r[0] as OnnxTensor).let { o -> o.floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } to o.info.shape } } }

        /** Blue, green, red planes, as both models learned them; [min] pads the right with nothing. */
        private fun pixels(b: Bitmap, w: Int, h: Int, min: Int = 0, f: (Float, Int) -> Float): FloatArray {
            val s = if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true); val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h); if (s !== b) s.recycle()
            val wide = maxOf(w, min); val out = FloatArray(3 * wide * h)
            for (y in 0 until h) for (x in 0 until w) { val p = px[y * w + x]; val o = y * wide + x; for (c in 0..2) out[c * wide * h + o] = f(((p shr (8 * c)) and 255) / 255f, c) }
            return out
        }
        override fun close() { runCatching { finder.close() }; runCatching { reader.close() } }
    }
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f); private val SPREAD = floatArrayOf(0.229f, 0.224f, 0.225f)
    /** A busy street has shop fronts full of words; signs come out among the surest. */
    private const val MOST = 8
}
