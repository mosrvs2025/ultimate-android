package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The car network's QR is the standard Wi-Fi QR, so phones' camera apps read it too; odd characters must survive the trip. */
class CarNetTest {
    @Test fun aNetworkSurvivesTheQr() {
        val j = CarNet.Join("AndroidShare_4821", "k7m2p9q4r8s3t6v5")
        assertEquals("WIFI:T:WPA;S:AndroidShare_4821;P:k7m2p9q4r8s3t6v5;;", CarNet.qr(j))
        assertEquals(j, CarNet.decode(CarNet.qr(j)))
    }

    @Test fun separatorsInTheNameOrPasswordAreEscaped() {
        val j = CarNet.Join("My;Car:Net", "pa\\ss,word\"1")
        assertEquals(j, CarNet.decode(CarNet.qr(j)))
    }

    @Test fun fieldsMayComeInAnyOrderAsOtherAppsWriteThem() {
        assertEquals(CarNet.Join("Car", "12345678"), CarNet.decode("WIFI:S:Car;T:WPA;P:12345678;H:false;;"))
    }

    @Test fun otherCodesAreNotNetworks() {
        assertNull(CarNet.decode("ultimate-cam:1;c=abc"))
        assertNull(CarNet.decode("WIFI:T:nopass;S:Open;;"))
        assertNull(CarNet.decode("WIFI:T:WEP;S:Old;P:12345678;;"))
        assertNull(CarNet.decode("WIFI:T:WPA;S:;P:12345678;;"))
        assertNull(CarNet.decode("WIFI:T:WPA;S:Car;P:short;;"))
    }

    @Test fun theOtherPhoneIsTheGateway() {
        assertEquals("192.168.49.1", CarNet.hostOf("192.168.49.1", "192.168.49.1"))
        assertEquals("192.168.49.1", CarNet.hostOf(null, "192.168.49.1"))
        assertEquals("10.0.0.1", CarNet.hostOf("0.0.0.0", "10.0.0.1"))
        assertNull(CarNet.hostOf("8.8.8.8", null))
        assertTrue(CarNet.sameSubnet("192.168.49.1", "192.168.49.37"))
        assertFalse(CarNet.sameSubnet("192.168.1.5", "192.168.49.37"))
        assertFalse(CarNet.sameSubnet("192.168.49.1", null))
    }
}
