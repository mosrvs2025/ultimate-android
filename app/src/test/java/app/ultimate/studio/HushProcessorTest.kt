package app.ultimate.studio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import app.ultimate.audio.engine.HushNet
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

/** The cleaner in the editor: as much sound out as in, also when it is switched while playing. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class HushProcessorTest {
    private var open = 0
    private val same = { open++; object : HushNet { override fun step(from: FloatArray, to: FloatArray) { from.copyInto(to) }; override fun close() { open-- } } }
    private val x = ShortArray(48_000) { (sin(it * 0.05) * 9_000).toInt().toShort() }
    private fun run(p: HushProcessor, at: (Int) -> Unit = {}): ShortArray {
        p.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)); p.flush(); val out = ArrayList<Short>()
        fun take() { val o = p.output.order(ByteOrder.nativeOrder()); while (o.hasRemaining()) out += o.short }
        for (i in x.indices step 960) { at(i); val b = ByteBuffer.allocateDirect(1_920).order(ByteOrder.nativeOrder()); for (k in 0 until 960) b.putShort(x[i + k]); b.flip(); p.queueInput(b); assertEquals(0, b.remaining()); take() }
        p.queueEndOfStream(); take(); assertTrue(p.isEnded); return out.toShortArray()
    }
    private fun close(y: ShortArray) { assertEquals(x.size, y.size); assertTrue("off by ${x.indices.maxOf { abs(x[it] - y[it]) }}", x.indices.all { abs(x[it] - y[it]) < 200 }); assertEquals("nothing left open", 0, open) }

    @Test fun `as much comes out as went in`() = close(run(HushProcessor(same)))
    @Test fun `switched on and off while it plays`() { var on = false; close(run(HushProcessor(same) { on }) { i -> on = i in 9_600 until 28_800 }) }
    @Test fun `one that won't start leaves the preview alone, and stops an export`() {
        assertArrayEquals(x, run(HushProcessor({ error("no") }, sure = false)))
        assertThrows(IllegalStateException::class.java) { run(HushProcessor({ error("no") })) }
    }
}
