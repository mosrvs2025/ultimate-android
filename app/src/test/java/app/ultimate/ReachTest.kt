package app.ultimate

import app.ultimate.mesh.DeviceProfile
import app.ultimate.mesh.Kind
import app.ultimate.mesh.Reach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reaching your own devices when they are not on the same Wi-Fi: which addresses work, which are remembered and tried. */
class ReachTest {
    @Test fun addressesAreSortedIntoTheNetworksTheyBelongTo() {
        assertEquals(Reach.Via.Tailscale, Reach.classify("100.101.2.3", "tun0"))
        assertEquals("on mobile data the same range is the carrier's, not reachable", null, Reach.classify("100.80.1.1", "rmnet_data0"))
        assertEquals(Reach.Via.Local, Reach.classify("192.168.1.20", "wlan0"))
        assertEquals(Reach.Via.Vpn, Reach.classify("10.8.0.2", "wg0"))
        assertNull(Reach.classify("127.0.0.1", "lo")); assertNull(Reach.classify("169.254.3.3", "wlan0")); assertNull(Reach.classify("8.8.8.8", "rmnet0"))
        assertNull(Reach.classify("not.an.ip.addr")); assertNull(Reach.classify("300.1.1.1"))
    }

    @Test fun aDeviceTellsTheOthersItsPrivateNetworkAddressFirst() {
        val a = Reach.advertise(listOf("wlan0" to "192.168.1.20", "tun0" to "100.101.2.3", "lo" to "127.0.0.1", "rmnet0" to "100.70.0.9", "wlan0" to "192.168.1.20"))
        assertEquals(listOf("100.101.2.3", "192.168.1.20"), a)
    }

    @Test fun rememberedAddressesSurviveStorageAndOnlyAbsentDevicesAreTried() {
        val book = mapOf("fold" to listOf("192.168.1.20", "100.101.2.3"), "s21" to listOf("100.99.1.1"))
        assertEquals(book, Reach.decodeBook(Reach.encodeBook(book)))
        assertEquals("the private network address before the home one", listOf("100.101.2.3", "192.168.1.20"), Reach.toTry(book, alive = setOf("s21")))
        val all = Reach.toTry(book, emptySet(), listOf("203.0.113.5"))
        assertEquals(setOf("100.99.1.1", "100.101.2.3"), all.take(2).toSet())
        assertEquals("Wi-Fi after the private network ones, the typed one last", listOf("192.168.1.20", "203.0.113.5"), all.drop(2))
        assertEquals(emptyMap<String, List<String>>(), Reach.decodeBook("garbage\n\tno-id\nx\t"))
    }

    @Test fun theAddressesRideInTheDeviceProfile() {
        val p = DeviceProfile("SM-F956", Kind.Foldable, emptySet(), lends = false, addrs = listOf("100.101.2.3", "192.168.1.20"))
        assertEquals(p, DeviceProfile.fromPayload(p.toPayload()))
        assertEquals("an older device says nothing about addresses", emptyList<String>(), DeviceProfile.fromPayload(mapOf("model" to "x")).addrs)
        assertEquals(Reach.Via.Tailscale, Reach.via("100.101.2.3")); assertEquals(Reach.Via.Other, Reach.via("203.0.113.5"))
    }
}
