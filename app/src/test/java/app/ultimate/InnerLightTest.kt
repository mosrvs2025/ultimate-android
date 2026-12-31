package app.ultimate

import app.ultimate.inlight.*
import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class InnerLightTest {
    private val plans = listOf(LightPlan.first, LightPlan.finder()) + Trip.entries.flatMap { t -> listOf(-5.0, 7.0, 10.0, 12.0, 40.0, Double.NaN).flatMap { b -> (t.lengths + t.minutes + 99).map { m -> t.plan(b, m) } } }
    private class Lamp(val run: LightRun, val ons: List<Double>, val lit: List<Double>, val end: Double)
    /** A made-up phone whose flashlight takes [delay] seconds to obey. The light is taken to come on as early as it could and the time runs on its own. */
    private fun lamp(p: LightPlan, delay: () -> Double, oversleep: () -> Double = { 0.0005 }): Lamp { var t = 0.0; val ons = ArrayList<Double>(); val lit = ArrayList<Double>(); var on = false; var since = 0.0
        val run = LightRun(p, { l -> val hz = p.at(t)?.hz ?: 0.0; assertTrue(l in 0.0..1.0); val asked = t; t += delay(); if (l > 0 && !on) { on = true; since = asked; if (hz > 0) ons += asked } else if (l == 0.0 && on) { on = false; if (hz > 0) lit += t - since } }, { t }, { u -> if (u > t) t = u + oversleep() }, { true }); run.run(); return Lamp(run, ons, lit, t) }

    @Test fun neverFasterThanAllowedOnAnyPhone() { val r = Random(1); val phones = listOf({ 0.0 }, { 0.004 }, { 0.025 }, { 0.045 }, { r.nextDouble() * 0.05 }, { if (r.nextInt(9) == 0) 0.15 else 0.002 })
        for (p in plans.distinct()) for (d in phones) { val l = lamp(p, d, { r.nextDouble() * 0.004 }); for (i in 1 until l.ons.size) assertTrue("${p.name} ${l.ons[i] - l.ons[i - 1]}", l.ons[i] - l.ons[i - 1] >= 1 / LightRules.FASTEST - 1e-9 || l.ons[i - 1] == 0.0); assertTrue(p.name, l.end >= p.seconds) } }
    @Test fun aSlowFlashlightNoLongerEndsIt() { val r = Random(3); val p = Trip.Space.plan(10.0); for ((name, d) in mapOf<String, () -> Double>("quick" to { 0.003 }, "slow" to { 0.028 + r.nextDouble() * 0.006 }, "slower" to { 0.045 + r.nextGaussian().coerceIn(-2.0, 2.0) * 0.004 }, "hiccups" to { if (r.nextInt(20) == 0) 0.06 else 0.01 })) { val l = lamp(p, d); assertTrue(name, l.run.pace.flashes); val gaps = l.ons.zipWithNext { a, b -> b - a }.filter { it < 0.4 }.sorted(); println("$name: up to ${l.run.pace.most} a second, usual gap ${(gaps[gaps.size / 2] * 1000).toInt()} ms, lit ${(l.lit.sorted()[l.lit.size / 2] * 1000).toInt()} ms"); assertTrue(name, l.ons.size > 1_500) }
        val broken = lamp(p, { r.nextDouble() * 0.3 }); assertFalse(broken.run.pace.flashes); assertTrue("it goes on, slowly", broken.end >= p.seconds) }
    @Test fun itLastsAsLongAsAllowed() { assertEquals(LightRules.FIRST_S, LightPlan.first.seconds); plans.forEach { assertTrue(it.name, it.seconds in 60..LightRules.MOST_S); assertNull(it.at(it.seconds.toDouble())); assertEquals(0.0, it.at(0.0)!!.strength, 0.01); assertTrue(it.at(it.seconds - 0.05)!!.strength < 0.02) }; Trip.entries.forEach { t -> t.lengths.forEach { assertEquals(it * 60, t.plan(10.0, it).seconds) } } }
    @Test fun oneYesAndItNeverFlashes() { val no = LightRules.ever.map { false }; assertTrue(LightRules.mayFlash(no, 0)); no.indices.forEach { i -> assertFalse(LightRules.mayFlash(no.mapIndexed { k, _ -> k == i }, 0)); assertFalse(LightRules.mayFlash(no.mapIndexed { k, _ -> if (k == i) null else false }, 0)) }
        assertFalse(LightRules.mayFlash(no, 91)); assertFalse(LightRules.mayFlash(no, -1)); assertFalse(LightRules.mayFlash(emptyList(), 0)); Trip.entries.forEach { assertEquals(it.name, it.flashes, it.plan(10.0).flashes) } }
    @Test fun theSlowLightNeverFlickers() { for (trip in listOf(Trip.Slow, Trip.Ember, Trip.Rain)) { var t = 0.0; var was = 0.0; val p = trip.plan(10.0); LightRun(p, { l -> assertTrue("${trip.name} $t", abs(l - was) < 0.03); was = l }, { t }, { t = it }, { true }).run() } }

    @Test fun aHandMayMove() { val r = Random(2)
        fun run(seconds: Int, at: (Double) -> DoubleArray): Double? { val h = Held(); var t = 0.0; while (t < seconds) { val v = at(t); if (h.feel(v[0], v[1], v[2], t)) return t; t += 0.02 }; return null }
        fun tilt(a: Double, more: Double = 0.0) = doubleArrayOf(0.0, (9.81 + more) * kotlin.math.sin(a), (9.81 + more) * kotlin.math.cos(a))
        assertNull("lying still", run(120) { tilt(0.4) }); assertNull("a hand that isn't quiet", run(300) { tilt(0.4 + 0.35 * kotlin.math.sin(it * 1.3), r.nextGaussian() * 2) }); assertNull("a bump", run(60) { tilt(0.4, if (it in 20.0..20.1) 25.0 else 0.0) })
        assertNull("half around and back", run(60) { tilt(if (it in 20.0..20.6) 2.0 else 0.4) }); assertNull("sinking slowly", run(200) { tilt(0.2 + it * 0.006) })
        assertTrue("turned away", run(60) { tilt(if (it > 20) 2.2 else 0.4) }!! in 20.0..22.0); assertTrue("dropped", run(60) { if (it in 20.0..20.4) doubleArrayOf(0.1, 0.1, 0.1) else tilt(0.4) }!! < 20.4); assertTrue("shaking hard and long", run(60) { tilt(0.4, if (it > 20) 14 * kotlin.math.sin(it * 25) else 0.0) }!! in 20.5..25.0) }

    @Test fun itFindsYourSpeed() { val r = Random(4); var close = 0; repeat(200) { k -> val mine = 8.0 + k % 5; val t = LightTaste(); val p = LightPlan.finder(); var x = 0.0; while (x < p.seconds) { val hz = p.at(x)!!.hz; if (hz > 0) { t.saw(hz, 0.5); if (r.nextDouble() < 0.5 * (0.04 + 0.22 * kotlin.math.exp(-(hz - mine) * (hz - mine) / 1.5))) t.tap(hz, x) }; x += 0.5 }; if (abs(t.best - mine) <= 1) close++ }
        println("best speed within one: $close of 200"); assertTrue(close > 160); assertEquals(10.0, LightTaste().best, 0.0); assertFalse(LightTaste().known) }
    @Test fun itIsKept() { val t = LightTaste(); t.saw(9.0, 100.0); t.saw(10.0, 100.0); t.saw(11.0, 100.0); repeat(9) { t.tap(9.0, it * 4.0) }; assertEquals(t.save(), LightTaste.of(t.save()).save()); assertEquals(9.0, LightTaste.of(t.save()).best, 0.0); assertEquals(10.0, LightTaste.of("x,1").best, 0.0) }
    @Test fun theLightFallsOnTheBeat() { assertEquals(10.0, LightTaste.onBeat(120.0, 10.4)!!, 1e-9); for (b in 40..240) LightTaste.onBeat(b.toDouble(), 10.0)?.let { assertTrue(it in LightRules.SLOWEST..LightRules.FASTEST); assertEquals(0.0, (it * 60 / b) % 1.0, 1e-9) } ?: fail("$b"); assertNull(LightTaste.onBeat(0.0, 10.0)); assertNull(LightTaste.onBeat(Double.NaN, 10.0)) }

    /** Loud enough to hear, never at the limit, no clicks at the start, gone at the end, and quick enough for an old phone. */
    @Test fun everyPieceOfMusicIsWellBehaved() { val rate = 44_100; val out = System.getProperty("music.dir"); for (s in Score.entries) { val m = LightMusic(rate, s, s.ordinal % 2 == 0, 7); val b = ShortArray(2_048); val all = ArrayList<ShortArray>(); var t = 0.0; val begun = System.nanoTime()
        while (t < 60) { m.fill(b, t, 10.0, true); all += b.copyOf(); t += 1_024.0 / rate }; val took = (System.nanoTime() - begun) / 1e9; assertTrue(LightMusic.peak(all[0]) < 0.02)
        val x = all.flatMap { it.asList() }.map { it / 32_768.0 }; val loud = kotlin.math.sqrt(x.sumOf { it * it } / x.size); val top = all.maxOf { LightMusic.peak(it) }; val middle = abs(x.average())
        println("$s: loudness %.3f, peak %.2f, a minute took %.2f s".format(loud, top, took)); assertTrue("$s $loud", loud in 0.02..0.30); assertTrue("$s $top", top < 0.80); assertTrue("$s", middle < 0.01); assertTrue("$s $took", took < 12)
        if (out != null) java.io.File(out).apply { mkdirs() }.resolve("$s.pcm").outputStream().buffered().use { f -> all.forEach { c -> c.forEach { v -> f.write(v.toInt()); f.write(v.toInt() shr 8) } } }
        repeat(400) { m.fill(b, t, 0.0, false) }; assertTrue("$s fades", m.silent); assertTrue(LightMusic.peak(b) < 0.002) } }

    @Test fun whatYouTellIsUnderstood() { val a = Told.of("At first nothing, then blue and purple spirals turning into a tunnel, and golden dots everywhere"); assertEquals(listOf(Shape.Spiral, Shape.Tunnel, Shape.Dots), a.shapes); assertEquals(listOf(Ink.Blue, Ink.Violet, Ink.Gold), a.inks); assertNull(a.bad)
        assertNull(Told.of("No headache, I didn't feel dizzy at all, not scared. Red honeycombs").bad); assertEquals("a headache", Told.of("It was nice but I got a headache").bad); assertEquals("twitching", Told.of("my arm twitched").bad); assertEquals("feeling sick", Told.of("I\u2019m feeling a bit sick").bad); assertEquals("dizziness", Told.of("no idea why, dizzy").bad); assertNull(Told.of("A sick beat").shapes.firstOrNull())
        assertTrue("red isn't in tired", Told.of("I was tired and bored").inks.isEmpty()); assertTrue(Told.of("").shapes.isEmpty())
        val s = Told.of("spirals"); assertNull(Told.line(s, emptyList())); assertEquals("That's spirals for the third time.", Told.line(s, listOf(s, Told.of("blue"), s))); assertEquals("Spirals are new. You never told me about those before.", Told.line(s, listOf(Told.of("waves"), Told.of("blue")))) }
}
