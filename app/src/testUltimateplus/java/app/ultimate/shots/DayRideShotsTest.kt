package app.ultimate.shots

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.ClockLayout
import app.ultimate.launcher.DockRank
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LiveLine
import app.ultimate.launcher.MusicCard
import app.ultimate.launcher.SettingsTags
import app.ultimate.launcher.DayFacts
import app.ultimate.launcher.HomeHint
import app.ultimate.launcher.SideFacts
import app.ultimate.inbox.Rec
import app.ultimate.footprint.Played
import app.ultimate.schedule.CalEvent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The clock slid through a made-up day by a finger. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class DayRideShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val apps = listOf("YouTube", "Chrome", "Messages", "Spotify", "Maps", "Discord", "Camera", "Gmail", "Notes", "Gallery", "Phone", "Clock").map { HomeApp("demo." + it.lowercase(), it) }

    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    private fun settle(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }

    private fun home(day: DayFacts?, facts: SideFacts = SideFacts(note = "Pick up the parcel", calendar = true, next = "Dentist" to "3:30 pm", battery = 82, torch = false, drive = "12 mi" to "Last drive, 24 min"), dark: Boolean = false): LauncherRepo {
        assumeTrue(dir != null)
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("dockLog", DockRank.encodeLog(apps.drop(5).flatMap { a -> List(4) { a.pkg to now - it * 5_400_000L } }.sortedBy { it.second }))
            .putString("dockPinned", "demo.maps,demo.camera").putBoolean("dockOpen", true).commit()
        val repo = LauncherRepo(ctx)
        repo.sideFixed = facts; repo.dayFixed = day; repo.darkFixed = dark
        repo.seed(apps, apps.take(4).map { it.pkg }); repo.usageForTests = false
        repo.update { it.copy(clockLayout = ClockLayout.Digital) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        repeat(4) { settle(500); Thread.sleep(120) }
        return repo
    }
    private val zone = java.time.ZoneId.systemDefault()
    private val date = java.time.LocalDate.of(2026, 12, 23)
    private fun at(h: Int, m: Int = 0, d: Long = 0) = date.plusDays(d).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val day get() = DayFacts(at(15), zone, events = listOf(CalEvent(1, "Dinner with friends", at(18, 30), at(20), false, 1, "Mine", location = "12 Elm St")), alarm = at(6, 45, 1),
        played = listOf(Played("demo.youtube", "Quiet fans", "Workshop Weekly", at(9), 1_500_000)), notices = listOf(Rec("demo.messages", "Messages", at(9, 10), "Sam", "hi"), Rec("demo.messages", "Messages", at(9, 15), "Ana", "hi")), labels = mapOf("demo.youtube" to "YouTube"))
    private fun dial() = compose.onNode(hasContentDescription("Dial, on", substring = true))
    private val root get() = compose.onRoot()
    /** Slides from the clock by [dx] px in small steps, and stays down. */
    private fun slide(dx: Float, y: Float = 260f) {
        root.performTouchInput { down(Offset(220f, y)) }
        repeat(20) { root.performTouchInput { moveBy(Offset(dx / 20, 0f)) }; compose.waitForIdle(); compose.mainClock.advanceTimeByFrame(); if (it < 4) Thread.sleep(40) }
        settle(700)
    }
    private fun lift() = root.performTouchInput { up() }

    @Test fun slidingShowsTheEveningAndComesBack() {
        val repo = home(day)
        compose.onNodeWithText(HomeHint.Slide.says).assertIsDisplayed(); save("day-hint")
        slide(262f); save("day-evening")
        compose.onNodeWithText("Dinner with friends").assertIsDisplayed(); compose.onNodeWithText("In 3 h 30 min").assertIsDisplayed(); compose.onNodeWithText("6:30").assertExists()
        dial().assertDoesNotExist(); compose.onNodeWithText(HomeHint.Slide.says).assertDoesNotExist()
        // Let go: it waits long enough to be tapped, then home is back by itself.
        lift(); settle(3_000); compose.onNodeWithText("Dinner with friends").assertIsDisplayed()
        repeat(3) { settle(1_500) }; compose.onNodeWithText("Dinner with friends").assertDoesNotExist(); dial().assertIsDisplayed()
        assertTrue(HomeHint.Slide in repo.hints.memory.value.done); assertEquals("nothing opened the list of apps or the month", null, repo.dialAt)
        compose.onNodeWithContentDescription("Next month").assertDoesNotExist()
    }

    @Test fun slidingBackShowsTheMorning() {
        home(day); slide(-121f); lift(); settle(300); save("day-morning")
        compose.onNodeWithText("Quiet fans").assertIsDisplayed(); compose.onNodeWithText("Messages, 2 notifications").assertIsDisplayed()
        compose.onNodeWithText("Back to now").performClick(); repeat(3) { settle() }
        compose.onNodeWithText("Quiet fans").assertDoesNotExist(); dial().assertIsDisplayed()
    }

    @Test fun fromAnEmptyHourOneTapGoesToTheNextThing() {
        home(day); slide(168f); lift(); settle(300); compose.onNodeWithText("Next after that").assertIsDisplayed(); save("day-next")
        compose.onNodeWithText("Dinner with friends").performClick(); settle(900); compose.onNodeWithText("In 3 h 30 min").assertIsDisplayed(); compose.onNodeWithText("Next after that").assertDoesNotExist()
    }

    @Test fun aTapStillOpensTheMonthAndClosesTheSlide() {
        home(day); slide(262f); lift(); settle(300)
        root.performTouchInput { click(Offset(220f, 260f)) }; repeat(3) { settle() }
        compose.onNodeWithText("Dinner with friends").assertDoesNotExist(); compose.onNodeWithContentDescription("Next month").assertDoesNotExist()
        root.performTouchInput { click(Offset(220f, 260f)) }; settle(); compose.onNodeWithContentDescription("Next month").assertIsDisplayed()
    }

    @Test fun withoutTheCalendarItSaysSo() {
        home(day.copy(events = null, alarm = null)); slide(262f); compose.onNodeWithText("Your calendar isn't shown yet. Tap the clock to add it.").assertIsDisplayed(); lift()
    }

    @Test fun aSwipeUpOnTheClockIsNotASlide() {
        home(day); root.performTouchInput { down(Offset(220f, 260f)) }; repeat(6) { root.performTouchInput { moveBy(Offset(3f, 14f)) }; compose.mainClock.advanceTimeByFrame() }; lift(); settle()
        compose.onNodeWithText("Dinner with friends").assertDoesNotExist(); compose.onNodeWithText("Back to now").assertDoesNotExist()
    }

    private val weeks get() = day.copy(battery = listOf(app.ultimate.tune.BatterySample(at(15), 70, false), app.ultimate.tune.BatterySample(at(13, 0, -4), 64, false)), drain = 8f, places = listOf(app.ultimate.launcher.UsualPlace("Home", List(24) { if (it in 17..23) 9 else 0 })),
        keeps = listOf(app.ultimate.keeps.Keepsake(at(12, 40, -4), "First snow", "the park")), notices = listOf(Rec("demo.messages", "Messages", at(13, 40), "Ana", "Are you coming tonight?"), Rec("demo.messages", "Messages", at(13, 10, -4), "Ana", "Look outside! It's snowing"), Rec("demo.messages", "Messages", at(19, 0, -11), "Ana", "Tickets booked")))

    @Test fun pullingDownGoesBackDays() {
        val repo = home(weeks); slide(-75f); repeat(12) { root.performTouchInput { moveBy(Offset(0f, 33f)) }; compose.mainClock.advanceTimeByFrame() }; settle(700); save("day-dig")
        compose.onNodeWithText("1:10 pm \u00b7 Ana").assertIsDisplayed(); compose.onNodeWithText("64% battery").assertIsDisplayed(); assertTrue(HomeHint.Dig in repo.hints.memory.value.done); lift(); compose.onNodeWithText("Back to now").performClick(); repeat(3) { settle() }; compose.onNodeWithText("64% battery").assertDoesNotExist()
    }
    @Test fun aheadSaysTheBatteryAndWhere() { home(weeks); slide(262f); save("day-ahead"); compose.onNodeWithText("battery left \u00b7 usually at Home", substring = true).assertIsDisplayed(); lift() }
    @Test fun aPulledLineIsFollowed() {
        home(weeks); slide(-75f); lift(); settle(300); val line = compose.onNodeWithText("Messages"); line.assertIsDisplayed()
        line.performTouchInput { down(center) }; repeat(10) { line.performTouchInput { moveBy(Offset(-40f, 0f)) }; compose.mainClock.advanceTimeByFrame() }; line.performTouchInput { up() }; repeat(2) { settle(700) }; save("day-thread")
        compose.onNodeWithText("Ana, Messages").assertIsDisplayed(); compose.onNodeWithText("Look outside! It's snowing").assertIsDisplayed(); compose.onNodeWithText("2 of 3", substring = true).assertIsDisplayed()
    }
    @Test fun anAppHasItsWeek() {
        val now = at(15); val r = java.util.Random(4); val week = app.ultimate.launcher.AppWeekMath.build(now, zone, (0..60).map { at(8 + r.nextInt(14), r.nextInt(60), -r.nextInt(7).toLong()) to listOf("Ana", "Sam", "Work")[r.nextInt(3)] }.filter { it.first < now }, (0..30).map { val a = at(8 + r.nextInt(14), r.nextInt(60), -r.nextInt(7).toLong()); a..a + r.nextInt(40) * 60_000L }.filter { it.last < now })
        compose.setContent { UltimateTheme { androidx.compose.material3.Surface { app.ultimate.launcher.AppWeekStrip(week, zone, true) } } }; compose.waitForIdle()
        compose.onNodeWithText("Its week").assertIsDisplayed(); root.performTouchInput { down(Offset(width * 0.3f, height * 0.7f)); moveBy(Offset(60f, 0f)); moveBy(Offset(60f, 0f)); up() }; compose.waitForIdle(); compose.onNodeWithText("Its week").assertDoesNotExist(); if (dir != null) save("app-week")
    }
    @Test fun lightsOffHomeIsANightSky() {
        home(null, dark = true); compose.mainClock.advanceTimeBy(100)
        root.performTouchInput { down(Offset(width * 0.6f, height * 0.62f)) }; repeat(150) { root.performTouchInput { moveBy(Offset(if (it % 2 == 0) 6f else -6f, if (it < 20) 3f else 0f)) }; compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }; save("night-home"); lift(); settle()
    }
}
