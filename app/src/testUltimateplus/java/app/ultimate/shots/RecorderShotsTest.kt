package app.ultimate.shots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.recorder.RecorderManager
import app.ultimate.recorder.RecordingView
import app.ultimate.speech.Line
import app.ultimate.speech.TranscriptDoc
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** One recording with bookmarks, tags and a made-up transcript with two labelled speakers. Synthetic data only; a rendering, not a photo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w360dp-h1500dp-notnight-xxhdpi")
class RecorderShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    @Test fun recordingView() {
        assumeTrue(dir != null)
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val peaks = JSONArray(List(400) { i -> (0.2 + 0.6 * kotlin.math.abs(kotlin.math.sin(i / 9.0))) })
        File(app.filesDir, "recordings.json").writeText(JSONArray().put(JSONObject().put("id", "r1").put("name", "Team call").put("uri", "content://none/1").put("at", 1L).put("ms", 1_860_000L)
            .put("bytes", 1L).put("peaks", peaks).put("marks", JSONArray(listOf(240_000L, 1_200_000L))).put("fav", true).put("tags", JSONArray(listOf("work", "planning")))).toString())
        val lines = listOf(
            Line(0, 6_000, "Okay, shall we start with the timeline?", 0, 0.92f), Line(6_000, 14_000, "Yes. The first draft is due on Friday.", 1, 0.88f),
            Line(14_000, 21_000, "Can we move the review to Monday instead?", 0, 0.41f), Line(21_000, 30_000, "That works if the designs are in by Thursday.", 1, edited = true),
            Line(30_000, 36_000, "Agreed, I'll send a note today.", null),
        )
        runBlocking { app.transcripts.save(TranscriptDoc("content://none/1", lines, listOf("Alex", "Sam"), "Android on-device recogniser", durationMs = 1_860_000, coveredMs = 1_860_000)) }
        val m = RecorderManager(app)
        compose.setContent { UltimateTheme { RecordingView(m, "r1") {} } }
        compose.waitForIdle()
        compose.onNodeWithText("Find who said what").assertExists()
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("recorder-view.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }
}
