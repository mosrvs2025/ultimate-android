package app.ultimate

import app.ultimate.echo.Bearing
import app.ultimate.fusion.*
import app.ultimate.room.Alignment
import app.ultimate.worldscan.supportedFit
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SensorConfidenceTest {
    @Test fun silenceAndEqualReflectionsAreNotDirections() {
        val a = FloatArray(41)
        val b = FloatArray(41)
        assertNull(Bearing.clearLag(a, b, 20))
        a[20] = 1f
        b[17] = 1f
        b[23] = 1f
        assertNull(Bearing.clearLag(a, b, 20))
        b[17] = 0.2f
        assertEquals(3.0, Bearing.clearLag(a, b, 20)!!, 1e-6)
        assertEquals(-3.0, Bearing.clearLag(b, a, 20)!!, 1e-6)
        assertEquals(0.0, Bearing.clearLag(a, a, 20)!!, 1e-6)
    }

    @Test fun tiltNeedsTwoGravityReadings() {
        assertTrue(Pdr.carryChange(0.0, 0.0, 9.8, 9.8, 0.0, 0.0))
        assertFalse(Pdr.carryChange(0.0, 0.0, 9.8, 0.0, 0.0, 9.8))
        assertFalse(Pdr.carryChange(0.0, 0.0, 9.8, 0.0, 0.0, 0.0))
    }

    @Test fun correctionPreservesUncertaintyAndDistance() {
        val steps = List(20) { Pdr.Step(it * 0.5, 1.0, 2.0, 0.7, 0.0, it == 8) }
        val raw = Pdr.Result(steps, emptyList(), true, 0.0, DoubleArray(20),
            DoubleArray(20) { it * 0.7 }, StrideModel())
        val fixed = raw.correctedBy(1.0)
        assertTrue(fixed.steps[8].carryChange)
        val path = FusedPath.build(listOf(PdrSource(fixed, 10.0)), 10.0)!!
        assertEquals(1, path.from.count { "uncertain" in it })
        assertTrue(path.n.last() > 5)
    }

    @Test fun corridorKeepsOnlyTheConstrainedCorrection() {
        val global = Alignment(0f, 0f, 0f, 0f)
        val local = Alignment(1f, 0.5f, 0f, 0.4f)
        val fit = supportedFit(global, local, 0f) { abs(it.dx - local.dx) }
        assertEquals(global.copy(dx = local.dx), fit)
        val corner = supportedFit(global, local, 0f) {
            abs(it.dx - local.dx) + abs(it.dz - local.dz) + abs(it.yawDeg - local.yawDeg)
        }
        assertEquals(local, corner)
    }
}
