package app.ultimate.shots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.home.UltimateRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The bottom bar with Home and the two chosen tools, and a chosen tool open as a tab. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w360dp-h780dp-notnight-xxhdpi")
class BottomBarShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private fun shot(name: String, open: String?) {
        assumeTrue(dir != null)
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        compose.setContent { UltimateTheme { UltimateRoot(app) } }
        open?.let { id -> compose.runOnIdle { app.shell.open(app.tools.first { it.id == id }) } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    @Test fun home() = shot("bar-home", null)
    @Test fun recorderTab() = shot("bar-recorder", "recorder")
}
