package app.ultimate.launcher

import org.junit.Assert.*
import org.junit.Test

class HomeSpacesTest {
    private val home = mapOf("homeStyle" to "Lists", "placed" to "7:160", "board" to "c:Battery,w:9:120")
    private fun two(c: Comes = Comes.Never) = SpaceMath.add(SpaceBook(), " Work ", home)!!.let { b -> b.copy(all = b.all.map { if (it.id == "s2") it.copy(comes = c) else it }) }
    @Test fun theFirstOneYouMakeMakesTwo() { val b = two(); assertEquals(listOf("Home", "Work"), b.all.map { it.name }); assertEquals(SpaceMath.FIRST, b.now); assertEquals(home, b.all[0].state); assertEquals(setOf(7, 9), SpaceMath.widgets(home))
        assertTrue("one widget can't sit in two", SpaceMath.widgets(b.all[1].state).isEmpty()); assertEquals("the rest is the same", "Lists", b.all[1].state["homeStyle"]); assertNull(SpaceMath.add(b, "  ", home)) }
    @Test fun youCanSayWhichOne() { val b = SpaceMath.add(two(), "Late evening", home)!!
        assertEquals("Work", SpaceMath.named(b, "work")?.name); assertEquals("Late evening", SpaceMath.named(b, "evening")?.name); assertEquals("Home", SpaceMath.named(b, "home")?.name); assertEquals("the next one", "Work", SpaceMath.named(b, "")?.name)
        assertNull(SpaceMath.named(b, "parking")); assertNull("two could be meant", SpaceMath.named(SpaceMath.add(b, "Work late", home)!!, "late")) }
    @Test fun noMoreThanSix() { var b = SpaceBook(); while (true) b = SpaceMath.add(b, "One more", home) ?: break; assertEquals(SpaceMath.MOST, b.all.size); assertEquals(SpaceMath.MOST, b.all.map { it.id }.toSet().size) }
    @Test fun leavingKeepsHowItIsNow() { val now = home + ("homeStyle" to "Grid"); val b = SpaceMath.go(two(), "s2", now)!!; assertEquals("s2", b.now); assertEquals(now, b.all[0].state); assertNull("already there", SpaceMath.go(b, "s2", now)); assertNull(SpaceMath.go(b, "gone", now)); assertEquals(SpaceMath.FIRST, SpaceMath.after(b)!!.id); assertNull(SpaceMath.after(SpaceBook())) }
    @Test fun neverTheOneYouAreIn() { val b = two(); assertEquals(b, SpaceMath.remove(b, b.now)); assertEquals(1, SpaceMath.remove(b, "s2").all.size) }
    @Test fun itComesOnceAndGoesAgain() { var b = two(Comes.Car); val out = SpaceSigns(600); val car = out.copy(car = true)
        fun step(s: SpaceSigns): String? { val (n, to) = SpaceMath.look(b, s); b = n; if (to != null) b = SpaceMath.go(b, to, home)!!; return to }
        assertNull(step(out)); assertEquals("s2", step(car)); assertNull("only once", step(car)); assertEquals(SpaceMath.FIRST, step(out)); assertNull(step(out))
        // You pick your own home while driving: it stays, also when you arrive.
        assertEquals("s2", step(car)); b = SpaceMath.go(b, SpaceMath.FIRST, home)!!; assertNull(step(car)); assertNull(step(out)); assertEquals(SpaceMath.FIRST, b.now) }
    @Test fun theMoreParticularOneWins() { var b = two(Comes.Hours(22 * 60, 6 * 60)); b = SpaceMath.add(b, "Desk", home)!!; b = b.copy(all = b.all.map { if (it.id == "s3") it.copy(comes = Comes.At("p1", "The desk")) else it })
        assertEquals("s2", SpaceMath.wanted(b, SpaceSigns(60))); assertEquals("s3", SpaceMath.wanted(b, SpaceSigns(60, place = "p1"))); assertNull(SpaceMath.wanted(b, SpaceSigns(720, place = "p9")))
        // From one that came straight into another: home is still where it ends.
        var (n, to) = SpaceMath.look(b, SpaceSigns(60)); n = SpaceMath.go(n, to!!, home)!!; val (m, next) = SpaceMath.look(n, SpaceSigns(60, place = "p1")); assertEquals("s3", next); assertEquals(SpaceMath.FIRST, SpaceMath.look(SpaceMath.go(m, next!!, home)!!, SpaceSigns(720)).second) }
    @Test fun itSurvivesBeingWritten() { var b = two(Comes.At("p", "The \"shop\"")); b = SpaceMath.add(b, "Night", home)!!; b = b.copy(all = b.all.map { if (it.id == "s3") it.copy(comes = Comes.Hours(5, 9)) else it }, came = "s3", from = "home"); assertEquals(b, SpaceMath.read(SpaceMath.write(b))); assertEquals(SpaceBook(), SpaceMath.read("{")); assertEquals(SpaceBook(), SpaceMath.read(null)) }
}
