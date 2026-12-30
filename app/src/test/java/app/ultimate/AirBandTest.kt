package app.ultimate

import app.ultimate.plate.ToneEar
import app.ultimate.strings.*
import java.util.Random
import kotlin.math.abs
import kotlin.math.log2
import org.junit.Assert.*
import org.junit.Test

class AirBandTest {
    private val r = Random(3)
    /** A made-up hand, [shake] as unsteady as a camera sees it. */
    private fun hand(at: Spot, gap: Float = 0.03f, shake: Float = 0f): List<Spot> { val p = MutableList(21) { Spot(at.x, at.y + 0.16f) }; p[0] = Spot(at.x, at.y + 0.26f); p[9] = Spot(at.x, at.y + 0.06f); p[5] = Spot(at.x - 0.03f, at.y + 0.08f); p[17] = Spot(at.x + 0.06f, at.y + 0.09f)
        p[6] = Spot(at.x - 0.02f, at.y + 0.05f); p[4] = Spot(at.x + gap / 2, at.y); p[8] = Spot(at.x - gap / 2, at.y); for (i in listOf(12, 16, 20)) p[i] = Spot(at.x + 0.05f, at.y + 0.17f); for (i in listOf(10, 14, 18)) p[i] = Spot(at.x + 0.05f, at.y + 0.1f)
        return p.map { Spot(it.x + (r.nextGaussian() * shake).toFloat(), it.y + (r.nextGaussian() * shake).toFloat()) } }
    private class Play(val h: AirHarp = AirHarp()) { var t = 1_000L; fun see(vararg p: List<Spot>) = h.feed(p.toList(), t).also { t += 33 }; fun rest() = repeat(12) { see() } }
    private fun Play.draw(s: Shape, c: Spot = Spot(0.35f, 0.45f), size: Float = 0.15f, shake: Float = 0.002f): List<Pluck> { val way = Sketch.even(Sketch.example(s, c, size), 34); repeat(9) { see(hand(way[0], shake = shake)) }; way.forEach { see(hand(it, shake = shake)) }; repeat(3) { see(hand(way.last(), shake = shake)) }; return see(hand(way.last(), 0.12f)).also { rest() } }
    private fun Play.pull(a: Spot, b: Spot, start: Spot = a.mix(b, 0.5f), opens: Float = 0.1f, late: Int = 0) { val l = Spot(start.x - 0.05f, start.y); val q = Spot(start.x + 0.05f, start.y); repeat(late) { see(hand(l, shake = 0.002f), hand(q, 0.12f)) }; repeat(7) { see(hand(l, shake = 0.002f), hand(q, shake = 0.002f)) }; for (i in 1..14) see(hand(l.mix(a, i / 14f), shake = 0.002f), hand(q.mix(b, i / 14f), shake = 0.002f)); repeat(4) { see(hand(a), hand(b)) }; repeat(4) { see(hand(a, opens), hand(b, opens)) }; rest() }

    @Test fun stringAfterString() { val p = Play(); for (i in 0 until 6) p.pull(Spot(0.12f, 0.2f + i * 0.1f), Spot(0.6f, 0.2f + i * 0.1f), late = i); assertEquals(6, p.h.strings.size) }
    @Test fun aNewOneRightWhereAnOldOneEnds() { val p = Play(); p.pull(Spot(0.25f, 0.4f), Spot(0.47f, 0.4f)); p.pull(Spot(0.1f, 0.5f), Spot(0.65f, 0.5f), start = Spot(0.42f, 0.43f), late = 3); p.pull(Spot(0.1f, 0.6f), Spot(0.65f, 0.6f), start = Spot(0.3f, 0.43f)); assertEquals(3, p.h.strings.size); assertTrue(p.h.strings.none { it.making }) }
    @Test fun fingersThatOpenOnlyALittleStillLetGo() { val p = Play(); p.pull(Spot(0.12f, 0.3f), Spot(0.6f, 0.3f), opens = 0.105f); p.pull(Spot(0.12f, 0.45f), Spot(0.6f, 0.45f), opens = 0.105f); assertEquals(2, p.h.strings.count { !it.making }) }
    @Test fun bothEndsOfAShortOneStillStretchIt() { val p = Play(); p.pull(Spot(0.25f, 0.4f), Spot(0.45f, 0.4f)); val a = Spot(0.25f, 0.4f); val b = Spot(0.45f, 0.4f); repeat(6) { p.see(hand(a), hand(b)) }; for (i in 1..10) p.see(hand(Spot(a.x - i * 0.015f, 0.4f)), hand(Spot(b.x + i * 0.015f, 0.4f))); p.see(hand(Spot(0.1f, 0.4f), 0.12f), hand(Spot(0.6f, 0.4f), 0.12f)); assertEquals(0.5f, p.h.strings.single().length, 0.05f) }

