package app.ultimate

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.ultimate.core.CriticallyDamped
import app.ultimate.core.DampedState
import app.ultimate.core.HudFrameCap
import app.ultimate.core.HudMotion
import app.ultimate.core.MotionPrefs
import app.ultimate.core.PulseTempo
import app.ultimate.fusion.BlueprintMapMath
import app.ultimate.fusion.Blueprints
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.Looks
import app.ultimate.launcher.tokens
import app.ultimate.sensors.SensorMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Unit tests for the Pulse HUD primitives: 30 fps frame cap, critically damped follow, pulse tempo, reduced motion, contrast, TalkBack copy, and blueprint layout. */
class PulseHudTest {
    private fun contrast(a: Color, b: Color): Double {
        val l1 = maxOf(a.luminance(), b.luminance()).toDouble()
        val l2 = minOf(a.luminance(), b.luminance()).toDouble()
        return (l1 + 0.05) / (l2 + 0.05)
    }

    @Test fun frameCapThrottlesVisualisersToAbout30Fps() {
        assertEquals(30, HudFrameCap.MAX_FPS)
        assertTrue(HudFrameCap.MIN_FRAME_NS in 32_000_000L..34_000_000L)
        assertTrue("first frame always emits", HudFrameCap.shouldEmit(nowNs = 10_000_000L, lastEmitNs = 0L))
        assertFalse("8 ms (120 Hz) is skipped", HudFrameCap.shouldEmit(nowNs = 18_000_000L, lastEmitNs = 10_000_000L))
        assertFalse("16 ms (60 Hz) is skipped", HudFrameCap.shouldEmit(nowNs = 26_000_000L, lastEmitNs = 10_000_000L))
        assertTrue("34 ms (~30 Hz) emits", HudFrameCap.shouldEmit(nowNs = 44_000_000L, lastEmitNs = 10_000_000L))

        // Simulate 1 second of 120 Hz frames and verify emitted frames <= 30.
        var last = 0L
        var emitted = 0
        val stepNs = 1_000_000_000L / 120L
        for (i in 1..120) {
            val now = i * stepNs
            if (HudFrameCap.shouldEmit(now, last)) {
                last = now
                emitted++
            }
        }
        assertTrue("120 Hz input capped to <= 30 fps, got $emitted", emitted in 25..30)

        // dt clamping after a long background pause.
        assertEquals(0f, HudFrameCap.dtSeconds(100L, 0L), 0f)
        assertEquals(0f, HudFrameCap.dtSeconds(100L, 200L), 0f)
        assertEquals(0.1f, HudFrameCap.dtSeconds(5_000_000_000L, 1_000_000_000L), 1e-5f)
        assertEquals(0.033f, HudFrameCap.dtSeconds(1_033_000_000L, 1_000_000_000L), 1e-4f)
    }

    @Test fun criticallyDampedFollowNeverOvershootsAndAttenuatesJitter() {
        // Positive step from 0 to 100 at 30 fps: monotonic rise, zero overshoot, converges cleanly.
        var s = DampedState(0f, 0f)
        var prev = s.value
        repeat(45) {
            s = CriticallyDamped.step(s, target = 100f, dt = 1f / 30f, omega = 12f)
            assertTrue("monotonic rise: ${s.value} >= $prev", s.value >= prev - 1e-5f)
            assertTrue("never overshoots 100: ${s.value}", s.value <= 100f + 1e-4f)
            prev = s.value
        }
        assertTrue("converges within 1% in 1.5 s: ${s.value}", abs(s.value - 100f) < 1f)

        // Negative step from 50 to -20: never undershoots -20.
        var down = DampedState(50f, 0f)
        repeat(45) {
            down = CriticallyDamped.step(down, target = -20f, dt = 1f / 30f, omega = 12f)
            assertTrue("never undershoots -20: ${down.value}", down.value >= -20f - 1e-4f)
        }
        assertTrue("converges near -20: ${down.value}", abs(down.value - (-20f)) < 1f)

        // High-frequency jitter (+10 / -10 alternating at 30 Hz) is heavily damped so traces never shimmer.
        var jitter = DampedState(0f, 0f)
        var maxDeviation = 0f
        for (i in 0 until 60) {
            val noisy = if (i % 2 == 0) 10f else -10f
            jitter = CriticallyDamped.step(jitter, target = noisy, dt = 1f / 30f, omega = 8f)
            if (i >= 10) maxDeviation = maxOf(maxDeviation, abs(jitter.value))
        }
        assertTrue("jitter amplitude dampened well below raw +/-10: $maxDeviation", maxDeviation < 2.5f)
    }

    @Test fun criticallyDampedSnapsImmediatelyUnderReducedMotion() {
        val next = CriticallyDamped.step(DampedState(5f, 12f), target = 88f, dt = 1f / 30f, reducedMotion = true)
        assertEquals(88f, next.value, 0f)
        assertEquals(0f, next.velocity, 0f)
    }

    @Test fun pulseTempoStaysInSlowBreathBandAndFreezesOnReducedMotion() {
        assertTrue(PulseTempo.DEFAULT_CPM in 50f..60f)
        assertEquals(PulseTempo.MIN_CPM, PulseTempo.clampCpm(5f), 0f)
        assertEquals(PulseTempo.MAX_CPM, PulseTempo.clampCpm(240f), 0f)
        assertEquals(55f, PulseTempo.clampCpm(55f), 0f)

        // At 60 cpm: period is 1000 ms -> 0 at 0 ms, 1 at 500 ms, 0 at 1000 ms.
        assertEquals(0f, PulseTempo.level(0L, cpm = 60f), 1e-4f)
        assertEquals(1f, PulseTempo.level(500L, cpm = 60f), 1e-4f)
        assertEquals(0f, PulseTempo.level(1000L, cpm = 60f), 1e-4f)

        // Reduced motion returns a constant calm static glow at every timestamp.
        for (t in listOf(0L, 250L, 500L, 999L, 50_000L)) {
            assertEquals(PulseTempo.STATIC_LEVEL, PulseTempo.level(t, cpm = 54f, reducedMotion = true), 0f)
        }
    }

