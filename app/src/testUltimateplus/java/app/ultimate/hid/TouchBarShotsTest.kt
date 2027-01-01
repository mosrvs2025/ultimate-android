package app.ultimate.hid

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w840dp-h384dp-land-night-xhdpi")
class TouchBarShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { compose.waitForIdle(); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }

    @Test fun aKeyOnTheBarIsSent() { var sent: TouchBar.Press? = null
        compose.setContent { UltimateTheme { TouchBarFace("DESKTOP", 1, {}, emptyList(), {}, { sent = it }, {}, {}) } }; save("touch-bar")
        compose.onNodeWithText("Desktop").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick); assertEquals(TouchBar.Press("Desktop", HidReports.META, 0x07), sent) }

    @Test fun yoursAreKeptWithARoomForOneMore() { compose.setContent { UltimateTheme { TouchBarFace(null, TouchBar.layouts.size, {}, listOf(TouchBar.Press("My snip", HidReports.META or HidReports.SHIFT, 0x16)), {}, {}, {}, {}) } }; save("touch-bar-mine")
        compose.onNodeWithText("My snip").assertIsDisplayed(); compose.onNodeWithText("+ Add").assertIsDisplayed(); compose.onNodeWithText("Not connected").assertIsDisplayed() }
}
