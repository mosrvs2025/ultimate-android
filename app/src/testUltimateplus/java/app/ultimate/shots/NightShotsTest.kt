package app.ultimate.shots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.ultimate.core.UltimateTheme
import app.ultimate.keeps.Keepsake
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Happening
import app.ultimate.orb.NightFacts
import app.ultimate.orb.NightScreen
import app.ultimate.orb.NightStep
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Goodnight, and him asleep. The day is made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h960dp-night-xxhdpi")
class NightShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    private val z = ZoneId.of("Europe/London"); private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 3, d, h, m).atZone(z).toInstant().toEpochMilli()
    private val day = NightFacts(at(3, 22, 10), z, true, listOf(Keepsake(at(3, 18), "Tacos on the roof with everyone")), Happening(1, "Dentist", at(4, 9), "09:00"), true, null, 34, false)
    private var set: LocalTime? = null; private var kept = ""; private var slept = false; private var rose = false
    private fun show(f: NightFacts, s: NightStep) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { NightScreen(f, s, true, true, BuddyLook.Dots, { kept = it }, { set = it }, {}, {}, { slept = true }, { rose = true }, {}) } }; compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500) }

    @Test fun readyForBed() { show(day, NightStep.Tidy); save("night-ready"); compose.onNodeWithText("08:00").performClick(); assertEquals(LocalTime.of(8, 0), set) }
    @Test fun withNothingKeptItAsks() { show(day.copy(kept = emptyList(), alarmAt = at(4, 7), battery = 90), NightStep.Tidy); compose.onNode(hasSetTextAction()).performTextReplacement("Snow!"); compose.mainClock.advanceTimeBy(500); save("night-asks"); compose.onNodeWithText("Keep it").performClick(); assertEquals("Snow!", kept) }
    @Test fun asleepShowsNothingOfYours() { show(day.copy(now = at(4, 2), alarmAt = at(4, 7), charging = true), NightStep.Asleep); save("night-asleep"); compose.onNodeWithText("Dentist", substring = true).assertDoesNotExist(); compose.onNodeWithText("Tacos", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Tap when you're up").performClick(); compose.mainClock.advanceTimeBy(300); compose.onNodeWithText("I'm up").assertIsDisplayed().performClick(); assertEquals(true, rose) }
    @Test fun morning() { show(day, NightStep.Morning); save("night-morning"); compose.onNodeWithText("Good morning!").assertIsDisplayed() }
}
