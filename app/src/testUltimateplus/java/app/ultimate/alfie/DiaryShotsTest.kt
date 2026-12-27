package app.ultimate.alfie

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.asImageBitmap
import app.ultimate.core.UltimateTheme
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h832dp-night-xxhdpi")
class DiaryShotsTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 3, 21); private val saved = ArrayList<Page>(); private val gone = ArrayList<Page>(); private var now = 0
    private val pages = listOf(
        Page(today.minusDays(1), listOf(Note(NoteKind.Body, "Steps: 16,400 steps"), Note(NoteKind.Plans, "Lunch with Kim was on the calendar at 12:30 PM"), Note(NoteKind.Music, "played Blue Train by John Coltrane")), "You covered 16,400 steps, with lunch with Kim at 12:30 PM in between. Blue Train by John Coltrane was playing.",
            say = Clue("high", "Steps: 16,400 steps, more than on any of the 28 days before.", listOf(NoteKind.Body), 2f)),
        Page(today.minusDays(2), listOf(Note(NoteKind.Body, "Sleep: 7 h 20 min"), Note(NoteKind.Making, "12 photos or videos"))))
    private val lost = ArrayList<Week>(); private val week = Week(today.minusDays(7), listOf(Note(NoteKind.Body, "Steps: 8,200 steps a day, 12% more than the week before")), "You averaged 8,200 steps a day, 12% more than the week before.")
    private fun show(all: List<Page>, on: Boolean = true, weeks: List<Week> = emptyList(), asked: LocalDate? = null) { compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { DiaryPage(all, on, false, null, null, null, today, weeks, asked, { List(6) { i -> android.graphics.Bitmap.createBitmap(90, 90, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.HSVToColor(floatArrayOf(i * 50f, 0.4f, 0.7f))) }.asImageBitmap() } }, {}, { now++ }, { saved += it }, { gone += it }, { lost += it }, {}, {}) } } } }
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }

    @Test fun aPageShowsWhatItIsFrom() {
        show(pages); compose.onNodeWithText("Yesterday").performClick(); compose.onNodeWithText("What this is from:").assertIsDisplayed(); compose.onNodeWithText("Played Blue Train by John Coltrane").assertIsDisplayed(); save("diary")
        compose.onNodeWithText("Throw away").performClick(); assertEquals(0, gone.size); compose.onNodeWithText("Tap again to throw it away").performClick(); assertEquals(pages[0], gone.single())
    }
    @Test fun youCanRewriteIt() { show(pages); compose.onNodeWithText("Yesterday").performClick(); compose.onNodeWithText("Rewrite").performClick(); compose.onNodeWithText("Save").performClick(); assertEquals(true, saved.single().mine) }
    @Test fun heAsksWhy() {
        show(pages, weeks = listOf(week.copy(end = today.minusDays(2)))); compose.waitForIdle(); save("diary-week"); compose.onNodeWithText("Do you know why?").performTextInput("a hike with Kim"); compose.onNodeWithText("Save").performClick(); assertEquals("a hike with Kim", saved.single().why)
        compose.onNodeWithText(week.words).performClick(); compose.onNodeWithText("Throw away").performScrollTo().performClick(); compose.onNodeWithText("Tap again to throw it away").performScrollTo().performClick(); assertEquals(1, lost.size)
    }
    @Test fun heDoesntAskTwiceInARow() { show(pages, asked = today.minusDays(2)); compose.onNodeWithText("Do you know why?").assertDoesNotExist() }
    @Test fun beforeTheFirstNight() { show(emptyList()); compose.onNodeWithText("Write yesterday now").performClick(); assertEquals(1, now); save("diary-empty") }
    @Test fun itIsKeptWhole() { val l = pages + pages[0].copy(day = today.minusDays(3), why = "a hike"); assertEquals(l, DiaryStore.read(DiaryStore.text(l))); assertEquals(listOf(week), DiaryStore.readWeeks(DiaryStore.weeksText(listOf(week)))) }
}