    @Test fun oneHandDrawsEveryInstrument() { for (s in Shape.entries) { val p = Play(); val heard = p.draw(s); if (s == Shape.Line) assertEquals(1, p.h.strings.size) else assertEquals(s, p.h.things.single().shape); if (s != Shape.Song) assertTrue("$s is heard once", heard.single().soft) } }
    @Test fun youSeeItWhileYouDraw() { val p = Play(); val way = Sketch.even(Sketch.example(Shape.Drum, Spot(0.35f, 0.45f), 0.15f), 34); repeat(6) { p.see(hand(way[0])) }; way.take(20).forEach { p.see(hand(it)) }; assertTrue(p.h.pens.single().size > 12); assertEquals(0, p.h.count) }
    @Test fun drawingAtOnceLosesNothing() { val p = Play(); val way = Sketch.even(Sketch.example(Shape.Drum, Spot(0.35f, 0.45f), 0.15f), 40); way.forEach { p.see(hand(it, shake = 0.002f)) }; assertEquals(Shape.Drum, Sketch.read(p.h.pens.single())!!.shape); p.see(hand(way.last(), 0.12f)); p.see(hand(way.last(), 0.12f)); assertEquals(Shape.Drum, p.h.things.single().shape); assertEquals(0.12f, p.h.things.single().radius, 0.015f) }
    @Test fun aHandThatOnlyPlaysDrawsNothing() { val p = Play(); p.pull(Spot(0.1f, 0.4f), Spot(0.6f, 0.4f)); repeat(30) { i -> p.see(hand(Spot(0.35f, 0.4f + 0.12f * kotlin.math.sin(i * 1.1f)), if (i % 4 == 0) 0.05f else 0.12f)) }; assertEquals(1, p.h.count) }

    /** A relaxed hand: thumb and finger touch, and the finger points away from the wrist. */
    private fun loose(at: Spot) = hand(at).toMutableList().also { it[6] = Spot(at.x - 0.02f, at.y + 0.1f) }
    @Test fun aRelaxedHandNeitherDrawsNorTakesAnything() { val p = Play(); p.pull(Spot(0.12f, 0.4f), Spot(0.6f, 0.4f)); val hz = p.h.strings.single().hz; repeat(12) { p.see(loose(Spot(0.6f, 0.4f))) }; for (i in 1..25) p.see(loose(Spot(0.6f - i * 0.01f, 0.4f + i * 0.012f))); p.rest(); assertEquals(1, p.h.count); assertEquals(hz, p.h.strings.single().hz, 0.1f) }
    @Test fun aWobblingPinchHoldsOn() { val p = Play(); for (i in 0..40) { val g = 0.05f + 0.035f * kotlin.math.sin(i * 2.1f); val f = (i - 8).coerceAtLeast(0) / 32f; p.see(hand(Spot(0.32f - 0.18f * f, 0.4f), g), hand(Spot(0.42f + 0.18f * f, 0.4f), 0.1f - g)) }; assertTrue(p.h.strings.single().making); assertEquals(0.46f, p.h.strings.single().length, 0.06f) }
    @Test fun oneHandSeenTwiceIsOne() { val p = Play(); repeat(12) { p.see(hand(Spot(0.4f, 0.4f)), hand(Spot(0.41f, 0.405f))) }; assertTrue(p.h.strings.isEmpty()) }
    @Test fun stringsOfOneLengthStillDiffer() { val p = Play(); for (i in 0 until 5) p.pull(Spot(0.12f, 0.2f + i * 0.12f), Spot(0.62f, 0.2f + i * 0.12f)); val n = p.h.strings.map { Hue(it.hz) }; assertEquals(5, n.distinct().size); p.h.notes = Notes.Major; assertEquals(5, p.h.strings.map { Hue(it.hz) }.distinct().size) }
    private fun Hue(hz: Float) = app.ultimate.plate.Hue.note(hz)

