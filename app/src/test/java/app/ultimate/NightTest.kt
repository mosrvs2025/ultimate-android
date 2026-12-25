package app.ultimate

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultimate.keeps.Keepsake
import app.ultimate.orb.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NightTest {
    private val z = ZoneId.of("Europe/London"); private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 3, d, h, m).atZone(z).toInstant().toEpochMilli()
    private fun f(now: Long = at(3, 22), first: Long? = null, alarm: Long? = null, battery: Int? = 80, charging: Boolean = false, kept: List<Keepsake> = emptyList(), calendar: Boolean = true) =
        NightFacts(now, z, true, kept, first?.let { Happening(1, "Dentist", it, "09:00") }, calendar, alarm, battery, charging)
    private fun kept(at: Long, note: String = "", place: String = "") = Keepsake(at, note, place)

    @Test fun `after midnight it is still the day before`() { assertEquals(NightTalk.dayStart(at(3, 22), z), NightTalk.dayStart(at(4, 1), z)); assertEquals(4, NightTalk.morning(at(3, 22), z).dayOfMonth); assertEquals(4, NightTalk.morning(at(4, 1), z).dayOfMonth) }
    @Test fun `the best bit is one you kept today, words first`() {
        val said = kept(at(3, 12), "Tacos on the roof"); assertEquals(said, NightTalk.best(f(kept = listOf(kept(at(3, 20)), said, kept(at(2, 12), "Yesterday")))))
        assertNull(NightTalk.best(f(kept = listOf(kept(at(2, 12), "Yesterday"))))); assertEquals("The moment you kept at the lake", NightTalk.bestLine(kept(1, place = "the lake")))
    }
    @Test fun `it says what it can't know`() { assertTrue(NightTalk.first(f(calendar = false)).contains("can't see")); assertTrue(NightTalk.first(f()).startsWith("Nothing")); assertEquals("Dentist at 09:00", NightTalk.first(f(first = at(4, 9)))) }
    @Test fun `alarms are offered around the first thing, and never in the past`() {
        assertEquals(listOf(LocalTime.of(7, 30), LocalTime.of(8, 0), LocalTime.of(8, 30)), NightTalk.offers(f(first = at(4, 9)))); assertEquals(listOf(LocalTime.of(6, 30), LocalTime.of(7, 0), LocalTime.of(8, 0)), NightTalk.offers(f()))
        assertEquals(listOf(LocalTime.of(6, 30), LocalTime.of(7, 0), LocalTime.of(8, 0)), NightTalk.offers(f(now = at(4, 4))))
        assertEquals(listOf(LocalTime.of(5, 30)), NightTalk.offers(f(now = at(4, 3), first = at(4, 6))).filter { it > LocalTime.of(5, 15) })
    }
    @Test fun `an alarm days away is not for the morning, and a late one is pointed out`() { assertNull(NightTalk.alarm(f(alarm = at(5, 7)))); assertEquals(at(4, 7), NightTalk.alarm(f(alarm = at(4, 7)))); assertTrue(NightTalk.late(f(first = at(4, 9), alarm = at(4, 10)))); assertFalse(NightTalk.late(f(first = at(4, 9), alarm = at(4, 7)))) }
    @Test fun `quiet always has an end`() { assertEquals(at(4, 7), NightTalk.until(f(alarm = at(4, 7)))); assertEquals(at(4, 8), NightTalk.until(f())); for (h in 0..23) { val n = at(3, h); assertTrue(NightTalk.until(f(now = n)) - n in 60_000L..14 * 3_600_000L) } }
    @Test fun `the battery is only mentioned when it matters`() { assertNull(NightTalk.battery(f(battery = 41))); assertNull(NightTalk.battery(f(battery = 9, charging = true))); assertTrue(NightTalk.battery(f(battery = 9))!!.contains("might not ring")); assertNull(NightTalk.battery(f(battery = null))) }

    private val c get() = ApplicationProvider.getApplicationContext<Context>(); private val nm get() = c.getSystemService(NotificationManager::class.java)
    @Test fun `quiet ends by itself, and quiet you set is left alone`() {
        val now = System.currentTimeMillis(); assertFalse(NightQuiet.begin(c, now + 3_600_000)); assertEquals(0L, NightQuiet.until(c))
        shadowOf(nm).setNotificationPolicyAccessGranted(true); nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertTrue(NightQuiet.begin(c, now + 3_600_000)); assertTrue(nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL)
        NightQuiet.check(c, now + 60_000); assertTrue(nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL)
        NightQuiet.check(c, now + 3_600_001); assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, nm.currentInterruptionFilter); assertEquals(0L, NightQuiet.until(c))
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE); assertTrue(NightQuiet.begin(c, now + 3_600_000)); NightQuiet.end(c); assertEquals(NotificationManager.INTERRUPTION_FILTER_NONE, nm.currentInterruptionFilter)
    }
    @Test fun `he asks about bed only late, on the charger, once`() {
        val d = DayFacts(at(3, 21, 30), "2026-03-03", 21, charging = true); val t = Thoughts.pick(d, ThoughtMemory(), Chatty.Some)!!; assertEquals("night:2026-03-03", t.key); assertNull(Thoughts.pick(d.copy(charging = false), ThoughtMemory(), Chatty.Some))
        assertNull(Thoughts.pick(d.copy(now = d.now + 6_000_000), ThoughtMemory().said(t, d), Chatty.Some)); assertNull(Thoughts.pick(d, ThoughtMemory(), Chatty.Quiet))
    }
}
