package app.ultimate.audio

import app.ultimate.audio.engine.Hush
import app.ultimate.audio.engine.HushNets
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The real model on made-up hiss. Skips where there is no desktop build of the engine; the arithmetic round it is in HushTest. */
class HushNetTest {
    private val model by lazy { listOf("app/src/hush/assets/hush/gtcrn.onnx", "src/hush/assets/hush/gtcrn.onnx").map(::File).first { it.exists() }.readBytes() }
    private fun able() { val r = runCatching { HushNets.make(model).close() }; r.exceptionOrNull()?.let { println("speech engine: $it") }; assumeTrue(r.isSuccess) }

    @Test fun hissGoes() {
        able()
        for (rate in listOf(16_000, 44_100, 48_000)) {
            val r = java.util.Random(4); val x = ShortArray(rate * 3) { (r.nextGaussian() * 1_500).toInt().toShort() }
            val t = System.nanoTime(); val y = Hush(rate, 1, { HushNets.make(model) }).use { it.process(x) + it.finish() }; val took = System.nanoTime() - t
            assertEquals(x.size, y.size)
            fun p(a: ShortArray) = a.drop(rate).sumOf { it.toDouble() * it }
            val db = 10 * log10(p(y) / p(x)); println("hiss at $rate Hz: %.1f dB, %.0f times as fast as it plays".format(db, 3e9 / took)); assertTrue("$db", db < -12)
        }
    }

    /** Give it a folder (HUSH_DIR) with 16-bit mono WAV files named *_in.wav and it writes what it makes of them next to them. */
    @Test fun yourOwnFiles() {
        val d = System.getenv("HUSH_DIR")?.let(::File); assumeTrue(d != null); able()
        d!!.listFiles { f -> f.name.endsWith("_in.wav") }!!.forEach { f ->
            val b = f.readBytes(); val w = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); val rate = w.getInt(24); val x = ShortArray((b.size - 44) / 2) { w.getShort(44 + it * 2) }
            val y = Hush(rate, 1, { HushNets.make(model) }).use { it.process(x) + it.finish() }
            val o = ByteBuffer.allocate(b.size).order(ByteOrder.LITTLE_ENDIAN).put(b, 0, 44); y.forEach { o.putShort(it) }; File(d, f.name.replace("_in", "_app")).writeBytes(o.array())
        }
    }
}
