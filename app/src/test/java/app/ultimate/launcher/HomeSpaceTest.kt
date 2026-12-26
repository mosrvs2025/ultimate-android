package app.ultimate.launcher

import app.ultimate.health.ActivityMath
import app.ultimate.search.PaletteMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** The rules behind the dial, the clock's month, the dock's magnifier and the notes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HomeSpaceTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun aMonthIsWholeWeeksFromTheFirstDayYouUse() {
        val dec = YearMonth.of(2026, 12)                                            // starts on a Tuesday, 31 days
        val mon = MonthMath.cells(dec, DayOfWeek.MONDAY); val sun = MonthMath.cells(dec, DayOfWeek.SUNDAY)
        assertEquals(1, mon.takeWhile { it == null }.size); assertEquals(2, sun.takeWhile { it == null }.size)
        listOf(mon, sun).forEach { assertEquals(0, it.size % 7); assertEquals(31, it.count { d -> d != null }) }
        val feb = MonthMath.cells(YearMonth.of(2027, 2), DayOfWeek.MONDAY)          // exactly four weeks, nothing blank
        assertEquals(28, feb.size); assertEquals(LocalDate.of(2027, 2, 1), feb.first())
        assertEquals(DayOfWeek.SUNDAY, MonthMath.week(DayOfWeek.MONDAY).last())
        val t = LocalDate.of(2026, 12, 31)
        assertEquals("Tomorrow", MonthMath.name(t.plusDays(1), t))
    }

    @Test fun theDialRestsOnACard() {
        assertEquals(2, DialMath.rest(1.6f, 0f, 5, true))
        assertEquals("a fling goes at most three further", 5, DialMath.rest(2f, 500f, 5, true))
        assertEquals("round and round backwards", -1, DialMath.rest(0f, -6f, 5, true))
        assertEquals("two cards have ends", 1, DialMath.rest(1f, 50f, 2, false)); assertEquals(0, DialMath.rest(0f, -50f, 2, false))
        assertEquals(1f, DialMath.scale(0f), 1e-4f)
        assertTrue(DialMath.scale(1f) < 1f && DialMath.alpha(1f) < 1f && DialMath.y(1f) > 0f && DialMath.y(-1f) < 0f)
    }

    @Test fun theDialNeedsRoom() {
        assertNull("too narrow for both", SideRoom.width(270f))
        assertTrue(SideRoom.width(304f)!! in 84f..116f)
        assertEquals("wide when unfolded", 190f, SideRoom.width(700f)!!, 0f)
    }

    @Test fun noDialIsRemembered() {
        assertEquals(emptySet<SideFace>(), SideFace.decode(SideFace.encode(emptySet())))
        val some = setOf(SideFace.Torch, SideFace.Note)
        assertEquals(some, SideFace.decode(SideFace.encode(some)))
        val s = LauncherSettings(dial = some)
        val stored = SettingsCodec.extras(s)
        assertEquals(some, SettingsCodec.withExtras(LauncherSettings()) { stored[it] }.dial)
        assertEquals("on until you say otherwise", SideFace.entries.toSet(), SettingsCodec.withExtras(LauncherSettings()) { null }.dial)
    }

    @Test fun cardsOnlySayWhatIsKnown() {
        val none = SideCards.build(SideFace.entries.toSet(), SideFacts())
        assertFalse("no reading, no card", none.any { it.face in setOf(SideFace.Battery, SideFace.Torch, SideFace.Drive) })
        assertEquals("Write a note", none.first { it.face == SideFace.Note }.title)
        assertEquals("Your day", none.first { it.face == SideFace.Next }.title)
        assertEquals("Nothing next", SideCards.build(setOf(SideFace.Next), SideFacts(calendar = true)).single().title)
        assertTrue(SideCards.build(setOf(SideFace.Torch), SideFacts(torch = true)).single().lit)
    }

    @Test fun theDockSwellsUnderTheFingerAndShrinksAtItsEnds() {
        assertEquals(1f, DockLens.bump(0f), 1e-4f); assertTrue(DockLens.bump(1f) in 0.1f..0.9f); assertEquals(0f, DockLens.bump(3f), 0f)
        val still = DockLens.scale(DockLens.edge(3f, 3f, 1f, 1f), 0f, 0f)
        assertEquals("nothing changes until you touch it", 1f, still, 1e-3f)
        assertTrue(DockLens.scale(1f, 0f, 1f) > DockLens.scale(1f, 1f, 1f))
        assertEquals("the first icon is full size while nothing is hidden before it", 1f, DockLens.edge(0f, 5f, 0f, 1f), 1e-3f)
        assertEquals("small as it leaves", DockLens.SMALL, DockLens.edge(0f, 5f, 1f, 1f), 1e-3f)
    }

    @Test fun notesAreKeptAndUndone() {
        val f = File(dir.root, "n.json"); var now = 1_000L
        val n = HomeNotes(f) { now }
        assertNull(n.add("  \n")); val a = n.add("Milk\nand eggs")!!; now = 2_000; val b = n.add("Call the bank \"today\" 🙂")!!
        assertEquals(listOf(b, a), HomeNotes(f).all.value)
        assertEquals(listOf(a), n.search("eggs MILK")); assertEquals("Milk", a.title)
        now = 3_000; assertTrue(n.edit(a.id, "Milk")); assertEquals(a.id, n.all.value.first().id)
        val gone = n.remove(b.id)!!; assertEquals(1, HomeNotes(f).all.value.size)
        n.restore(gone); assertEquals(2, HomeNotes(f).all.value.size)
        n.edit(b.id, " "); assertEquals(1, n.all.value.size)
    }

    @Test fun aDamagedNotesFileIsSetAsideNotLost() {
        val f = File(dir.root, "n.json").apply { writeText("[{\"id\":1,") }
        val n = HomeNotes(f) { 5L }
        assertTrue(n.all.value.isEmpty()); n.add("new")
        assertEquals("[{\"id\":1,", File(dir.root, "n.json.unreadable-5").readText())
    }

    @Test fun theSameNotificationAgainIsOneResult() {
        assertEquals(listOf("a" to 3, "b" to 1), PaletteMath.collapse(listOf("a", "b", "a", "a")) { it })
    }

    @Test fun bothStepCardsAgree() {
        for (ahead in listOf(-1200.0, -299.0, -200.0, 0.0, 250.0, 301.0, 900.0)) {
            val p = ActivityMath.Pace(1_000.0, ahead, 5_000, null)
            assertEquals("$ahead", HomeCards.paceShort(p) == "on your usual pace", ActivityMath.paceWords(p, 700)!!.startsWith("Right on"))
        }
    }

    /** Turned by a hair at a time, nothing about a card jumps, none is ever seen edge-on, and each is gone before it is taken away. */
    @Test fun theDialNeverDropsACard() {
        var d = -1.7f
        while (d < 1.7f) {
            val e = d + 0.005f
            for ((name, f, most) in listOf<Triple<String, (Float) -> Float, Float>>(Triple("lean", DialMath::lean, 2f), Triple("fade", DialMath::alpha, 0.02f), Triple("hinge", DialMath::hinge, 0.02f), Triple("fold", DialMath::fold, 0.03f), Triple("size", DialMath::scale, 0.02f), Triple("place", DialMath::y, 0.02f)))
                assertTrue("$name jumps at $d: ${f(d)} to ${f(e)}", kotlin.math.abs(f(e) - f(d)) < most)
            assertTrue("edge-on at $d: ${DialMath.lean(d)}", kotlin.math.abs(DialMath.lean(d)) < 72f)
            if (kotlin.math.abs(d) <= 1f) assertTrue("too faint at $d", DialMath.alpha(d) > 0.55f)
            if (!DialMath.seen(d)) assertEquals(0f, DialMath.alpha(d), 1e-4f)
            d = e
        }
        assertEquals(0f, DialMath.pull(0f, 2), 0f); assertEquals(1f, DialMath.pull(1f, 2), 0f); assertTrue(DialMath.pull(9f, 2) < 1.46f && DialMath.pull(-9f, 2) > -0.46f)
    }
}
