package app.ultimate.orb

import org.junit.Assert.*
import org.junit.Test

class WakeTalkTest {
    private val now = 1_790_000_000_000L
    private fun day(event: Happening? = null, first: Happening? = null, battery: Int? = 80, charging: Boolean = false) = DayFacts(now, "2026-12-28", 23, event = event, firstToday = first, battery = battery, charging = charging)
    @Test fun thrownPutDownOrWokenAgain() { assertEquals(Play.ThrownAwake, WakeTalk.how(Play.Threw, null)); assertEquals(Play.ThrownAwake, WakeTalk.how(Play.Broke, WakeTalk.AGAIN + 1)); assertEquals(Play.Woken, WakeTalk.how(Play.Petted, null)); assertEquals(Play.WokenAgain, WakeTalk.how(Play.Threw, 60_000)) }
    @Test fun oneThingThatMattersAndOnlyWhatIsKnown() {
        val soon = Happening(1, "Dentist", now + 3_600_000, "3:00 PM"); assertEquals("Since I'm up: Dentist at 3:00 PM.", WakeTalk.news(day(first = soon, battery = 10), 4))
        assertNull("not hours ahead, not over", WakeTalk.news(day(event = soon.copy(at = now - 1), first = soon.copy(at = now + 4 * 3_600_000)), 0))
        assertEquals("Also, we're down to 10%.", WakeTalk.news(day(battery = 10), 4)); assertEquals("4 things came in while I was out.", WakeTalk.news(day(battery = 10, charging = true), 4)); assertEquals("One thing came in while I was out.", WakeTalk.news(null, 1)); assertNull(WakeTalk.news(null, 0))
    }
    @Test fun itOffersWhatItCanDo() { val t = WakeTalk.thought("Whoa!", "Also, we're down to 10%.", 2, true, "k"); assertEquals("Whoa! Also, we're down to 10%.", t.text); assertEquals(listOf(ThoughtDo.Talk, ThoughtDo.News, ThoughtDo.Nap), t.choices.map { it.what }); assertEquals(listOf(ThoughtDo.Nap), WakeTalk.thought("Whoa!", null, 0, false, "k").choices.map { it.what }) }
    @Test fun everyTemperHasShortWords() { for (t in Temper.entries) for (p in listOf(Play.Woken, Play.ThrownAwake, Play.WokenAgain)) assertTrue("$t $p", PlayTalk.all(p, t).isNotEmpty() && PlayTalk.all(p, t).all { it.length < 60 }) }
}
