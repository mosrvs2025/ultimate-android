package app.ultimate.identities

import app.ultimate.rules.Event
import app.ultimate.rules.RuleMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One switch for a place is one rule: it starts there, ends when you leave, and is another one somewhere else. */
class HereTest {
    @Test fun aSwitchIsARuleForThatPlaceOnly() {
        val work = IdentityId(IdentityKind.Work, "Work", "p1"); val den = IdentityId(IdentityKind.Custom, "Kitchen at night", "p2")
        for (where in listOf(work, den)) for (d in HereDo.entries) {
            val r = d.rule(where)
            assertTrue(RuleMatcher.starts(r, Event.Sensed(where.enterKey, ""))); assertTrue(RuleMatcher.ends(r, Event.Sensed(where.leaveKey!!, ""))); assertTrue("it can be put back", r.actions.all { it.type.undoable })
            assertFalse(RuleMatcher.starts(r, Event.Sensed("identity:gym", "")))
        }
        assertEquals(6, listOf(work, den).flatMap { w -> HereDo.entries.map { it.id(w) } }.toSet().size)
    }
    @Test fun itSaysWhereYouAreInPlainWords() {
        IdentityKind.entries.forEach { k -> val t = HereTalk.arriving(IdentityId(k, "Studio")); assertFalse(t, t.contains("dentity")) }
        assertEquals("I'm sure", HereTalk.sure(0.9)); assertEquals("I'm guessing", HereTalk.sure(0.2))
    }
}
