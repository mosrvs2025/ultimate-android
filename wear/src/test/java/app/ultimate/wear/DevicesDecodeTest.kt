package app.ultimate.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's device list, as WatchDeviceList.encode writes it, read back on the watch. */
class DevicesDecodeTest {
    @Test fun readsThePhonesList() {
        val l = DevicesActivity.decode("devices:a1\tGalaxy S10+\t1\t0\t1\t0\t1\tConnected · 80%\nb2\tZ Flip6\t0\t1\t0\t0\t0\tOut of reach")!!
        assertEquals(2, l.size)
        assertEquals(DevicesActivity.Device("a1", "Galaxy S10+", true, false, true, false, true, "Connected · 80%"), l[0])
        assertTrue(!l[1].online && l[1].camOn)
    }

    @Test fun meshOffAndOtherMessagesAreNotALIst() {
        assertNull(DevicesActivity.decode("devices:meshoff"))
        assertNull(DevicesActivity.decode("camstatus:none"))
        assertEquals(emptyList<DevicesActivity.Device>(), DevicesActivity.decode("devices:"))
    }
}
