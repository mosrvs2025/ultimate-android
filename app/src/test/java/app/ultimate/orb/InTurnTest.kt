package app.ultimate.orb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InTurnTest {
    private fun t(key: String, kind: ThoughtKind = ThoughtKind.Work) = Thought(kind, key, key)
    private val update = t("update:1", ThoughtKind.Update); private val trial = t("try:x", ThoughtKind.Fresh)

    @Test fun `what comes by itself waits for its turn`() {
        val q = InTurn(); assertFalse(q.waits(null, update, false, false)); assertTrue(q.waits(update, trial, false, false)); assertTrue("not over a talk", q.waits(null, update, true, false))
    }
    @Test fun `an answer to a tap, a word about a throw and waking up come at once`() {
        val q = InTurn(); assertFalse(q.waits(update, trial, false, true)); assertFalse(q.waits(update, t("update:1:ok", ThoughtKind.Update), false, false)); assertFalse(q.waits(update, t("play:1", ThoughtKind.Play), false, false)); assertFalse(q.waits(update, t("woke:1"), false, false))
        assertFalse("banter makes way", q.waits(t("play:1", ThoughtKind.Play), update, false, false))
    }
    @Test fun `reminders first, and never lost`() {
        val q = InTurn(1_000); val r = t("reminder:1", ThoughtKind.Reminder); q.add(update, 5, 0); q.add(update, 6, 0); q.add(r, 7, 0); assertEquals(2, q.size)
        assertEquals(r to 7L, q.next(500)); assertEquals(update to 6L, q.next(500)); assertNull(q.next(500))
        q.add(update, 5, 0); q.add(r, 7, 0); assertEquals(r, q.next(9_000)?.first); assertNull("too old by now", q.next(9_000))
        q.add(t("park:1"), 1, 0); q.drop("park:"); assertNull(q.next(1))
    }
}
