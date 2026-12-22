package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class SpectrumTest {
    @Test fun acceptsOnlyRealisticSignedWifiAndFreshRotation() {
        val data = mapOf("WiFi" to "-68,50","Rotation" to "0.3,0")
        val frame = checkNotNull(SceneFrame.read(data,10,100))
        assertEquals(2,frame.values.size)
        assertNull(SceneFrame.read(mapOf("WiFi" to "-127,0"),10,100))
        assertNull(SceneFrame.read(mapOf("WiFi" to "20,0"),10,100))
        assertNull(SceneFrame.read(mapOf("WiFi" to "-50,2100"),10,100))
        assertNull(SceneFrame.read(mapOf("Rotation" to "-1,0"),10,100))
    }

    @Test fun comparesStableWindowsWithoutCountingReplayedPackets() {
        val s=Spectrum()
        for (i in 0L..10L) {
            val time=i*1000
            val frame=SceneFrame(time,listOf(SceneValue("Motion",9.81f,0),
                SceneValue("WiFi",if(i<5) -50f else -62f,0)))
            s.add(frame,time)
            s.add(frame,time+50)
        }
        val r=s.report(10000)
        assertEquals(11,r.wifi.size)
        assertEquals(-12,r.change)
        assertEquals(false,r.moving)
        assertTrue(compareSpectrum(listOf(r,r),emptyList()).contains("2 steady"))
        assertTrue(compareSpectrum(listOf(r,r.copy(change=0)),emptyList()).contains("another stayed stable"))
        assertNull(s.report(14000).change)
        assertNull(s.report(14000).moving)
    }

    @Test fun wristMovementDoesNotImplyPhoneMotion() {
        val steady=SpectrumReport(false,emptyList(),null)
        val wrist=SpectrumReport(true,emptyList(),null)
        assertTrue(compareSpectrum(listOf(steady),listOf(wrist)).contains("Wrist"))
        assertFalse(compareSpectrum(listOf(steady.copy(moving=null)),listOf(wrist)).contains("Wrist"))
    }
}
