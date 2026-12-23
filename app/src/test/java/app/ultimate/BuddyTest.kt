package app.ultimate

import app.ultimate.orb.BuddyMind
import app.ultimate.orb.BuddyMind.Facts
import app.ultimate.orb.Mood
import org.junit.Assert.assertEquals
import org.junit.Test

class BuddyTest {
    private fun mood(f: Facts) = BuddyMind.mood(f)
    @Test fun talkingToItComesFirst() = assertEquals(Mood.Listening, mood(Facts(voice = Mood.Listening, working = true, music = true, battery = 3)))
    @Test fun workBeforeMusic() = assertEquals(Mood.Working, mood(Facts(working = true, music = true)))
    @Test fun tiredOnlyWhenLowAndNotCharging() { assertEquals(Mood.Tired, mood(Facts(battery = 12))); assertEquals(Mood.Calm, mood(Facts(battery = 12, charging = true))); assertEquals(Mood.Calm, mood(Facts(battery = null))) }
    @Test fun sleepyLateAndLeftAlone() { assertEquals(Mood.Sleepy, mood(Facts(hour = 1, idleMs = 200_000))); assertEquals(Mood.Calm, mood(Facts(hour = 1, idleMs = 10_000))); assertEquals(Mood.Calm, mood(Facts(hour = 14, idleMs = 200_000))) }
    @Test fun tucksOnlyWhenPushedOver() { assertEquals(-81, BuddyMind.tuck(-60, 180, 1080)); assertEquals(981, BuddyMind.tuck(960, 180, 1080)); assertEquals(null, BuddyMind.tuck(-20, 180, 1080)); assertEquals(null, BuddyMind.tuck(500, 180, 1080)) }
}
