package app.ultimate.audio.edit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class EditLoadTest {
    @Test fun shortFilesAndMp3AreReadInOneGo() {
        assertEquals(1, EditLoad.parts(60_000, 8, "audio/mp4a-latm"))
        assertEquals(1, EditLoad.parts(3_600_000, 8, "audio/mpeg"))
        assertEquals(4, EditLoad.parts(3_600_000, 8, "audio/mp4a-latm"))
        assertEquals(2, EditLoad.parts(3_600_000, 2, "audio/flac"))
    }

    @Test fun waveShowsEachPartWhereItBelongsAndZeroWhereNotRead() {
        // Two parts of 1 s each (100 peaks of 10 ms each); the second part has read only its first 0.5 s.
        val a = FloatArray(100) { 0.5f }
        val b = FloatArray(50) { 1f }
        val w = EditLoad.wave(listOf(a, b), longArrayOf(0, 1000, 2000), 4)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 1f, 0f), w, 0f)
    }

    @Test fun mergeJoinsPartsInOrderWithPeaksAcrossTheJoin() {
        val dir = createTempDir()
        try {
            fun part(name: String, vararg v: Short): PcmCache.Part {
                val f = File(dir, name)
                f.writeBytes(ByteArray(v.size * 2).also { b -> v.forEachIndexed { i, s -> b[2 * i] = s.toByte(); b[2 * i + 1] = (s.toInt() shr 8).toByte() } })
                return PcmCache.Part(f, 100, 1, v.size.toLong())
            }
            // Rate 100 makes a peak block one frame long.
            val c = PcmCache.merge(listOf(part("a", 100, -200), part("b", 300)), File(dir, "out"))
            assertEquals(3, c.frames)
            assertArrayEquals(floatArrayOf(100 / 32768f, 200 / 32768f, 300 / 32768f), c.peaks, 1e-6f)
            assertEquals(6L, File(dir, "out").length())
            assertEquals(false, File(dir, "a").exists())
            c.close()
        } finally { dir.deleteRecursively() }
    }
}
