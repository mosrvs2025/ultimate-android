package app.ultimate.mesh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteMathTest {
    @Test fun aTapShowsAtOnceThenTheDeviceDecides() {
        assertTrue(RemoteMath.torchLit(reported = false, tapped = true to 1_000L, now = 2_000L))
        assertFalse(RemoteMath.torchLit(reported = true, tapped = false to 1_000L, now = 2_000L))
        // After a while, what the device reports wins (it may have been turned off there).
        assertFalse(RemoteMath.torchLit(reported = false, tapped = true to 1_000L, now = 1_000L + RemoteMath.TRUST_TAP_MS))
        assertTrue(RemoteMath.torchLit(reported = true, tapped = null, now = 5L))
    }

    @Test fun asksAreLimitedPerDevice() {
        val l = RemoteMath.AskLimiter(20_000)
        assertTrue(l.allow("a", 0)); assertFalse(l.allow("a", 5_000)); assertTrue(l.allow("b", 5_000)); assertTrue(l.allow("a", 20_000))
    }

    @Test fun clipboardTextIsTrimmedAndCapped() {
        assertNull(RemoteMath.clip(null)); assertNull(RemoteMath.clip("   "))
        assertEquals("hi", RemoteMath.clip("  hi \n"))
        assertEquals(4_000, RemoteMath.clip("x".repeat(5_000))!!.length)
    }

    @Test fun torchTravelsInTheProfile() {
        val p = DeviceProfile("SM-F741U", Kind.entries.first(), emptySet(), lends = true, torch = true)
        assertTrue(DeviceProfile.fromPayload(p.toPayload()).torch)
        assertFalse(DeviceProfile.fromPayload(p.copy(torch = false).toPayload()).torch)
    }
}
