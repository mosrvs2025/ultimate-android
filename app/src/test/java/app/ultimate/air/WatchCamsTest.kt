package app.ultimate.air

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchCamsTest {
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, '\n'.code.toByte(), 9)

    @Test fun framesRoundTrip() {
        val f = WatchCams.decode(WatchCams.encode("mesh-abc", "Z Fold6 · live", jpeg))!!
        assertEquals("mesh-abc", f.id); assertEquals("Z Fold6 · live", f.name); assertArrayEquals(jpeg, f.jpeg)
    }

    @Test fun namesCannotBreakTheHeader() {
        val f = WatchCams.decode(WatchCams.encode("id", "bad\tname\nhere", jpeg))!!
        assertEquals("badnamehere", f.name); assertArrayEquals(jpeg, f.jpeg)
    }

    @Test fun rejectsWhatIsNotAPicture() {
        assertNull(WatchCams.decode(byteArrayOf()))
        assertNull(WatchCams.decode("no newline".toByteArray()))
        assertNull(WatchCams.decode("id\tname\nnot a jpeg".toByteArray()))
        assertNull(WatchCams.decode("\tname\n".toByteArray() + jpeg))
    }

    @Test fun statusesRoundTrip() {
        WatchCams.Status.entries.forEach { assertEquals(it, WatchCams.parseStatus(WatchCams.status(it))) }
        assertNull(WatchCams.parseStatus("camstatus:what"))
        assertNull(WatchCams.parseStatus("hello"))
    }

    /** Decoding skips pixels by a power of two but never below watch size; the last step is an exact scale. */
    @Test fun decodesNoBiggerThanNeeded() {
        assertEquals(1, WatchCams.sample(320, 240))
        assertEquals(1, WatchCams.sample(640, 480))
        assertEquals(2, WatchCams.sample(1280, 720))
        assertEquals(4, WatchCams.sample(1920, 1080))
    }
}
