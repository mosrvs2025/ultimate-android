package app.ultimate

import app.ultimate.plate.Hue
import app.ultimate.plate.ToneEar
import app.ultimate.strings.*
import kotlin.math.abs
import kotlin.math.log2
import org.junit.Assert.*
import org.junit.Test

class AirStringsTest {
    /** A made-up hand: thumb and first finger [gap] apart round [at], the wrist below. */
    private fun hand(at: Spot, gap: Float = 0.03f, down: Float = 0.26f): List<Spot> { val p = MutableList(21) { Spot(at.x, at.y + down * 0.6f) }; p[0] = Spot(at.x, at.y + down); p[9] = Spot(at.x, at.y + down - 0.2f)
        p[5] = Spot(at.x - 0.03f, at.y + 0.08f); p[17] = Spot(at.x + 0.06f, at.y + 0.09f); p[6] = Spot(at.x - 0.02f, at.y + 0.05f); p[4] = Spot(at.x + gap / 2, at.y); p[8] = Spot(at.x - gap / 2, at.y); for (i in listOf(12, 16, 20)) p[i] = Spot(at.x + 0.05f, at.y + 0.1f); return p }
    private fun fist(at: Spot) = hand(at).toMutableList().also { it[8] = Spot(at.x, at.y + 0.12f); it[4] = Spot(at.x + 0.02f, at.y + 0.12f); it[6] = Spot(at.x, at.y + 0.02f) }
    private class Play(val h: AirHarp = AirHarp()) { var t = 1_000L; fun see(vararg p: List<Spot>) = h.feed(p.toList(), t).also { t += 33 } }
    /** Pulls a string from the middle to [a] and [b], and lets go. */
    private fun Play.pull(a: Spot, b: Spot): List<Pluck> { val m = a.mix(b, 0.5f); repeat(6) { see(hand(Spot(m.x - 0.05f, m.y)), hand(Spot(m.x + 0.05f, m.y))) }; for (i in 1..15) see(hand(Spot(m.x - 0.05f, m.y).mix(a, i / 15f)), hand(Spot(m.x + 0.05f, m.y).mix(b, i / 15f)))
        repeat(8) { see(hand(a), hand(b)) }; return see(hand(a, 0.15f), hand(b, 0.15f)) }

