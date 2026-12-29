package app.ultimate.pitch

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.ultimate.UltimateApp
import app.ultimate.air.Beat
import app.ultimate.core.UltimateTheme
import app.ultimate.qr.Codes
import app.ultimate.qr.QrApp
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

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h840dp-night-xxhdpi")
class ToolShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { compose.waitForIdle(); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    @Test fun aStringALittleLow() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) { TunerFace(Notes.hz(45) * 0.99f, true, null) {} } } } }; compose.onNodeWithText("Too low. Tighten a little").assertIsDisplayed(); compose.onNodeWithText("Stop listening").assertIsDisplayed(); save("tuner") }
    @Test fun inTune() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) { TunerFace(Notes.hz(64), true, null) {} } } } }; compose.onNodeWithText("In tune").assertIsDisplayed(); save("tuner-in-tune") }
    @Test fun theBeat() { var b = Beat(96, 4); compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) { BeatFace(b, 1, true, 5, { b = it }, {}) {} } } } }; compose.onNodeWithContentDescription("One faster").performClick(); assertEquals(97, b.bpm); compose.onNodeWithText("3").performClick(); assertEquals(3, b.bar); save("metronome") }
    @Test fun aLinkBeforeItOpens() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { QrApp({}, first = Codes.read("https://parking.example@pay.test/lot/7")) } } }; compose.onNodeWithText("pay.test").assertIsDisplayed(); compose.onNodeWithText("Open it").assertIsDisplayed(); compose.onNodeWithText("See where it ends").assertIsDisplayed(); save("qr-read") }
    @Test fun makingOneForGuests() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { QrApp({}) } } }; compose.onNodeWithText("Make").performClick(); compose.onNodeWithText("Wi-Fi").performClick(); compose.onNodeWithText("Network name").performTextInput("Guest at Ada's"); compose.onNodeWithText("Password, or empty").performTextInput("short"); compose.waitForIdle(); compose.onNodeWithContentDescription("Your code").assertDoesNotExist()
        compose.onNodeWithText("Password, or empty").performTextInput("er than you think"); compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Your code").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Share").assertIsEnabled(); save("qr-make") }
}
