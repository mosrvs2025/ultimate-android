package app.ultimate.shots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.ultimate.core.UltimateTheme
import app.ultimate.health.*
import app.ultimate.journal.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** The seven centers in the journal, with made-up days. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-night-xhdpi", application = android.app.Application::class)
class InnerShotsTest {
    @get:Rule val compose = createComposeRule(); @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.systemDefault(); private fun at(d: Int, h: Int = 20) = LocalDateTime.of(2026, 12, d, h, 40).atZone(zone).toInstant().toEpochMilli(); private val now = at(28, 19); private fun date(d: Int) = LocalDate.of(2026, 12, d)
    private fun save(n: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun go(ms: Long) { compose.mainClock.advanceTimeBy(ms); Thread.sleep(120); compose.mainClock.advanceTimeBy(60) }
    private fun tap(m: SemanticsMatcher) { compose.onNode(m).performClick(); go(500) }

    private class Door(first: List<JournalEntry>) : InnerDoor { override val checks = MutableStateFlow(first); override val trouble = MutableStateFlow<String?>(null); override var locked = false; val zone: ZoneId = ZoneId.systemDefault()
        private fun put(e: JournalEntry) { checks.value = checks.value.filter { it.id != e.id } + e }
        override fun unlock() = Unit; override fun refresh() = Unit; override fun mood(p: JournalPage, zone: ZoneId) { Inner.check(p, zone)?.let(::put) ?: gone(p) }; override fun gone(p: JournalPage) { checks.value = checks.value.filter { it.id != Inner.idOf(p.id) } }
        override fun rate(day: LocalDate, c: ChakraCenter, level: Int) = put(YouJournalMath.chakraDirectEntry(day.toEpochDay(), c, level, Long.MAX_VALUE)); override fun breathed(mood: Int) = put(JournalEntry("b", LocalDate.of(2026, 12, 28).toEpochDay(), 1, CheckInMode.Journal, emotional = mood)) }
    private fun store(): JournalStore { val s = JournalStore(tmp.newFolder()) { now }; listOf(3 to 4, 4 to 2, 6 to 4, 9 to 4, 12 to 1, 13 to 2, 18 to 4, 20 to 5, 22 to 3, 24 to 5).forEach { (d, m) -> s.put(JournalPage(0, at(d), "Day $d\nSomething small happened." + if (m > 3) " #walks" else "", m)) }; return s }
    private fun checks() = listOf(1 to 3, 6 to 4, 8 to 5, 15 to 3, 20 to 5, 24 to 4, 27 to 5).map { (d, m) -> JournalEntry("c$d", date(d).toEpochDay(), at(d, 9), CheckInMode.FullCheckIn, mental = m, emotional = m, physical = 6 - m, spiritual = m, feeling = "Hopeful", practice = "Swim", note = if (d == 27) "Slept well" else null) }
    private fun show(s: JournalStore, d: Door, start: String? = null) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { JournalScreen(s, {}, null, now, live = false, door = d, start = start) } }; go(900); go(300) }

    @Test fun `one mood everywhere, and the seven lights`() { val s = store(); val d = Door(checks()); show(s, d); compose.onNodeWithText("14 stars").assertExists(); tap(hasContentDescription("Good")); assertEquals("the page's mood is a check-in", 4, d.checks.value.single { it.id.startsWith("page-") }.emotional)
        compose.onNodeWithText("Your seven centers").assertExists(); tap(hasContentDescription("Heart", substring = true)); tap(hasContentDescription("Heart 5 of 5", substring = true)); assertEquals(5, d.checks.value.last().chakraRatings[ChakraCenter.Heart]); save("inner-lights")
        assertEquals(5.0, app.ultimate.health.ChakraEngine.computeDay(d.checks.value, date(28).toEpochDay()).first { it.center == ChakraCenter.Heart }.level!!, 0.0); compose.onNode(hasText(Inner.question(ChakraCenter.Heart, date(28))) and hasClickAction()).performClick(); go(700); compose.onNodeWithText(Inner.question(ChakraCenter.Heart, date(28))).assertExists() }
    @Test fun `a page about a center, and its own lights`() { val s = store(); val d = Door(checks()); show(s, d, "center:throat"); val q = Inner.question(ChakraCenter.Throat, date(28)); compose.onNodeWithText(q).assertExists(); tap(hasText("Answer this")); compose.onNodeWithContentDescription("Your page").performTextInput("That I miss it."); go(800); tap(hasText("Centers")); tap(hasContentDescription("Throat 4 of 5", substring = true)); save("inner-page"); assertTrue(s.load().first().text.startsWith("## $q")); assertEquals(4, d.checks.value.last().chakraRatings[ChakraCenter.Throat]) }
    @Test fun `nothing is shown while You is locked`() { val d = Door(emptyList()).apply { locked = true }; show(store().also { it.put(JournalPage(0, now, "Today", 4)) }, d); compose.onNodeWithText("Your check-ins are locked. Unlock").assertExists() }
    @Test fun `breathing, on the way and at the top`() { var at by androidx.compose.runtime.mutableStateOf(103f); var mood = 0; compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { androidx.compose.runtime.key(at) { RiseScreen(at, {}, { mood = it }, {}) } } }; go(300); compose.onNodeWithText("Third eye").assertExists(); save("inner-rise"); at = Rise.LONG; go(300); compose.onNodeWithText("All seven").assertExists(); save("inner-done"); tap(hasContentDescription("Great")); assertEquals(5, mood); compose.onNodeWithText("Kept with today").assertExists() }
    @Test fun `the picture to share`() { val p = store().load(); val b = Poster.draw(p, Inner.days(p, checks(), zone), YearMonth.of(2026, 12), zone, android.graphics.Typeface.DEFAULT_BOLD, android.graphics.Typeface.DEFAULT); assertEquals(1080, b.width); System.getProperty("screenshots.dir")?.let(::File)?.let { d -> d.mkdirs(); d.resolve("inner-poster.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }
}
