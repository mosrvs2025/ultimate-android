package app.ultimate.drive

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.home.TodayDashboard
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Only the simulator. Never request a mic, camera, location or scan permission. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-420dpi")
class BlueprintScreensTest {
    @get:Rule val compose = createComposeRule()

    private fun output(name: String): String {
        val path = System.getProperty("screenshots.dir")
        assumeTrue(!path.isNullOrBlank())
        return File(File(checkNotNull(path)).apply { mkdirs() },name).absolutePath
    }

    @Test fun today() {
        val path = output("blueprint-today.png")
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        compose.setContent { MaterialTheme { TodayDashboard(app) } }
        compose.onNodeWithText("Record sound and sensors together").assertExists()
        compose.onRoot().captureRoboImage(path)
    }

    @Test fun capture() {
        val path = output("blueprint-capture.png")
        compose.setContent { MaterialTheme { BlueprintScreen {} } }
        compose.onNodeWithText("Record audio + signals").assertExists()
        compose.onRoot().captureRoboImage(path)
    }
}
