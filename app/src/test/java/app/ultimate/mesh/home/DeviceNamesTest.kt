package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceNamesTest {
    @Test fun samsungModelNumbersBecomeNamesPeopleSay() {
        assertEquals("Galaxy Z Flip6", DeviceNames.friendly("SM-F741U"))
        assertEquals("Galaxy Z Fold6", DeviceNames.friendly("SM-F956U1"))
        assertEquals("Galaxy S10+", DeviceNames.friendly("SM-G975U"))
        assertEquals("Galaxy S21 Ultra", DeviceNames.friendly("SM-G998U"))
        assertEquals("Galaxy S21 Ultra", DeviceNames.friendly("sm-g998b"))
    }

    @Test fun unknownModelsAreShownAsTheyAreNeverGuessed() {
        assertEquals("Pixel 8", DeviceNames.friendly("Pixel 8"))
        assertEquals("SM-X999U", DeviceNames.friendly("SM-X999U"))
        assertEquals("Quest 3S", DeviceNames.friendly(" Quest 3S "))
    }

    @Test fun yourNameWinsAndBlankGoesBackToTheModel() {
        assertEquals("Desk cam", DeviceNames.label("Desk cam", "SM-F741U"))
        assertEquals("Galaxy Z Flip6", DeviceNames.label("   ", "SM-F741U"))
        assertEquals("Galaxy Z Flip6", DeviceNames.label(null, "SM-F741U"))
    }

    @Test fun namesAreCleanedAndKeptShort() {
        assertNull(DeviceNames.clean("\n\t "))
        assertEquals("Living room", DeviceNames.clean("  Living\u0007 room \n"))
        assertEquals(DeviceNames.MAX_NICKNAME, DeviceNames.clean("x".repeat(80))!!.length)
    }

    @Test fun nicknamesSurviveBeingStored() {
        val names = mapOf("abc123" to "Desk cam", "def456" to "Front door")
        assertEquals(names, DeviceNames.decode(DeviceNames.encode(names)))
        assertEquals(emptyMap<String, String>(), DeviceNames.decode(""))
        assertEquals(mapOf("a" to "ok"), DeviceNames.decode("a\tok\nbroken line\n\tno id\nb\t   "))
    }

    @Test fun cardShowsExactlyOneState() {
        assertEquals(EasyCameras.Card.OFF, EasyCameras.card(camOn = false, frameAgeMs = 100, stoppedHere = false))
        assertEquals(EasyCameras.Card.OFF, EasyCameras.card(camOn = true, frameAgeMs = null, stoppedHere = false, refused = true))
        assertEquals(EasyCameras.Card.STOPPED, EasyCameras.card(camOn = true, frameAgeMs = 100, stoppedHere = true))
        assertEquals(EasyCameras.Card.LIVE, EasyCameras.card(camOn = true, frameAgeMs = 900, stoppedHere = false))
        assertEquals(EasyCameras.Card.CONNECTING, EasyCameras.card(camOn = true, frameAgeMs = 9_000, stoppedHere = false))
        assertEquals(EasyCameras.Card.CONNECTING, EasyCameras.card(camOn = true, frameAgeMs = null, stoppedHere = false))
    }

    @Test fun cameraOffWordsSpeakToYou() {
        val cue = EasyCameras.offCue("Desk cam", asked = false)
        assertTrue(cue, cue.startsWith("Camera is off on Desk cam."))
        assertFalse("no third-person 'owner' talk", "owner" in cue)
        assertTrue(EasyCameras.offCue("Desk cam", asked = true).contains("tap Start camera"))
        assertFalse("owner" in ViewerGate.OFF_REASON)
        assertTrue(ViewerGate.isOff(ViewerGate.OFF_REASON))
        assertTrue("an older camera phone's words still count", ViewerGate.isOff("this camera is not on: the owner has to arm it on that phone"))
        assertTrue(ViewerGate.isFinal("this camera is not on: the owner has to arm it on that phone"))
        assertFalse(ViewerGate.isOff("connection reset"))
    }
}
