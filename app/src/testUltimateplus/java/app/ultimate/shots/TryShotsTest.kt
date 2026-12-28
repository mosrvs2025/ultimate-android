package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.ultimate.core.UltimateTheme
import app.ultimate.home.TryCard
import app.ultimate.orb.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page's side of trying things together. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-night-xhdpi", application = android.app.Application::class)
class TryShotsTest {
    @get:Rule val compose = createComposeRule()
    private val tools = Tries.all.map { it.tool }.toSet(); private var s by mutableStateOf(TryState()); private var sent = 0
    private fun save(n: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun show() { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Column(Modifier.fillMaxWidth().background(Color(0xFF0B1020)).padding(16.dp)) {
        TryCard(s, tools, Color(0xFF7DE8D8), { s = Tries.start(s, it.id) }, { s = Tries.later(s, it.id) }, { id, v -> s = Tries.answer(s, id, v, "3.78.0", 5) }, { id, n -> s = Tries.note(s, id, n) }, { sent++ }) } } }; compose.mainClock.advanceTimeBy(500) }
    private fun tap(t: String) { compose.onNodeWithText(t).performClick(); compose.mainClock.advanceTimeBy(800) }

    @Test fun `from the first one to how it went`() {
        show(); save("try-start"); tap("Take me there"); assertEquals("talk", s.now); compose.onNodeWithText("Did he keep up with you?").assertExists(); save("try-going")
        tap("Yes"); assertEquals(Verdict.Works, s.answers["talk"]!!.verdict); compose.onNodeWithText("Look at things with him").assertExists(); compose.onNodeWithText("You need: his brain, downloaded").assertExists()
        tap("Later"); compose.onNodeWithText("Count my runs").assertExists(); tap("Send how it went"); assertEquals(1, sent)
    }

    @Test fun `what went wrong is asked once`() {
        s = Tries.answer(Tries.start(TryState(), "whisper"), "whisper", Verdict.No, "3.78.0", 5); show(); save("try-wrong")
        tap("Skip"); compose.onNodeWithText("Just keep talking").assertExists()
    }

    @Test fun `all tried`() {
        Tries.all.forEachIndexed { i, t -> s = Tries.answer(s, t.id, if (i == 2) Verdict.Partly else if (i == 9) Verdict.No else Verdict.Works, "3.78.0", i.toLong()) }; s = Tries.note(Tries.note(s, "whisper", "Only up to two meters"), "feel", "Buzzed late")
        show(); compose.onNodeWithText("You've tried them all. Send me how it went?").assertExists(); tap("11 of 11 tried"); save("try-done")
    }
}