    @Test fun pinchPullLetGo() { val p = Play(); val said = p.pull(Spot(0.1f, 0.4f), Spot(0.6f, 0.4f)); val s = p.h.strings.single(); assertFalse(s.making); assertEquals(0.5f, s.length, 0.03f); assertTrue(said.single().soft)
        assertTrue("C, D, E, G or A: ${Hue.note(s.hz)}", Hue.note(s.hz)[0] in "CDEGA" && '♯' !in Hue.note(s.hz)) }
    @Test fun halfAsLongIsAnOctaveUp() { val h = AirHarp(Notes.Free); assertEquals(2f, h.pitch(0.3f) / h.pitch(0.6f), 0.001f); assertTrue(AirHarp().pitch(0.2f) > AirHarp().pitch(0.7f)) }
    @Test fun aFastFingerPlaysItASlowOneDoesnt() { val p = Play(); p.pull(Spot(0.1f, 0.4f), Spot(0.6f, 0.4f)); repeat(12) { p.see() }; val s = p.h.strings.single()
        assertTrue((0..30).flatMap { p.see(hand(Spot(0.35f, 0.3f + it * 0.006f), 0.15f)) }.isEmpty()); repeat(12) { p.see() }
        val quick = (0..5).flatMap { p.see(hand(Spot(0.35f, 0.3f + it * 0.04f), 0.15f)) }; assertEquals(s.id, quick.first().id); assertFalse(quick.first().soft); assertTrue(quick.first().along in 0.2f..0.8f)
        repeat(12) { p.see() }; val hard = (0..3).flatMap { p.see(hand(Spot(0.35f, 0.25f + it * 0.1f), 0.15f)) }; assertTrue(hard.first().power > quick.first().power) }
    @Test fun fingersThatCurlBetweenFlicksStillPlay() { val p = Play(); p.pull(Spot(0.1f, 0.4f), Spot(0.6f, 0.4f)); repeat(12) { p.see() }; var n = 0
        repeat(4) { for (y in listOf(0.25f, 0.38f, 0.5f)) n += p.see(hand(Spot(0.35f, y), 0.15f)).count { !it.soft }; repeat(2) { p.see(hand(Spot(0.35f, 0.56f), 0.02f)) }; for (y in listOf(0.5f, 0.38f, 0.25f)) n += p.see(hand(Spot(0.35f, y), 0.15f)).count { !it.soft } }
        assertTrue("$n of 8", n >= 8); assertEquals(1, p.h.strings.size) }
    @Test fun fistsMakeNothing() { val p = Play(); repeat(30) { p.see(fist(Spot(0.2f, 0.4f)), fist(Spot(0.6f, 0.4f))) }; assertTrue(p.h.strings.isEmpty()) }
    @Test fun handsRushingPastMakeNothing() { val p = Play(); repeat(12) { p.see(hand(Spot(0.2f, 0.1f + it * 0.06f)), hand(Spot(0.6f, 0.1f + it * 0.06f))) }; assertTrue(p.h.strings.isEmpty()) }
    @Test fun onePinchAtAnEndRetunesIt() { val p = Play(); p.pull(Spot(0.1f, 0.4f), Spot(0.6f, 0.4f)); repeat(12) { p.see() }; val low = p.h.strings.single().hz; repeat(6) { p.see(hand(Spot(0.6f, 0.4f))) }; val heard = (1..20).flatMap { p.see(hand(Spot(0.6f - it * 0.0125f, 0.4f))) }
        assertTrue(p.h.strings.single().hz > low * 1.5f); assertTrue("you hear the new note", heard.any { it.soft }); p.see(hand(Spot(0.35f, 0.4f), 0.15f)); assertEquals(1, p.h.strings.size) }
    @Test fun pushedTogetherItGoes() { val p = Play(); p.pull(Spot(0.1f, 0.4f), Spot(0.6f, 0.4f)); repeat(12) { p.see() }; repeat(6) { p.see(hand(Spot(0.6f, 0.4f))) }; for (i in 1..30) p.see(hand(Spot(0.6f - i * 0.0155f, 0.4f))); repeat(4) { p.see(hand(Spot(0.135f, 0.4f))) }; p.see(hand(Spot(0.135f, 0.4f), 0.15f)); assertTrue(p.h.strings.isEmpty()) }
    @Test fun aHandThatLeavesLetsGo() { val p = Play(); repeat(6) { p.see(hand(Spot(0.3f, 0.4f)), hand(Spot(0.4f, 0.4f))) }; for (i in 1..10) p.see(hand(Spot(0.3f - i * 0.02f, 0.4f)), hand(Spot(0.4f + i * 0.02f, 0.4f))); assertTrue(p.h.strings.single().making); p.see(); assertTrue("a missed picture is nothing", p.h.strings.single().making)
        repeat(20) { p.see() }; assertFalse(p.h.strings.single().making) }
    @Test fun strummingPlaysThemAll() { val h = AirHarp(); h.ready(0.75f); assertEquals(5, h.strings.size); assertEquals(5, h.strings.map { it.hz }.distinct().size); assertEquals(h.strings.map { it.id }.toSet(), h.touch(Spot(0.37f, 0.05f), Spot(0.38f, 0.95f), 40, 5_000).map { it.id }.toSet()); assertTrue(h.touch(Spot(0.37f, 0.95f), Spot(0.38f, 0.05f), 40, 5_020).isEmpty())
        h.undo(); assertEquals(4, h.strings.size); repeat(9) { h.add(Spot(0.1f, 0.1f), Spot(0.5f, 0.1f)) }; assertEquals(AirHarp.MOST, h.strings.size) }

    /** The pitch that is really in the sound, as the app's own ear hears it. */
    private fun heard(hz: Float, s: Sound): Pair<Float, Float> { val b = PluckBox(48_000); b.pluck(1, hz, 0.7f, 0.4f, 0.5f, s); val x = ShortArray(48_000); b.fill(x); val m = FloatArray(24_000) { (x[it * 2] + x[it * 2 + 1]) / 65_536f }; val ear = ToneEar(48_000)
        var best = 0f; for (i in 1..4) ear.hear(m.copyOfRange(4_000 + i * 2_048, 4_000 + (i + 1) * 2_048)).tones.minByOrNull { abs(log2(it.hz / hz)) }?.let { best = it.hz }; return best to m.maxOf { abs(it) } }
    @Test fun itSoundsInTune() { for (s in Sound.entries) for (hz in listOf(146.83f, 261.63f, 440f, 880f, 1174.66f)) { val (h, loud) = heard(hz, s); assertTrue("$s $hz became $h", abs(1200 * log2(h / hz)) < 12f); assertTrue("$s $hz is $loud", loud in 0.08f..1f) } }
    @Test fun itDiesAwayAndBends() { val b = PluckBox(48_000); b.pluck(1, 220f, 1f, 0.5f, 0.2f, Sound.Harp); val x = ShortArray(9_600); fun loud(): Float { b.fill(x); return x.maxOf { abs(it.toInt()) } / 32_768f }; val first = loud(); b.bend(1, 330f); repeat(9) { loud() }; assertTrue(loud() < first); repeat(110) { loud() }; assertTrue(b.silent); assertEquals(0f, loud(), 0.001f) }
    @Test fun manyAtOnceNeverRasp() { val b = PluckBox(48_000); for (i in 0 until 30) b.pluck(i, 150f + i * 30, 1f, 0.5f, 0.5f, Sound.Guitar); val x = ShortArray(9_600); b.fill(x); assertTrue((2 until x.size).maxOf { abs(x[it] - x[it - 2]) } < 30_000) }
}
