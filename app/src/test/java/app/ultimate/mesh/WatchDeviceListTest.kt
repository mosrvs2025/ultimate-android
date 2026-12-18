package app.ultimate.mesh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchDeviceListTest {
    private fun d(id: String, name: String, on: Boolean = true) = MeshDevices.Device(id, name, on, "Connected", camOn = false, torchOn = true, ringing = false, lends = true)

    @Test fun onlineFirstOneLineEachAndNoStrayTabs() {
        val text = WatchDeviceList.encode(listOf(d("2", "Z Flip6", on = false), d("1", "Galaxy\tS10+")))
        assertEquals("devices:1\tGalaxy S10+\t1\t0\t1\t0\t1\tConnected\n2\tZ Flip6\t0\t0\t1\t0\t1\tConnected", text)
    }

    @Test fun watchRequestsMapToActions() {
        assertEquals("abc" to MeshDevices.Action.Ring, WatchDeviceList.parse("device:ring:abc"))
        assertEquals("abc" to MeshDevices.Action.TorchOff, WatchDeviceList.parse("device:torchoff:abc"))
        assertEquals("a:b" to MeshDevices.Action.StartCamera, WatchDeviceList.parse("device:camera:a:b"))
        assertNull(WatchDeviceList.parse("device:wipe:abc")); assertNull(WatchDeviceList.parse("device:ring:")); assertNull(WatchDeviceList.parse("devices?"))
    }
}