    @Test fun reducedMotionSwitchFollowsAnimatorDurationScale() {
        assertTrue(HudMotion.reducedMotion(0f))
        assertTrue(HudMotion.reducedMotion(-1f))
        assertFalse(HudMotion.reducedMotion(1f))
        assertFalse(HudMotion.reducedMotion(0.5f))
        assertEquals(!MotionPrefs.on(0f), HudMotion.reducedMotion(0f))
        assertEquals(!MotionPrefs.on(1f), HudMotion.reducedMotion(1f))
    }

    @Test fun hudTokensMeetContrastOnBothDarkAndLightLooks() {
        val pulseTokens = Looks.pulse.apply(LauncherSettings()).tokens()
        val pulseBg = Backdrop.Pulse.colors[1]
        assertTrue("Pulse fg >= 7:1", contrast(pulseTokens.fg, pulseBg) >= 7.0)
        assertTrue("Pulse dim >= 3:1", contrast(pulseTokens.dim, pulseBg) >= 3.0)
        assertTrue("Pulse ok >= 4.5:1", contrast(pulseTokens.ok, pulseBg) >= 4.5)
        assertTrue("Pulse hazard >= 4.5:1", contrast(pulseTokens.hazard, pulseBg) >= 4.5)

        val paperTokens = Looks.paper.apply(LauncherSettings()).tokens()
        val paperBg = Backdrop.Paper.colors[1]
        assertTrue("Paper fg >= 7:1", contrast(paperTokens.fg, paperBg) >= 7.0)
        assertTrue("Paper dim >= 3:1", contrast(paperTokens.dim, paperBg) >= 3.0)
        assertTrue("Paper ok >= 4.5:1", contrast(paperTokens.ok, paperBg) >= 4.5)
        assertTrue("Paper hazard >= 4.5:1", contrast(paperTokens.hazard, paperBg) >= 4.5)
    }

    @Test fun sensorGaugeTalkBackCopyIsClearAndHonestWhenSilent() {
        assertEquals("Light, 42 lux, dim room", SensorMath.lightGaugeDescription(42f))
        assertEquals("Light, 5 lux, dark", SensorMath.lightGaugeDescription(5f))
        assertEquals("Light, silent, waiting for reading", SensorMath.lightGaugeDescription(null))
        assertEquals("Barometer, 1013.2 hPa, sea level", SensorMath.gaugeDescription("Barometer", "1013.2 hPa", "Sea level"))
        assertEquals("Proximity, silent, wave a hand over the top of the screen", SensorMath.gaugeDescription("Proximity", "—", "Wave a hand over the top of the screen", silent = true))
    }

    @Test fun blueprintMapLayoutProjectsPlacesWithoutOverlapAndDescribesThem() {
        assertTrue(BlueprintMapMath.layout(emptyList()).nodes.isEmpty())
        assertEquals("Blueprint map, no named places yet", BlueprintMapMath.describeMap(BlueprintMapMath.layout(emptyList())))

        fun samplePlace(id: String, name: String, lat: Double, lon: Double, runs: Int): Blueprints.Place {
            val cells = (0 until 12).map { Blueprints.key(it % 4, it / 4) }.toSet()
            val runList = (1..runs).map { Blueprints.Run("r$it", 240.0, 190.0) }
            return Blueprints.Place(id, name, Blueprints.Footprint(lat, lon, cells, 10.0), runList)
        }

        val places = listOf(
            samplePlace("home", "Backyard loop", 40.0000, -74.0000, 4),
            samplePlace("park", "Park trail", 40.0012, -73.9985, 2),
            samplePlace("river", "River path", 39.9988, -74.0018, 3),
            samplePlace("hill", "", 40.0002, -74.0001, 1),
        )
        val layout = BlueprintMapMath.layout(places, currentPlaceId = "home")
        assertEquals(4, layout.nodes.size)
        assertEquals("links radiate from current place to neighbours", 3, layout.links.size)

        val current = layout.nodes.single { it.isCurrent }
        assertEquals("Backyard loop", current.label)
        assertEquals("Backyard loop, current place, 4 visits", BlueprintMapMath.describePlace(current))
        val unnamed = layout.nodes.first { it.place.id == "hill" }
        assertEquals("Unnamed place", unnamed.label)
        assertEquals("Unnamed place, nearby place, 1 visit", BlueprintMapMath.describePlace(unnamed))
        assertEquals("Blueprint map. Currently at Backyard loop, 3 nearby.", BlueprintMapMath.describeMap(layout))

        // Every node stays inside padded canvas bounds and avoids colliding on top of another.
        layout.nodes.forEach { n ->
            assertTrue("nx in bounds: ${n.nx}", n.nx in 0.10f..0.90f)
            assertTrue("ny in bounds: ${n.ny}", n.ny in 0.10f..0.90f)
            assertTrue("cells capped", n.cells.size in 1..36)
        }
        for (i in layout.nodes.indices) for (j in i + 1 until layout.nodes.size) {
            val d = hypot((layout.nodes[i].nx - layout.nodes[j].nx).toDouble(), (layout.nodes[i].ny - layout.nodes[j].ny).toDouble())
            assertTrue("nodes $i and $j separated: $d", d >= 0.15)
        }
    }
}
