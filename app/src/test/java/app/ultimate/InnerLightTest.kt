package app.ultimate

import app.ultimate.inlight.*
import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class InnerLightTest {
    private val plans = listOf(LightPlan.first, LightPlan.finder(), LightPlan.still) + listOf(-5.0, 7.0, 10.0, 12.0, 40.0, Double.NaN).flatMap { listOf(LightPlan.calm(it), LightPlan.deep(it)) }
    /** Counts real flashes in every second of every session, also when the clock stutters. */
    @Test fun neverFasterThanAllowed() { val r = Random(1); for (p in plans) for (stutter in listOf(false, true)) { val f = Flasher(p); var t = 0.0; var on = false; val ups = ArrayList<Double>(); while (t < p.seconds) { val l = f.light(t); assertTrue(l in 0.0..1.0); val hz = p.at(t)!!.hz; if (hz > 0 && l > 0 && !on) ups += t; on = l > 0 && hz > 0; t += if (stutter) 0.002 + r.nextDouble() * 0.03 else 0.002 }
        for (i in ups.indices) { val n = ups.drop(i).takeWhile { it < ups[i] + 1.0 }.size; assertTrue("${p.name}: $n in a second", n <= 13) } } }
    @Test fun itLastsAsLongAsAllowed() { assertEquals(LightRules.FIRST_S, LightPlan.first.seconds); plans.forEach { assertTrue(it.name, it.seconds <= LightRules.MOST_S); assertNull(it.at(it.seconds.toDouble())); assertEquals(0.0, it.at(0.0)!!.strength, 0.01); assertTrue(it.at(it.seconds - 0.05)!!.strength < 0.02) } }
    @Test fun oneYesAndItNeverFlashes() { val no = LightRules.ever.map { false }; assertTrue(LightRules.mayFlash(no, 0)); no.indices.forEach { i -> assertFalse(LightRules.mayFlash(no.mapIndexed { k, _ -> k == i }, 0)); assertFalse(LightRules.mayFlash(no.mapIndexed { k, _ -> if (k == i) null else false }, 0)) }
        assertFalse(LightRules.mayFlash(no, 91)); assertFalse(LightRules.mayFlash(no, -1)); assertFalse(LightRules.mayFlash(emptyList(), 0)); assertFalse(LightRules.ready(listOf(true, true, true, false))); assertTrue(LightRules.ready(List(4) { true })); assertTrue(LightPlan.still.parts.all { it.from == 0.0 && it.to == 0.0 }) }
    @Test fun theSlowLightNeverFlickers() { val f = Flasher(LightPlan.still); var was = f.light(0.0); var turns = 0; var up = true; for (i in 1..6_000) { val l = f.light(i * 0.05); assertTrue(abs(l - was) < 0.03); if (l != was) { if (l > was != up) turns++; up = l > was }; was = l }; assertTrue("$turns", turns in 50..70) }
    @Test fun itFindsYourSpeed() { val r = Random(4); var close = 0; var plain = 0; repeat(200) { k -> val mine = 8.0 + k % 5; val t = LightTaste(); val p = LightPlan.finder(); var x = 0.0; while (x < p.seconds) { val hz = p.at(x)!!.hz; if (hz > 0) { t.saw(hz, 0.5); if (r.nextDouble() < 0.5 * (0.04 + 0.22 * kotlin.math.exp(-(hz - mine) * (hz - mine) / 1.5))) t.tap(hz, x) }; x += 0.5 }; if (abs(t.best - mine) <= 1) close++; if (abs(10 - mine) <= 1) plain++ }
        println("best speed within one: $close of 200, always ten: $plain"); assertTrue(close > 160); assertEquals(10.0, LightTaste().best, 0.0); assertFalse(LightTaste().known) }
    @Test fun itIsKept() { val t = LightTaste(); t.saw(9.0, 100.0); t.saw(10.0, 100.0); t.saw(11.0, 100.0); repeat(9) { t.tap(9.0, it * 4.0) }; assertEquals(t.save(), LightTaste.of(t.save()).save()); assertEquals(9.0, LightTaste.of(t.save()).best, 0.0); assertEquals(10.0, LightTaste.of("x,1").best, 0.0); t.tap(12.0, 32.5); assertEquals(t.save(), LightTaste.of(t.save()).save()) }
    @Test fun theLightFallsOnTheBeat() { assertEquals(10.0, LightTaste.onBeat(120.0, 10.4)!!, 1e-9); for (b in 40..240) LightTaste.onBeat(b.toDouble(), 10.0)?.let { assertTrue(it in LightRules.SLOWEST..LightRules.FASTEST); assertEquals(0.0, (it * 60 / b) % 1.0, 1e-9) } ?: fail("$b"); assertNull(LightTaste.onBeat(0.0, 10.0)); assertNull(LightTaste.onBeat(Double.NaN, 10.0)) }
    @Test fun aPhoneThatCantKeepTimeIsNoticed() { val a = LightTiming(); repeat(200) { a.add(3.0) }; assertTrue(a.good); val b = LightTiming(); repeat(200) { b.add(if (it % 4 == 0) 30.0 else 2.0) }; assertFalse(b.good) }
}
