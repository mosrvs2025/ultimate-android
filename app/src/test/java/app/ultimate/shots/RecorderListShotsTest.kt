package app.ultimate.shots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.recorder.RecorderManager
import app.ultimate.recorder.RecordingBottomBar
import app.ultimate.recorder.RecordingList
import app.ultimate.recorder.rememberRecordingActions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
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
import kotlin.math.sin

/** The 2.51.0 recordings list with made-up recordings: rows, the ⋮ sheet and choosing several. Only with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class RecorderListShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    private fun seed() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val rows = listOf(
            Triple("Team stand-up", now - 2 * 3_600_000L, 754_000L), Triple("Voice note: groceries", now - 5 * 3_600_000L, 21_000L),
            Triple("Guitar idea in D", now - day - 3_600_000L, 132_000L), Triple("Interview with Sam", now - 3 * day, 2_710_000L),
            Triple("Lecture: signals", now - 40 * day, 3_300_000L),
        )
        val a = JSONArray()
        rows.forEachIndexed { i, (name, at, ms) ->
            a.put(JSONObject().put("id", "r$i").put("name", name).put("uri", "content://media/external/audio/media/${100 + i}").put("at", at).put("ms", ms)
                .put("bytes", ms * 8).put("peaks", JSONArray(List(120) { k -> (0.25 + 0.6 * sin(k / (3.0 + i)) * sin(k / 17.0)).let { kotlin.math.abs(it) } }))
                .put("marks", JSONArray(if (i == 0) listOf(60_000L, 120_000L) else emptyList())).put("fav", i == 2).put("tags", JSONArray(if (i == 3) listOf("work") else emptyList<String>())).put("preset", "Voice"))
        }
        File(app.filesDir, "recordings.json").writeText(a.toString())
        val m = RecorderManager(app)
        compose.setContent {
            UltimateTheme {
                Surface(Modifier.fillMaxSize()) {
                    val snack = remember { SnackbarHostState() }
                    val actions = rememberRecordingActions(m, snack)
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.padding(20.dp)) { RecordingList(m, actions) {} }
                        Box(Modifier.align(Alignment.BottomCenter)) { RecordingBottomBar(actions, m) }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun list() { assumeTrue(dir != null); seed(); save("recorder-list") }

    @Test fun moreSheet() {
        assumeTrue(dir != null); seed()
        compose.onAllNodesWithContentDescription("More for Team stand-up")[0].performClick()
        compose.waitForIdle(); save("recorder-sheet")
    }

    @Test fun choosingSeveral() {
        assumeTrue(dir != null); seed()
        compose.onNodeWithText("Team stand-up").performTouchInput { longClick() }
        compose.onNodeWithText("Guitar idea in D", substring = true).performClick()
        compose.waitForIdle(); save("recorder-choose")
    }
}