    private fun Play.poke(from: Spot, to: Spot, n: Int = 3) = (0..n).flatMap { see(hand(from.mix(to, it / n.toFloat()).let { q -> Spot(q.x + 0.06f, q.y) }, 0.12f)) }
    @Test fun drumsAndBellsSoundOnTheWayIn() { for (s in listOf(Shape.Drum, Shape.Bell)) { val p = Play(); p.draw(s); val hits = p.poke(Spot(0.35f, 0.1f), Spot(0.35f, 0.45f)); assertEquals("$s", 1, hits.size); assertEquals(s, hits[0].shape); assertTrue(p.poke(Spot(0.35f, 0.45f), Spot(0.35f, 0.12f)).isEmpty()) } }
    @Test fun biggerDrumsAreDeeper() { val a = Play().also { it.draw(Shape.Drum, size = 0.12f) }; val b = Play().also { it.draw(Shape.Drum, size = 0.24f) }; assertTrue(a.h.things[0].hz[0] > b.h.things[0].hz[0] * 1.6f) }
    @Test fun keysGoUpAndASlideHitsThemAll() { val h = AirHarp(); h.band(0.75f); val k = h.things.first { it.shape == Shape.Keys }; assertTrue(k.hz.zipWithNext().all { (a, b) -> a < b }); val hits = h.touch(Spot(0.02f, 0.8f), Spot(0.74f, 0.8f), 60, 5_000).filter { it.shape == Shape.Keys }; assertEquals(k.hz, hits.map { it.hz })
        assertEquals(2, h.tap(Spot(k.keyBox(2)[0] + 0.02f, 0.8f), 6_000).single().part) }
    @Test fun aZigzagIsARowOfBars() { val p = Play(); p.draw(Shape.Bars, size = 0.25f); val t = p.h.things.single(); assertEquals(5, t.hz.size); assertEquals(5, p.h.touch(Spot(0.05f, 0.45f), Spot(0.7f, 0.45f), 60, 90_000).map { it.part }.distinct().size) }
    @Test fun aCurveSingsHigherUp() { val p = Play(); p.draw(Shape.Song, size = 0.25f); val t = p.h.things.single(); val top = t.points.minBy { it.y }; val low = t.points.maxBy { it.y }; p.see(hand(Spot(top.x + 0.06f, top.y), 0.12f)); val a = p.h.singing.single(); p.rest(); p.see(hand(Spot(low.x + 0.06f, low.y), 0.12f)); val b = p.h.singing.single(); assertTrue(a.hz > b.hz * 1.3f); p.rest(); p.see(); assertTrue(p.h.singing.isEmpty()) }

