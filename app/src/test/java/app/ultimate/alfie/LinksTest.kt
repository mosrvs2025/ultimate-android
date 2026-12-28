package app.ultimate.alfie

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up days with a cause planted among a lot of noise, so it is known what should be found. */
class LinksTest {
    private val start = LocalDate.of(2026, 1, 1)
    private fun life(seed: Int, n: Int, real: Boolean = true): List<DayRow> { val r = Random(seed); var late = false
        return (0 until n).map { i -> val short = real && late && r.nextDouble() < 0.85; late = r.nextDouble() < 0.35
            val tags = HashSet<String>(); if (late) tags += "late shift"; for (k in 0 until 60) if (r.nextDouble() < 0.3) tags += "song $k"; val sleep = if (short) 5.0 + r.nextDouble() else 6.3 + r.nextDouble() * 2
            DayRow(start.plusDays(i.toLong()), mapOf(Measure.Sleep to sleep, Measure.Screen to (if (real && sleep < 6.2) 300.0 else 150.0) + r.nextDouble() * 100, Measure.Steps to 5_000 + r.nextDouble() * 9_000), tags) } }

    @Test fun `it finds the real cause and hardly any other`() {
        var found = 0; var wrong = 0; val low = Links.low(Measure.Sleep)
        repeat(20) { s -> val l = Links.to(Links.Web(life(s, 60)), low); if (l.any { it.cause == "late shift" && it.before }) found++; wrong += l.count { it.cause.startsWith("song") } }
        println("60 days: found $found of 20, wrong $wrong"); assertTrue("found $found", found >= 16); assertTrue("wrong $wrong", wrong <= 6)
        var early = 0; repeat(20) { s -> if (Links.to(Links.Web(life(s, 30)), low).any { it.cause == "late shift" }) early++ }; println("30 days: found $early of 20")
    }
    @Test fun `nothing to find is nothing found`() {
        var wrong = 0; repeat(20) { s -> val w = Links.Web(life(100 + s, 60, real = false)); Measure.entries.forEach { m -> if (Links.low(m) in w.things) wrong += Links.to(w, Links.low(m)).size } }
        println("60 comparisons without a cause: $wrong links"); assertTrue("wrong $wrong", wrong <= 9)
    }
    @Test fun `it goes back step by step, to what really was there`() {
        val l = life(3, 90).toMutableList(); val end = l.last().day
        l[88] = l[88].copy(tags = setOf("late shift", "song 1")); l[89] = l[89].copy(values = mapOf(Measure.Sleep to 5.2, Measure.Screen to 390.0, Measure.Steps to 8_000.0), tags = setOf("song 2"))
        assertEquals(listOf("late shift" to 1, Links.low(Measure.Sleep) to 0), Links.back(Links.Web(l), Links.high(Measure.Screen), end).map { it.thing to it.ago })
        l[88] = l[88].copy(tags = setOf("song 1")); assertTrue(Links.back(Links.Web(l), Links.high(Measure.Screen), end).none { it.thing == "late shift" })
    }
    @Test fun `chance is counted exactly`() { assertEquals(1.0, Links.chance(0, 5, 5, 20), 1e-9); assertEquals(1.0 / 15504, Links.chance(5, 5, 5, 20), 1e-9); assertEquals(0.5, Links.chance(1, 1, 5, 10), 1e-9) }
    @Test fun `a day that wasn't recorded says nothing`() { val w = Links.Web(life(1, 30) + DayRow(start.plusDays(40), mapOf(Measure.Steps to 9_000.0))); assertEquals(null, w.on("late shift", start.plusDays(40))); assertEquals(null, w.on(Links.low(Measure.Sleep), start.plusDays(40))) }
    @Test fun `a why finds its day and its chain`() {
        val l = life(3, 30).toMutableList(); val today = l.last().day; l[28] = l[28].copy(tags = setOf("late shift", "song 1")); l[29] = DayRow(today, mapOf(Measure.Sleep to 5.2))
        val b = Why.answer("Why am I so tired today?", l, today)!!; val w = b.words; val n = b.from; assertEquals("late shift", b.blamed.cause); println(w + " | " + n.text); assertEquals(NoteKind.Body, n.kind); assertTrue(w, w.startsWith("Probably late shift yesterday. That's how you got to 5 h 1") && "less than usual" in w); assertTrue(n.text, "days with late shift the day before" in n.text)
        assertEquals("crossed out is never blamed again", null, Why.answer("Why am I so tired today?", l, today, setOf(b.blamed.key))?.takeIf { it.blamed.cause == "late shift" })
        l[29] = DayRow(today, mapOf(Measure.Sleep to 7.4)); assertEquals("an ordinary night explains nothing", null, Why.answer("Why am I so tired today?", l, today))
    }
    @Test fun `only a why about you`() {
        listOf("why am I so tired", "how come I slept so badly?", "why can't I sleep well").forEach { assertEquals(it, Links.low(Measure.Sleep), Why.of(it)) }
        assertEquals(Links.high(Measure.Screen), Why.of("why was I on my phone so much yesterday")); listOf("am I tired", "why is the sky blue", "why do cats sleep so little").forEach { assertEquals(it, null, Why.of(it)) }
    }
    @Test fun `you can tell him he is wrong`() { listOf("no", "nope, that's not it", "that's wrong", "No, it wasn't the late shift", "that is not true").forEach { assertTrue(it, Why.denies(it)) }; listOf("no idea what to eat", "yes", "that's what I thought", "why?").forEach { assertTrue(it, !Why.denies(it)) } }
    @Test fun `the map keeps things apart and in the picture`() {
        val m = Measure.entries.flatMap { listOf(Links.low(it), Links.high(it)) }.toSet(); fun l(a: String, b: String) = Link(a, b, true, 0.8, 0.2, 0.001, 30)
        val d = MindMap.place(listOf(l("a late shift", "less sleep"), l("less sleep", "more screen time"), l("carts", "more steps"), l("kim", "less sleep"), l("lo-fi", "more focus"), l("rain", "less steps")), m::contains)
        assertEquals(10, d.size); assertTrue(d.all { it.x in -1f..1f && it.y in -1f..1f }); for (a in d) for (b in d) if (a !== b) assertTrue("${a.thing} ${b.thing}", kotlin.math.hypot(a.x - b.x, a.y - b.y) > 0.25f)
        assertEquals("less sleep", MindMap.near(d, d.first { it.thing == "less sleep" }.x, d.first { it.thing == "less sleep" }.y, 0.1f)?.thing); assertTrue(MindMap.place(emptyList(), m::contains).isEmpty())
    }
}
