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
            say = Clue("high", "Steps yesterday: 16,400 steps, more than on 28 of the 28 days before.", listOf(NoteKind.Body), 2f)),
        Page(today.minusDays(2), listOf(Note(NoteKind.Body, "Sleep: 7 h 20 min"), Note(NoteKind.Making, "12 photos or videos"))))
    private fun show(all: List<Page>, on: Boolean = true) { compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { DiaryPage(all, on, false, null, null, null, today, {}, { now++ }, { saved += it }, { gone += it }, {}, {}) } } } }
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }

    @Test fun aPageShowsWhatItIsFrom() {
        show(pages); compose.onNodeWithText("Yesterday").performClick(); compose.onNodeWithText("What this is from:").assertIsDisplayed(); compose.onNodeWithText("Health: Steps: 16,400 steps").assertIsDisplayed(); save("diary")
        compose.onNodeWithText("Throw away").performClick(); assertEquals(0, gone.size); compose.onNodeWithText("Tap again to throw it away").performClick(); assertEquals(pages[0], gone.single())
    }
    @Test fun youCanRewriteIt() { show(pages); compose.onNodeWithText("Yesterday").performClick(); compose.onNodeWithText("Rewrite").performClick(); compose.onNodeWithText("Save").performClick(); assertEquals(true, saved.single().mine) }
    @Test fun beforeTheFirstNight() { show(emptyList()); compose.onNodeWithText("Write yesterday now").performClick(); assertEquals(1, now); save("diary-empty") }
    @Test fun itIsKeptWhole() { assertEquals(pages, DiaryStore.read(DiaryStore.text(pages))) }
}
