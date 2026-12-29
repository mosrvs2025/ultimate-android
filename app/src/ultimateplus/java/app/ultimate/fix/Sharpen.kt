package app.ultimate.fix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Takes a small square of a picture and gives it back four times as large: red, green and blue one after the other, 0 to 1. */
internal interface Lens : AutoCloseable { fun look(rgb: FloatArray, side: Int): FloatArray; override fun close() = Unit }

/** Real-ESRGAN's small general model by Xintao Wang and others (BSD-3-Clause), two and a half megabytes and in the app. */
internal class EsrganLens(b: ByteArray) : Lens { constructor(c: Context) : this(c.assets.open("fix/sharpen.onnx").use { it.readBytes() })
    private val env = OrtEnvironment.getEnvironment(); private val s = OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().div(2).coerceIn(1, 4)); env.createSession(b, o) }
    override fun look(rgb: FloatArray, side: Int) = OnnxTensor.createTensor(env, FloatBuffer.wrap(rgb), longArrayOf(1, 3, side.toLong(), side.toLong())).use { x -> s.run(mapOf(s.inputNames.first() to x)).use { r -> FloatArray(rgb.size * 16).also { (r[0] as OnnxTensor).floatBuffer.get(it) } } }
    override fun close() { runCatching { s.close() } } }

internal object Sharpen { /** The longest side that goes in; four times that comes out. */ const val IN = 1024; private const val CORE = 128; private const val EDGE = 12
    /** Square by square, each with a bit of what is around it so that the seams don't show. Null when [on] says stop. */
    fun up(b: Bitmap, lens: Lens, on: (Float) -> Boolean): Bitmap? { val w = b.width; val h = b.height; val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }; val out = Bitmap.createBitmap(w * 4, h * 4, Bitmap.Config.ARGB_8888); val side = CORE + 2 * EDGE; val inn = FloatArray(3 * side * side); val n = side * side; val row = IntArray(CORE * 4 * CORE * 4)
        val all = ((w + CORE - 1) / CORE) * ((h + CORE - 1) / CORE); var k = 0
        for (y0 in 0 until h step CORE) for (x0 in 0 until w step CORE) { if (!on(k.toFloat() / all)) { out.recycle(); return null }
            for (y in 0 until side) for (x in 0 until side) { val c = px[mirror(y0 + y - EDGE, h) * w + mirror(x0 + x - EDGE, w)]; val i = y * side + x; inn[i] = (c shr 16 and 255) / 255f; inn[n + i] = (c shr 8 and 255) / 255f; inn[2 * n + i] = (c and 255) / 255f }
            val got = lens.look(inn, side); keepColors(inn, got, side); val s4 = side * 4; val n4 = s4 * s4; val cw = min(CORE, w - x0) * 4; val ch = min(CORE, h - y0) * 4; fun v(i: Int) = (got[i].coerceIn(0f, 1f) * 255 + 0.5f).toInt()
            for (y in 0 until ch) for (x in 0 until cw) { val i = (y + EDGE * 4) * s4 + x + EDGE * 4; row[y * cw + x] = 0xFF shl 24 or (v(i) shl 16) or (v(n4 + i) shl 8) or v(2 * n4 + i) }
            out.setPixels(row, 0, cw, x0 * 4, y0 * 4, cw, ch); k++ }
        on(1f); return out }
    /** The model may bleed colour around an edge. Seen from as far as the small picture, the large one has to look the same: what differs there, smoothed so that grain and blocks don't come back, is taken out. */
    fun keepColors(inn: FloatArray, got: FloatArray, side: Int) { val n = side * side; val s4 = side * 4; val d = FloatArray(n); val t = FloatArray(n)
        for (c in 0..2) { for (y in 0 until side) for (x in 0 until side) { var s = 0f; for (v in 0..3) for (u in 0..3) s += got[c * n * 16 + (y * 4 + v) * s4 + x * 4 + u].coerceIn(0f, 1f); d[y * side + x] = inn[c * n + y * side + x] - s / 16 }
            repeat(2) { for (y in 0 until side) for (x in 0 until side) t[y * side + x] = (d[y * side + max(0, x - 1)] + 2 * d[y * side + x] + d[y * side + min(side - 1, x + 1)]) / 4; for (y in 0 until side) for (x in 0 until side) d[y * side + x] = (t[max(0, y - 1) * side + x] + 2 * t[y * side + x] + t[min(side - 1, y + 1) * side + x]) / 4 }
            for (y in 0 until s4) { val fy = ((y + 0.5f) / 4 - 0.5f).coerceIn(0f, side - 1f); val a = fy.toInt(); val b = min(side - 1, a + 1); val v = fy - a; for (x in 0 until s4) { val fx = ((x + 0.5f) / 4 - 0.5f).coerceIn(0f, side - 1f); val l = fx.toInt(); val r = min(side - 1, l + 1); val u = fx - l
                val i = c * n * 16 + y * s4 + x; got[i] = got[i].coerceIn(0f, 1f) + (d[a * side + l] * (1 - u) + d[a * side + r] * u) * (1 - v) + (d[b * side + l] * (1 - u) + d[b * side + r] * u) * v } } } }
    private fun mirror(i: Int, n: Int): Int { if (n == 1) return 0; val m = Math.floorMod(i, 2 * n - 2); return if (m < n) m else 2 * n - 2 - m } }

/** Old prints fade, and not every colour fades as fast. This stretches each back to where it probably was, never wildly. */
internal object Faded {
    /** For red, green and blue: what each of the 256 levels becomes. */
    fun plan(px: IntArray): Array<IntArray> { val n = Array(3) { IntArray(256) }; for (c in px) { n[0][c shr 16 and 255]++; n[1][c shr 8 and 255]++; n[2][c and 255]++ }
        fun at(h: IntArray, part: Double): Int { var left = px.size * part; for (i in 0..255) { left -= h[i]; if (left < 0) return i }; return 255 }
        val low = IntArray(3) { at(n[it], 0.004) }; val high = IntArray(3) { at(n[it], 0.996) }; val mid = IntArray(3) { at(n[it], 0.5) }
        // Where the middle should lie: the same for all three, or a faded red cast would stay.
        val scaled = DoubleArray(3) { ((mid[it] - low[it]).toDouble() / max(1, high[it] - low[it])).coerceIn(0.02, 0.98) }; val aim = scaled.average()
        return Array(3) { c -> val span = max(high[c] - low[c], 116); val g = (kotlin.math.ln(aim) / kotlin.math.ln(scaled[c])).coerceIn(0.75, 1.35); IntArray(256) { i -> val x = ((i - low[c]).toDouble() / span).coerceIn(0.0, 1.0).pow(g); (i * 0.15 + x * 255 * 0.85 + 0.5).toInt().coerceIn(0, 255) } } }
    fun fix(b: Bitmap): Bitmap { val w = b.width; val h = b.height; val s = 256f / max(w, h); val little = if (s < 1) Bitmap.createScaledBitmap(b, max(1, (w * s).toInt()), max(1, (h * s).toInt()), true) else b; val p = plan(IntArray(little.width * little.height).also { little.getPixels(it, 0, little.width, 0, 0, little.width, little.height) })
        val out = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true); val row = IntArray(w); for (y in 0 until h) { out.getPixels(row, 0, w, 0, y, w, 1); for (x in 0 until w) { val c = row[x]; row[x] = 0xFF shl 24 or (p[0][c shr 16 and 255] shl 16) or (p[1][c shr 8 and 255] shl 8) or p[2][c and 255] }; out.setPixels(row, 0, w, 0, y, w, 1) }; return out } }
