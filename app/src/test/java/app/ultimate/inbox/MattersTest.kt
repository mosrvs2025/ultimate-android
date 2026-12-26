package app.ultimate.inbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MattersTest {
    private val now = 1_800_000_000_000L; private val none = Taste(emptyMap(), emptyMap())
    private fun w(title: String, cat: String? = null, app: String = "Chat", text: String = "hello", at: Long = now - 60_000) = Waiting("$title$at$text", "pkg.$app", app, title, text, at, cat)
    private fun r(who: String?, fate: Fate, app: String = "Chat") = Rec("pkg.$app", app, now, who.orEmpty(), "x", who, "msg", fate)

    @Test fun peopleYouOpenMatterAndTheOnesYouSweepAwayDont() {
        val t = Taste.of(List(4) { r("Sam", Fate.Tapped) } + List(20) { r("Raffle Group", Fate.Swiped) })
        assertTrue(Matters.matters(w("Sam", "msg"), t, now)); assertFalse(Matters.matters(w("Raffle Group", "msg"), t, now))
        assertTrue("someone new counts until you show otherwise", Matters.matters(w("Mia", "msg"), none, now))
    }

    @Test fun whatAnAppTookBackItselfSaysNothingAboutYou() = assertNull(Taste.of(List(20) { r("Sam", Fate.Withdrawn) }).person("Sam"))

    @Test fun callsAndCalendarAlwaysAndAdvertsAndOldCodesNever() {
        assertTrue(Matters.matters(w("Mom", "missed_call"), none, now)); assertTrue(Matters.matters(w("Dentist", "event", "Calendar"), none, now))
        assertFalse(Matters.matters(w("Flash sale", null, "Shop", "50% off, shop now"), none, now))
        assertTrue(Matters.matters(w("Bank", null, "Bank", "Your code is 123456"), none, now)); assertFalse(Matters.matters(w("Bank", null, "Bank", "Your code is 123456", now - 3_600_000), none, now))
        assertFalse("an app you haven't shown you care about", Matters.matters(w("New posts", null, "Social"), none, now))
    }

    @Test fun theLineNamesPeopleAndCountsTheRest() {
        val s = Matters.sort(listOf(w("Sam", "msg", text = "a"), w("Sam", "msg", text = "b"), w("Mia", "msg", at = now - 90_000)) + List(14) { w("post $it", null, "Social") }, none, now)
        assertEquals("While you were away: Sam (2) and Mia. The other 14 can wait.", Matters.line(s))
        assertEquals("While you were away: A, B, C and 1 more.", Matters.line(Matters.sort(listOf("A", "B", "C", "D").mapIndexed { i, n -> w(n, "msg", at = now - i * 1000) }, none, now)))
        assertNull("three from nobody isn't news", Matters.line(Matters.sort(List(3) { w("post $it", null, "Social") }, none, now)))
        assertNull(Matters.line(Matters.sort(emptyList(), none, now)))
    }

    @Test fun nothingIsLost() { val all = List(9) { w("n$it", if (it % 2 == 0) "msg" else null) }; val s = Matters.sort(all, none, now); assertEquals(all.toSet(), (s.matter + s.rest).toSet()) }

    @Test fun onlyAfterAWhileAndNotAgainStraightAway() {
        assertFalse(BackAgain.may(5 * 60_000L, now, 0)); assertTrue(BackAgain.may(25 * 60_000L, now, 0)); assertFalse(BackAgain.may(25 * 60_000L, now, now - 30 * 60_000L))
    }
}
