package app.ultimate.shots

import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.AppLook
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Alive look as the app really shows it: the main window, with tools opened in it. Skipped unless asked for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AliveShotsTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun only() = assumeTrue(System.getProperty("screenshots.dir") != null)

    private fun shot(name: String) = rule.onRoot().captureRoboImage(File(System.getProperty("screenshots.dir")!!, "alive_$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record))

    private fun main(block: (UltimateApp) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { rule.waitForIdle(); if (rule.onAllNodesWithText("Got it").fetchSemanticsNodes().isNotEmpty()) { rule.onNodeWithText("Got it").performClick(); rule.waitForIdle() }; block(app) }
    }

    @Test fun home() = main { rule.mainClock.advanceTimeBy(2_000); shot("home"); rule.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.8f), Offset(centerX, height * 0.3f), 300) }; rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle(); shot("home-down") }

    private fun tool(id: String) = main { app -> app.shell.open(app.tools.first { it.id == id }); rule.waitForIdle(); shot(id) }
    @Test fun opening() = main { app ->
        rule.mainClock.autoAdvance = false
        rule.onRoot().performTouchInput { down(Offset(width * 0.3f, height * 0.6f)); up() }
        app.shell.open(app.tools.first { it.id == "sound-meter" }); rule.mainClock.advanceTimeBy(150); shot("opening"); rule.mainClock.autoAdvance = true
    }
    @Test fun squeeze() = tool("squeeze")
    @Test fun storage() = tool("storage")
    @Test fun settings() = main { app -> app.shell.showAbout(); rule.waitForIdle(); shot("settings") }
    @Test fun recorder() = tool("recorder")
    @Test fun network() = tool("network")
    @Test fun checkup() = tool("checkup")
    @Test fun photos() = tool("photos")
    @Test fun rules() = tool("rules")
    @Test fun soundMeter() = tool("sound-meter")
    @Test fun phoneLook() { AppLook.set(ApplicationProvider.getApplicationContext(), AppLook.Phone); try { main { shot("phone_look") } } finally { AppLook.set(ApplicationProvider.getApplicationContext(), AppLook.Alive) } }
}
