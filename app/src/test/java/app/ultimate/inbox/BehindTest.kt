package app.ultimate.inbox

import androidx.test.core.app.ApplicationProvider
import app.ultimate.timeline.AboutMe
import app.ultimate.timeline.Deep
import app.ultimate.timeline.DeepFindings
import app.ultimate.timeline.Finding
import app.ultimate.timeline.Moment
import app.ultimate.timeline.Source
import app.ultimate.timeline.Theme
import app.ultimate.timeline.TimelineMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

/** Who and what is behind a count. Everybody here is made up. */
class BehindTest {
    private val utc = TimeZone.getTimeZone("UTC"); private val h = 3_600_000L; private val d0 = 20_000L * 24 * h
    private fun rec(at: Long, title: String, text: String = "", who: String? = null, fate: Fate = Fate.Waiting) = Rec("a.chat", "Chatter", at, title, text, who, null, fate)

    @Test fun saysWhoAndHowMany() {
        val all = List(30) { rec(d0 + 12 * h + it, "Crew", if (it % 3 == 0) "Ana: hi $it" else "Sam: yo $it", "Crew", if (it < 4) Fate.Tapped else Fate.Swiped) } +
            List(12) { rec(d0 + 9 * h + it, "Mom", "Mom: call me $it", "Mom") } + rec(d0 + 2 * h, "Tip of the day", "Try this")
        val b = BehindMath.of(all, utc)
        assertEquals(43, b.count); assertEquals(listOf("Crew" to 30, "Mom" to 12), b.bunches.map { it.name to it.count }); assertEquals("Mostly Crew (30) and Mom (12)", b.line)
        assertEquals("who writes in the group", listOf("Sam" to 20, "Ana" to 10), b.bunches[0].writers); assertTrue("one person isn't a group", b.bunches[1].writers.isEmpty())
        assertEquals(4, b.bunches[0].opened); assertEquals(1, b.singles); assertEquals(12, b.peak); assertEquals(1, b.night)
        assertEquals("newest first", "Sam: yo 29", b.bunches[0].latest[0].text)
    }

    @Test fun aNoticeWhoseNumberChangesIsOneThing() {
        val b = BehindMath.of(List(20) { rec(d0 + it * h, "${it + 2} new posts near you", "Open to see") }, utc)
        assertEquals(1, b.bunches.size); assertEquals("21 new posts near you", b.bunches[0].name); assertEquals("new posts near you", b.bunches[0].find); assertEquals("All 21 new posts near you", b.line)
        // Titled only with the app's own name: what it says tells them apart.
        val t = BehindMath.of(List(6) { rec(d0 + it, "Chatter", if (it < 4) "Someone followed you" else "Backup finished") }, utc)
        assertEquals(listOf("Someone followed you", "Backup finished"), t.bunches.map { it.name })
    }

    @Test fun neverMakesUpAPattern() {
        assertEquals("", BehindMath.of(emptyList(), utc).line); assertEquals("", BehindMath.of(List(2) { rec(d0 + it, "A") }, utc).line)
        val b = BehindMath.of("abcdefghijklmnopqrstuvwxyz".map { rec(d0 + (it - 'a') * h, "Story $it") }, utc)
        assertTrue(b.bunches.isEmpty()); assertEquals(26, b.singles); assertEquals("All different, nothing repeats", b.line); assertNull(b.peak)
        // A web address or a time at the start of a line is not a person.
        assertTrue(BehindMath.of(List(9) { rec(d0 + it, "Crew", "https://example.com/$it", "Crew") }, utc).bunches[0].writers.isEmpty())
    }

    @Test fun insightsSayIt() {
        val r = NotifyMath.report(List(40) { rec(d0 + it * h, "Crew", "x$it", "Crew", Fate.Swiped) }, d0 + 48 * h, utc)
        assertEquals("All Crew", r.apps[0].behind); assertTrue(r.sentences.any { it == "Chatter sent 40 and you opened 0, so it is mostly noise. All Crew." })
        val burst = NotifyMath.report(List(9) { rec(d0 + it * 1000L, "Mom", "x$it", "Mom") }, d0 + h, utc); assertEquals("All Mom", burst.storms[0].behind)
    }

    @Test fun findingsNameNamesButWhatYouShareDoesNot() {
        val m = List(120) { Moment(Source.Notification, d0 + it * h, "Priya Example", "hello $it", "Chatter", "a.chat") } + List(100) { Moment(Source.Notification, d0 + it * h + 1, "Your battery is full", "", "Power", "a.power") }
        assertEquals("All Priya Example", TimelineMath.behind(m.filter { it.app == "Chatter" }, utc)); assertNull(TimelineMath.behind(m.map { it.copy(title = "") }, utc))
        val deep = DeepFindings.find(m, emptyList(), emptyList(), d0 + 130 * h, zone = utc); val back = deep.map { it.finding }.first { it.text.startsWith("One Chatter notification") }
        assertEquals("It says “Priya Example”", back.behind)
        val report = AboutMe.build(m, emptyList(), emptyList(), d0 + 130 * h, 30, utc, deep + Deep(Theme.Attention, Finding("A finding", behind = "Priya Example")))
        assertTrue(report.contains("Chatter")); assertFalse("no one else's name in what is made to be shared", report.contains("Priya"))
    }
}

/** The same from the notifications kept on the phone. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class BehindLogTest {
    @Test fun readsOneAppAndFindsAChatByItsName() {
        val log = NotificationLog(ApplicationProvider.getApplicationContext())
        repeat(5) { log.add("a.chat", "Chatter", 1000L + it, "Sam", "hi $it", "Crew", "k$it", "msg", "Crew") }; log.add("a.mail", "Mail", 2000, "Receipt", "Thanks", null, "m")
        assertEquals(5, log.of("a.chat", 0).size); assertEquals(1004L, log.of("a.chat", 0)[0].at); assertEquals(2, log.of("a.chat", 1003).size)
        assertEquals("All Crew", BehindMath.of(log.of("a.chat", 0)).line)
        assertEquals("the chat's name finds its messages", 5, log.search("Crew", "a.chat", false).size); log.close()
    }
}
