package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveResumeTest {
    private val now = 10_000_000L

    @Test fun recordingComesFirst() {
        val c = DriveResume.card(recording = true, interruptedSince = null, carName = "Mitsubishi Motors", carConnected = true, now = now)!!
        assertEquals(DriveResume.Kind.Recording, c.kind); assertEquals("Back to Drive", c.button)
    }

    @Test fun aDashCamThatDidntStopProperlyOffersToResumeWithTheCamera() {
        val c = DriveResume.card(false, now - 5 * 60_000L, null, false, now)!!
        assertEquals(DriveResume.Kind.Interrupted, c.kind)
        assertTrue(c.withCam); assertTrue(c.line.contains("5 min ago")); assertEquals("Resume Drive + dash cam", c.button)
    }

    @Test fun aConnectedCarOffersDriveMode() {
        val c = DriveResume.card(false, null, "Mitsubishi Motors", true, now)!!
        assertEquals("Connected to Mitsubishi Motors", c.line); assertEquals("Drive mode", c.button)
        assertNull(DriveResume.card(false, null, null, false, now))
    }

    @Test fun mapsLabelFitsHalfTheScreen() {
        assertEquals("Maps", DriveText.mapsLabel("Google Maps", false))
        assertEquals("Maps", DriveText.mapsLabel("Ask each time", true))
        assertEquals("Waze", DriveText.mapsLabel("Waze", false))
    }

    @Test fun headingFromTheBearing() {
        assertEquals("N", DriveText.heading(0f)); assertEquals("N", DriveText.heading(350f)); assertEquals("NE", DriveText.heading(40f))
        assertEquals("SW", DriveText.heading(225f)); assertEquals("W", DriveText.heading(-90f)); assertNull(DriveText.heading(null))
        assertTrue(DriveText.stamp(0, 13.4f, true, null, null, 270f).endsWith("30 mph  W"))
    }
}