    @Test fun pinchMovesAndThrowsAway() { val p = Play(); p.draw(Shape.Drum); repeat(10) { p.see(hand(Spot(0.35f, 0.45f))) }; for (i in 1..12) p.see(hand(Spot(0.35f, 0.45f - i * 0.015f))); repeat(3) { p.see(hand(Spot(0.35f, 0.27f))) }; p.see(hand(Spot(0.35f, 0.27f), 0.12f)); p.rest(); assertEquals(0.27f, p.h.things.single().centre.y, 0.04f); assertEquals(1, p.h.count)
        val c = p.h.things.single().centre; repeat(10) { p.see(hand(c)) }; for (i in 1..16) p.see(hand(Spot(c.x + i * 0.025f, c.y))); p.see(hand(Spot(c.x + 0.4f, c.y), 0.12f)); assertEquals(0, p.h.count); p.h.undo() }
    @Test fun twoHandsMakeItBigger() { val p = Play(); p.draw(Shape.Drum, size = 0.2f); val r0 = p.h.things.single().radius; repeat(10) { p.see(hand(Spot(0.25f, 0.45f))) }; repeat(6) { p.see(hand(Spot(0.25f, 0.45f)), hand(Spot(0.45f, 0.45f))) }; for (i in 1..12) p.see(hand(Spot(0.25f - i * 0.006f, 0.45f)), hand(Spot(0.45f + i * 0.006f, 0.45f))); assertTrue("${p.h.things.single().radius} from $r0", p.h.things.single().radius > r0 * 1.35f); assertEquals(1, p.h.count) }
    @Test fun itComesBack() { val h = AirHarp(); h.band(0.75f); val t = h.store(); val g = AirHarp(); g.restore(t, 0.75f); assertEquals(h.count, g.count); assertEquals(h.things.map { it.shape }.toSet(), g.things.map { it.shape }.toSet()); assertEquals(h.strings.map { it.hz }, g.strings.map { it.hz }); assertEquals(t, g.store())
        g.clear(); assertEquals(0, g.count); g.undo(); assertEquals("undo brings back what Clear took", h.count, g.count); g.restore("rubbish\nDrum:1,2", 0.75f); assertEquals(0, g.count) }
    @Test fun turningThePhoneKeepsItInView() { val h = AirHarp(); h.band(0.75f); val w = h.things[0].wide; h.wide = 1.33f; assertEquals(w, h.things[0].wide, 0.001f); h.wide = 0.75f; assertEquals(w, h.things[0].wide, 0.001f)
        h.band(1.33f); val q = h.things[0].wide; h.wide = 0.75f; assertTrue(h.things.all { t -> t.points.all { it.x in 0f..0.75f } }); h.wide = 1.33f; assertEquals(q, h.things[0].wide, 0.03f) }
    @Test fun kitsAreReady() { for (w in listOf(0.75f, 1.33f)) { val h = AirHarp(); h.drums(w); assertEquals(4, h.count); h.band(w); assertEquals("each string its own note", 3, h.strings.map { it.hz }.distinct().size); assertTrue(h.things.all { t -> t.points.all { it.x in 0f..w && it.y in 0f..1f } }); assertTrue(h.count in 6..AirHarp.MOST) } }

    private fun PluckBox.run(ms: Int): FloatArray { val b = ShortArray(480); return FloatArray(ms * 48 / 240 * 240).also { o -> for (i in 0 until o.size / 240) { fill(b); for (k in 0 until 240) o[i * 240 + k] = (b[k * 2] + b[k * 2 + 1]) / 65_536f } } }
    @Test fun everyOneSounds() { for (s in Shape.entries) { val b = PluckBox(48_000); if (s == Shape.Song) repeat(30) { b.sing(1, 220f, 1f, 0.5f); b.run(10) } else b.play(Pluck(1, if (s == Shape.Drum) 60f else 330f, 0.9f, 0.4f, 1f, 0.3f, shape = s), 0.5f, Sound.Harp); val m = b.run(300); val top = m.maxOf { abs(it) }; assertTrue("$s $top", top in 0.12f..1f); b.run(12_000); assertTrue("$s ends", b.silent) } }
    @Test fun theyAreInTune() { for ((s, hz) in listOf(Shape.Keys to 262f, Shape.Bell to 880f, Shape.Bars to 392f, Shape.Song to 294f)) { val b = PluckBox(48_000); if (s == Shape.Song) repeat(20) { b.sing(1, hz, 1f, 0.5f); b.run(10) } else b.play(Pluck(1, hz, 0.7f, 0.4f, 1f, 0.3f, shape = s), 0.5f, Sound.Harp); val ear = ToneEar(48_000); val m = b.run(100).copyOfRange(0, 4_096); ear.hear(m.copyOfRange(0, 2_048)); val h = ear.hear(m.copyOfRange(2_048, 4_096)).tones.minBy { abs(log2(it.hz / hz)) }.hz; assertTrue("$s $hz became $h", abs(1200 * log2(h / hz)) < 35f) } }

