package app.ultimate.alfie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class PlansTest {
    private val sat = LocalDate.of(2026, 12, 26); private val leo = "yo can u come thru to leos thing next friday like 7ish, its at the bowling place on 5th, bring the cooler"
    @Test fun onlyMessagesThatNameADayWakeHim() {
        for (s in listOf(leo, "dinner at moms sunday 5pm", "your appointment is confirmed for 01/05 at 10:15 AM", "practice moved to Jan 8 at 4", "u free tmrw?")) assertTrue(s, PlanTalk.maybe(s))
        for (s in listOf("haha yeah that was wild", "Your code is 113399, valid today", "40% off everything today", "Your package was delivered today", "ok", "that monstrous movie", "sunny out")) assertFalse(s, PlanTalk.maybe(s))
    }
    @Test fun aPlanIsRead() {
        val p = PlanTalk.read("Leos thing | next friday | 7ish | bowling place on 5th | the cooler", leo, sat, "Priya", "k")!!
        assertEquals(LocalDate.of(2027, 1, 1), p.day); assertEquals(LocalTime.of(19, 0), p.time); assertEquals("bowling place on 5th", p.place); assertEquals("the cooler", p.bring)
        assertEquals("Priya wrote about a plan: Leos thing, Friday at 7 pm. Bring: the cooler. Put it on your calendar?", p.line(sat))
    }
    @Test fun whatIsNotInTheMessageIsLeftOut() {
        val said = "dinner sunday?"; val p = PlanTalk.read("Dinner | sunday | 6pm | The Olive Room | wine", said, sat)!!; assertNull("made-up time", p.time); assertEquals("", p.place); assertEquals("", p.bring)
        assertNull("made-up day", PlanTalk.read("Dinner | monday | ? | ? | ?", said, sat)); assertNull("made-up plan", PlanTalk.read("Wedding rehearsal | sunday | ? | ? | ?", said, sat)); assertNull(PlanTalk.read("NONE", said, sat)); assertNull(PlanTalk.read("Sure! Here is the plan you asked for", said, sat))
    }
    @Test fun tidiedWordsStillCount() { val p = PlanTalk.read("Game night | tomorrow | 8pm | my place | ?", "Game night tmrw 8pm my place, u in?", sat)!!; assertEquals(sat.plusDays(1), p.day); assertEquals(LocalTime.of(20, 0), p.time); assertEquals("my place", p.place)
        assertEquals(LocalTime.of(21, 0), PlanTalk.read("Movie | tonight | 9:00 PM | Rialto | ?", "Movie is at 9 tonight at the Rialto", sat)!!.time) }
    @Test fun days() {
        assertEquals(LocalDate.of(2026, 12, 27), PlanTalk.day("sunday", sat)); assertEquals(LocalDate.of(2027, 1, 5), PlanTalk.day("01/05", sat)); assertEquals(LocalDate.of(2027, 1, 8), PlanTalk.day("jan 8", sat)); assertEquals(sat, PlanTalk.day("tonight", sat)); assertEquals(sat.plusDays(1), PlanTalk.day("tmrw", sat)); assertNull(PlanTalk.day("13/45", sat)); assertNull(PlanTalk.day("whenever", sat))
        val tue = LocalDate.of(2026, 12, 29); assertEquals("this week's", LocalDate.of(2027, 1, 1), PlanTalk.day("friday", tue)); assertEquals("the one after", LocalDate.of(2027, 1, 8), PlanTalk.day("next friday", tue))
    }
    @Test fun times() { assertEquals(LocalTime.of(10, 15), PlanTalk.time("10:15 AM")); assertEquals(LocalTime.of(17, 0), PlanTalk.time("5pm")); assertEquals(LocalTime.of(9, 30), PlanTalk.time("9:30")); assertEquals(LocalTime.of(21, 0), PlanTalk.time("9", evening = true)); assertEquals(LocalTime.MIDNIGHT, PlanTalk.time("12 am")); assertEquals(LocalTime.of(12, 0), PlanTalk.time("12 pm")); assertNull(PlanTalk.time("45")) }
}
