package app.ultimate.echo

import app.ultimate.rules.Rule
import app.ultimate.rules.Trigger
import app.ultimate.rules.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A dial in the air, with a hand that trembles a centimetre and an engine that misses a reading now and then. */
class AirDialTest {
    private val r = java.util.Random(3); private var now = 1_000L; private var level = 0.4
    /** Moves from [a] to [b] metres over [ms], as Echo hears it. */
    private fun AirDial.hand(a: Double, b: Double, ms: Long) { val end = now + ms; val t0 = now
        while (now < end) { val d = a + (b - a) * (now - t0) / ms; feed(if (r.nextInt(12) == 0) Double.NaN else d + (r.nextDouble() - 0.5) * 0.012, now, level); if (state.phase == AirDial.Phase.Held) level = state.level; now += 50 } }
    private fun AirDial.away(ms: Long = 900) { val end = now + ms; while (now < end) { feed(Double.NaN, now, level); now += 50 }; level = state.level }

    @Test fun holdRaiseHold() {
        val d = AirDial(); d.hand(0.20, 0.20, 1_000); assertEquals(AirDial.Phase.Held, d.state.phase); assertEquals("taking hold changes nothing", 0.4, d.state.level, 0.06)
        d.hand(0.20, 0.30, 900); d.hand(0.30, 0.30, 1_500); assertEquals(AirDial.Phase.Set, d.state.phase); assertEquals(0.4 + 0.10 / 0.28, d.state.level, 0.06)
        val set = d.state.level; d.hand(0.30, 0.60, 500); assertEquals("let go: moving on does nothing", set, d.state.level, 1e-9); d.away(); assertEquals(AirDial.Phase.Idle, d.state.phase); assertEquals(set, d.state.level, 1e-9)
    }

    @Test fun pullingAwayIsNotTurning() { val d = AirDial(); d.hand(0.20, 0.20, 1_000); d.hand(0.20, 0.15, 800); val was = d.state.level; d.hand(0.15, 0.45, 300); d.away(); assertEquals(was, d.state.level, 0.08) }

    @Test fun aHandPassingByDoesNothing() { val d = AirDial(); repeat(6) { d.hand(0.45, 0.12, 500); d.hand(0.12, 0.45, 500) }; assertEquals(AirDial.Phase.Idle, d.state.phase); d.away(); assertEquals(0.4, level, 1e-9) }

    @Test fun itStopsAtTheEnds() { val d = AirDial(least = 0.25); d.hand(0.40, 0.40, 1_000); d.hand(0.40, 0.09, 900); assertEquals(0.25, d.state.level, 1e-9); d.hand(0.09, 0.80, 2_000); assertEquals(1.0, d.state.level, 1e-9) }

    @Test fun notesHaveNoWrongOnes() {
        assertNull(AirNotes.at(Double.NaN)); assertNull(AirNotes.at(0.9)); assertEquals(0, AirNotes.at(0.60)); assertEquals(AirNotes.COUNT - 1, AirNotes.at(0.05))
        for (n in 0 until AirNotes.COUNT) assertEquals(n, AirNotes.at(AirNotes.middle(n))); assertEquals(2 * AirNotes.hz(0), AirNotes.hz(5), 0.01)
        val edge = (AirNotes.middle(4) + AirNotes.middle(5)) / 2; assertEquals("no flutter at an edge", 4, AirNotes.at(edge - 0.004, 4)); assertEquals(5, AirNotes.at(edge + 0.004, 5))
    }

    /** What it plays must not deafen the sonar, which listens above 17,000 Hz. */
    @Test fun theVoiceStaysOutOfEchosBand() {
        val s = AirSynth(48_000); val out = ShortArray(9_600); s.fill(out, AirNotes.hz(AirNotes.COUNT - 1), 1f); s.fill(out, AirNotes.hz(AirNotes.COUNT - 1), 1f)
        fun loud(hz: Double): Double { var a = 0.0; var b = 0.0; out.forEachIndexed { i, v -> val w = 0.5 - 0.5 * cos(2 * PI * i / out.size); a += v * w * cos(2 * PI * hz * i / 48_000); b += v * w * sin(2 * PI * hz * i / 48_000) }; return hypot(a, b) }
        val tone = loud(AirNotes.hz(AirNotes.COUNT - 1)); for (hz in listOf(17_000.0, 18_500.0, 20_000.0)) assertTrue(loud(hz) < tone * 1e-3); assertTrue(out.maxOf { abs(it.toInt()) } in 6_000..16_000)
        repeat(12) { s.fill(out, 0.0, 0f) }; assertTrue("silence when the hand is gone", out.maxOf { abs(it.toInt()) } < 4)
    }

    /** Leaving Echo used to keep the microphone on for any rule that senses something, a rule about a watch included. */
    @Test fun onlyARuleAboutEchoKeepsItListening() {
        fun rule(on: Boolean, key: String, t: TriggerType = TriggerType.Sensed) = Rule("r", "r", on, Trigger(t, contains = key), false, emptyList())
        assertFalse(EchoHands.needed(listOf(rule(true, "mesh:you_near"), rule(true, "spatial:place_home"), rule(false, "echo:push"), rule(true, "echo:", TriggerType.Notification)))); assertTrue(EchoHands.needed(listOf(rule(true, "echo:push"))))
    }
}
