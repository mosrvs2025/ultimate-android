package app.ultimate.pitch

import app.ultimate.air.Beat
import app.ultimate.air.BeatWire
import app.ultimate.air.TapTempo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class TuneTest {
    private val rate = 44_100; private val ear = PitchEar(rate)
    /** A plucked string: overtones louder than the note itself, dying away, with some noise. */
    private fun string(hz: Float, noise: Float = 0.01f, tone: List<Float> = listOf(0.35f, 1f, 0.6f, 0.4f, 0.2f)): FloatArray { val d = java.util.Random(5); return FloatArray(ear.need) { i -> val t = i / rate.toFloat(); (tone.withIndex().sumOf { (k, v) -> (v * sin(2 * PI * hz * (k + 1) * t)) } * 0.15 * exp(-t * 2.0)).toFloat() + (d.nextFloat() - 0.5f) * noise } }
    @Test fun everyStringIsHeardWithinTwoHundredths() { for (s in Strings.entries) for (n in s.notes) for (off in listOf(-30f, 0f, 20f)) { val hz = Notes.hz(n) * Math.pow(2.0, off / 1200.0).toFloat(); val got = ear.hear(string(hz)); assertNotNull("${Notes.name(n)}", got); assertEquals("${s.label} ${Notes.name(n)}${Notes.octave(n)}", off, Notes.cents(got!!, n), 2f); assertEquals(n, s.nearest(got, 440f)) } }
    @Test fun noiseAndSilenceHaveNoPitch() { val d = java.util.Random(1); assertNull(ear.hear(FloatArray(ear.need))); repeat(20) { assertNull(ear.hear(FloatArray(ear.need) { (d.nextFloat() - 0.5f) * 0.6f })) } }
    @Test fun notesHaveTheirNames() { assertEquals("A" to 4, Notes.name(69) to Notes.octave(69)); assertEquals("E" to 2, Notes.name(40) to Notes.octave(40)); assertEquals(82.41f, Notes.hz(40), 0.01f); assertEquals(432f, Notes.hz(69, 432f), 0.001f) }
    @Test fun theNeedleDoesNotJumpForOneOddReading() { val s = Steady(); repeat(5) { s.of(110f) }; assertEquals(110f, s.of(220f)!!, 0f); assertEquals(110f, s.of(110f)!!, 0f); repeat(4) { s.of(220f) }; assertEquals(220f, s.of(220f)!!, 0f); repeat(9) { s.of(null) }; assertNull(s.of(null)) }
    @Test fun theBeatIsExactForAnHour() { val m = ClickMaker(48_000); val b = ShortArray(4_800); val at = ArrayList<Long>(); repeat(600) { m.fill(b, 137, 4, 1) }; synchronized(m.began) { at += m.began.map { it.first } }; at.zipWithNext { x, y -> assertTrue(abs((y - x) - 48_000 * 60.0 / 137) <= 1) }
        val (sample, n) = m.began.last(); assertEquals(n * 48_000 * 60.0 / 137, sample.toDouble(), 1.0); assertEquals(3_600_000.0, Beat(100).at(6_000), 1e-6); }
    @Test fun halvesFallInBetweenAndTheFirstIsLouder() { val m = ClickMaker(48_000); val b = ShortArray(96_000); m.fill(b, 60, 2, 2); fun peak(from: Int) = (from until from + 1_500).maxOf { abs(b[it].toInt()) }
        assertTrue(peak(0) > peak(48_000)); assertTrue(peak(48_000) > peak(24_000)); assertTrue(peak(24_000) > 1_000); assertEquals(0, peak(12_000)); assertEquals(1L, m.beatAt(50_000)); assertEquals(0L, m.beatAt(30_000)) }
    @Test fun tappingFindsTheTempo() { val t = TapTempo(); assertNull(t.tap(0)); assertNull(t.tap(500)); assertEquals(120, t.tap(1_000)); assertEquals(120, t.tap(1_590)); t.tap(2_000); assertEquals("one clumsy tap", 120, t.tap(2_500)); assertNull("a pause starts over", t.tap(9_000)) }
    @Test fun theTempoTravels() { assertEquals(Beat(96, 3), BeatWire.read(BeatWire.write(Beat(96, 3)))); for (x in listOf("beat?", "beat:9:4", "beat:100", "beat:100:99", "tape:go", "beat:a:b")) assertNull(x, BeatWire.read(x)); assertEquals(Beat.FAST, Beat(249).faster(9).bpm) }
}