    @Test fun theLoopFindsTheBeatAndKeepsIt() { val b = PluckBox(48_000)
        fun hit(id: Int) = b.play(Pluck(id, 100f, 0.8f, 0.5f, 1f, 0.3f, shape = Shape.Drum), 0.5f, Sound.Harp)
        b.press(); assertEquals(Looper.State.Waiting, b.loop.state); b.run(700); val late = listOf(0, 12, -14, 9, -8, 15, -5, 10)
        for (i in 0 until 8) { hit(1); b.run(500 + late[(i + 1) % 8] - late[i]) }; b.press(); assertEquals(Looper.State.Round, b.loop.state); assertEquals("four seconds", 4.0, b.loop.length / 48_000.0, 0.12)
        b.loop.played.clear(); b.run(4_000); val n = b.loop.played.size; assertTrue("$n", n in 7..9); hit(9); b.run(100); assertTrue("not twice at once", b.loop.played.none { it.id == 9 }); b.loop.played.clear(); b.run(4_050); assertTrue("what's played on top stays", b.loop.played.any { it.id == 9 }); assertFalse(b.silent); b.press(); assertEquals(Looper.State.Off, b.loop.state); b.run(6_000); assertTrue(b.silent) }
    @Test fun aLoopWithoutABeatIsKeptAsItWas() { assertEquals(0L, Looper.beat(listOf(0, 21_000, 25_500, 61_300, 70_100, 99_000, 131_700, 139_000), 48_000)); val b = Looper.beat(List(9) { it * 28_800L }, 48_000); assertTrue("$b", b in 28_500..29_100 ) }

    /** One stroke, felt [n] times a hundredth of a second: down, a sudden stop, slowly up again. */
    private fun WristStick.stroke(t0: Long, hard: Float, up: FloatArray): List<WristStick.Stroke> { val a = List(9) { -hard } + List(3) { hard * 2.8f } + List(8) { 3f } + List(12) { -2f }; return a.mapIndexedNotNull { i, x -> push(x * up[0], x * up[1], x * up[2], t0 + i * 10) } }
    @Test fun aSwingDownIsOneBeat() { for ((z, pad) in listOf(1f to WristStick.Pad.Boom, 0f to WristStick.Pad.Snap, -1f to WristStick.Pad.Ding)) { val s = WristStick(); val up = floatArrayOf(kotlin.math.sqrt(1 - z * z), 0f, z); s.gravity(up[0] * 9.81f, 0f, z * 9.81f); val soft = s.stroke(1_000, 9f, up); val hard = s.stroke(2_000, 20f, up); assertEquals("$pad", 1, soft.size); assertEquals(1, hard.size); assertEquals(pad, hard[0].pad); assertTrue(hard[0].power > soft[0].power) } }
    @Test fun liftingWalkingAndClappingUpAreNoBeats() { val s = WristStick(); s.gravity(0f, 0f, 9.81f); assertEquals(0, (List(9) { 20f } + List(6) { -28f }).mapIndexedNotNull { i, x -> s.push(0f, 0f, x, 1_000L + i * 10) }.size); assertEquals("a walk", 0, (0..600).mapNotNull { s.push(1f, 0f, 3.5f * kotlin.math.sin(it * 0.12f), 3_000L + it * 10) }.size) }
}
