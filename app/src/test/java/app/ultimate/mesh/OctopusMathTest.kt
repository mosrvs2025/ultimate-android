package app.ultimate.mesh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class OctopusMathTest {
    private val now = 1_000_000L

    @Test fun withoutAMapArmsKeepTheirPlaceAndSaySo() {
        val arms = OctopusMath.arms("me", listOf("a" to 20.0, "b" to 300.0), emptyMap(), emptyMap(), emptyMap(), now)
        assertEquals(OctopusMath.slot(0, 2), arms[0].angle, 1e-9)
        assertFalse(arms[0].placed)
        assertEquals("distance unknown", arms[0].why)
        assertTrue("a quick link pulses faster", arms[0].pulseHz > arms[1].pulseHz)
    }

    @Test fun theMapPointsTheArmAtTheDevice() {
        val pos = mapOf("me" to (0.0 to 0.0), "a" to (0.0 to 3.0), "b" to (-2.0 to 0.0))
        val arms = OctopusMath.arms("me", listOf("a" to 50.0, "b" to 50.0), pos, emptyMap(), emptyMap(), now)
        assertEquals(PI / 2, arms[0].angle, 1e-9)      // straight down the screen
        assertEquals(PI, arms[1].angle, 1e-9)          // to the left
        assertTrue(arms.all { it.placed })
        assertTrue("further away reaches further", arms[0].reach > arms[1].reach)
    }

    @Test fun aRecentSoundMeasurementBeatsBluetooth() {
        val bands = mapOf("a" to MeshBleCodec.Band.Far)
        val near = OctopusMath.arms("me", listOf("a" to 50.0), emptyMap(), mapOf("a" to (0.5 to now - 1_000)), bands, now).single()
        val old = OctopusMath.arms("me", listOf("a" to 50.0), emptyMap(), mapOf("a" to (0.5 to now - OctopusMath.FRESH_DISTANCE_MS - 1)), bands, now).single()
        assertTrue(near.reach < old.reach)
        assertTrue(near.why.contains("by sound")); assertTrue(old.why.contains("Bluetooth"))
    }

    @Test fun reachGrowsWithDistanceAndStaysInRange() {
        val r = listOf(0.0, 2.0, 5.0, 50.0).map { OctopusMath.reach(it, null).first }
        assertEquals(r.sorted(), r)
        assertTrue(r.all { it in 0.3..1.0 })
        assertTrue(OctopusMath.reach(null, MeshBleCodec.Band.Touching).first < OctopusMath.reach(null, MeshBleCodec.Band.Far).first)
    }
}
