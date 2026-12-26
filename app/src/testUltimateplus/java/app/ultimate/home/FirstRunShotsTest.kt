package app.ultimate.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.ultimate.UltimateApp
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class FirstRunShotsTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun page(s: FirstRunState, missed: Boolean, name: String) {
        var next = 0; var not = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { FirstRunPage(s, missed, { next++ }, { not++ }, {}) } }
        compose.mainClock.advanceTimeBy(1_200)
        System.getProperty("screenshots.dir")?.let { d -> compose.onRoot().captureRoboImage(File(d, "$name.png").path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }
        compose.onNodeWithText(s.button).performClick(); assertEquals(1, next)
        if (s.next != null) { compose.onNodeWithText("Not now").performClick(); assertEquals(1, not) }
    }

    @Test fun hello() = page(FirstRunState(), false, "first-run-hello")
    @Test fun stillOff() = page(FirstRunState(), true, "first-run-still-off")
    @Test fun home() = page(FirstRunState(setOf(FirstStep.Alfie)), false, "first-run-home")
    @Test fun allSet() = page(FirstRunState(FirstStep.entries.toSet()), false, "first-run-all-set")
}
