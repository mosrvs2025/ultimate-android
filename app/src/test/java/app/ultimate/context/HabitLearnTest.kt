package app.ultimate.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitLearnTest {
    private val now = 1_800_000_000_000L
    private fun s(place: String? = null, hour: Int = 20) = Situation.of(hour, 3, false, false, null, place = place)

    @Test fun aNewKindOfClueDoesntFavourWhatYouRarelyOpen() {
        val m = HabitModel(); repeat(60) { m.observe("often", s(), now) }; repeat(3) { m.observe("rare", s(), now) }
        assertEquals("often", m.rank(s("at work"), now).first().tool); assertTrue(m.rank(s("at work"), now).first().probability > 0.85)
    }

    @Test fun itLearnsWhatYouOpenWhere() {
        val m = HabitModel(); repeat(12) { m.observe("clock", s("at work"), now); m.observe("music", s("at home"), now) }
        assertEquals("clock", m.rank(s("at work"), now).first().tool); assertEquals("music", m.rank(s("at home"), now).first().tool)
        assertTrue("at work" in m.rank(s("at work"), now).first().because); assertEquals("at work", HabitWords.say("at work") { null })
    }

    @Test fun notNowHoldsAtThatTimeOnlyAndCanBeTakenBack() {
        val m = HabitModel(); m.veto("a", s(), now)
        assertTrue(m.vetoed("a", s(), now)); assertFalse(m.vetoed("a", s(hour = 9), now)); assertFalse(m.vetoed("a", s(), now + 15 * 86_400_000L))
        assertTrue(HabitModel.fromJson(m.toJson()).vetoed("a", s(), now)); m.unveto("a"); assertFalse(m.vetoed("a", s(), now))
    }

    @Test fun theScoreCountsWhatReallyHappened() {
        var k = ""; repeat(20) { k = HabitScore.add(k, "a", listOf("a", "b"), listOf("c", "d")) }; repeat(10) { k = HabitScore.add(k, "c", listOf("a"), listOf("c", "d")) }; repeat(10) { k = HabitScore.add(k, "z", emptyList(), listOf("c")) }
        assertEquals(HabitScore(40, 30, 20, 10), HabitScore.read(k))
        assertEquals("Over your last 40 opens it guessed 30 times and was right 67% of them. Always offering your two most opened apps would be right 25% of the time.", HabitScore.read(k).line)
        assertNull("too few to mean anything", HabitScore.read("rrr").line); repeat(500) { k = HabitScore.add(k, "a", listOf("a"), emptyList()) }; assertEquals(HabitScore.KEEP, k.length)
        assertFalse("no app name is kept", k.any { it !in "nrwNRW" })
    }
}
