package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlueprintSenseTest {
    @Test fun lightReadsLikeARoom() {
        assertEquals("Dark", BlueprintSense.light(0.3f).label)
        assertEquals("Dim", BlueprintSense.light(59f).label)
        assertEquals("Indoor light", BlueprintSense.light(250f).label)
        assertEquals("Bright indoors", BlueprintSense.light(570f).label)
        assertEquals("Indoor light", BlueprintSense.light(150f).label)
        assertEquals("Daylight", BlueprintSense.light(8_000f).label)
        assertEquals("Direct sun", BlueprintSense.light(60_000f).label)
        assertEquals("59 lx", BlueprintSense.light(59.4f).value)
    }

    @Test fun pressureGivesAHeightAndNoticesAFloorChange() {
        assertEquals(0f, BlueprintSense.altitudeM(1013.25f), 0.5f)
        assertEquals(94f, BlueprintSense.altitudeM(1002f), 3f)
        assertEquals("≈ 94 m up", BlueprintSense.pressure(1002f).label)
        assertTrue(BlueprintSense.pressure(1002f, -0.36f).meaning.contains("gone up about 3 m"))
        assertTrue(BlueprintSense.pressure(1002f, 0.05f).meaning.contains("steady"))
        assertTrue(BlueprintSense.pressure(995f).meaning.startsWith("Low pressure"))
    }

    @Test fun motionTellsStillFromHeldFromMoving() {
        assertEquals("Still", BlueprintSense.motion(0.02f).label)
        assertEquals("Held", BlueprintSense.motion(0.2f).label)
        assertEquals("Moving", BlueprintSense.motion(1.1f).label)
        assertEquals("Shaking", BlueprintSense.motion(4f).label)
        assertEquals(0.03f, BlueprintSense.spread(List(30) { 9.81f + if (it % 2 == 0) 0.03f else -0.03f }), 0.005f)
    }

    @Test fun headingNamesTheCompassPoint() {
        assertEquals("Facing north", BlueprintSense.heading(355f).label)
        assertEquals("Facing north-east", BlueprintSense.heading(42f).label)
        assertEquals("Facing west", BlueprintSense.heading(-90f).label)
    }

    @Test fun tiltKnowsFlatFromUpright() {
        assertEquals("Flat, screen up", BlueprintSense.tilt(0f, 0.3f, 9.8f).label)
        assertEquals("Flat, screen down", BlueprintSense.tilt(0f, 0f, -9.8f).label)
        assertEquals("Upright", BlueprintSense.tilt(0.2f, 9.7f, 1f).label)
        assertEquals("On its side", BlueprintSense.tilt(9.7f, 0.5f, 1f).label)
        assertEquals("Tilted", BlueprintSense.tilt(0f, 6.9f, 6.9f).label)
    }

    @Test fun magneticFieldAndRadios() {
        assertEquals("Normal", BlueprintSense.magnetic(48f).label)
        assertEquals("Metal nearby", BlueprintSense.magnetic(120f).label)
        assertEquals("Strong magnet", BlueprintSense.magnetic(900f).label)
        assertEquals("12 devices around", BlueprintSense.bluetooth(12, -48).label)
        assertTrue(BlueprintSense.bluetooth(12, -48).meaning.contains("within about a metre"))
        assertEquals("Listening", BlueprintSense.bluetooth(0, null).label)
        val wifi = BlueprintSense.wifi(listOf(2437 to -60, 5180 to -48, 5745 to -80))
        assertEquals("3 networks around", wifi.label)
        assertTrue(wifi.meaning.contains("2.4 and 5 GHz"))
    }

    @Test fun gpsSaysHowYouAreMoving() {
        assertEquals("Standing still", BlueprintSense.gps(8f, 0.2f, 1).label)
        assertEquals("Walking", BlueprintSense.gps(8f, 1.3f, 1).label)
        assertEquals("Driving", BlueprintSense.gps(5f, 14f, 1).label)
        assertTrue(BlueprintSense.gps(8f, 0f, 1).value.startsWith("within 8 m"))
    }
}
