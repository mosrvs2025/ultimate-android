package app.ultimate.drive

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Drive page as it opens, parked and not recording. A rendering, not a photo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-xxhdpi")
class DrivePageShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) = System.getProperty("screenshots.dir")?.let { compose.onRoot().captureRoboImage(File(File(it).apply { mkdirs() }, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }

    /** Keep a Blueprint is switched on where you read about it, not two screens away. */
    @Test fun keepABlueprintIsRightThere() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        BlueprintFeed.enable(app, false)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { DriveTool(app).Screen({}, ToolLaunch()) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Record").assertIsDisplayed(); save("drive_page")
        // By hand: scrolling to a node waits for a still screen, and this clock never lets one come.
        repeat(2) { compose.onRoot().performTouchInput { swipe(Offset(centerX, 700 * density), Offset(centerX, 200 * density), 400) }; compose.mainClock.advanceTimeBy(1_500) }
        compose.mainClock.advanceTimeBy(500); save("drive_page_blueprint")
        compose.onNodeWithText("Keep a Blueprint").performClick(); compose.mainClock.advanceTimeBy(500)
        assertTrue(BlueprintFeed.enabled(app)); BlueprintFeed.enable(app, false); assertFalse(BlueprintFeed.enabled(app))
    }
}
