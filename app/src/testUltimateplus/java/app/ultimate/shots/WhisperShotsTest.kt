package app.ultimate.shots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.whisper.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Whisper's page with made-up devices, messages and sounds. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h1500dp-night-xxhdpi")
class WhisperShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun bird(id: String, name: String, loud: Float) = WhisperEngine.Bird(id, name, Birdcall.of(id, name), 0, loud)
    private val sky = List(WhisperEngine.LINES) { t -> FloatArray(WhisperEngine.STEPS) { k -> if (t in 18..44 && k in 36..69 && (k * 7 + t / 2 * 5) % 11 == 0) 0.8f else if (k == 21) 0.45f else 0.1f } }
    private val on = WhisperEngine.State(on = true, linked = true, birds = listOf(bird("a1", "Z Flip", -52f), bird("b2", "S23 Ultra", -66f), bird("c3", "S10", -80f)), sky = sky, hum = Hum(listOf(15_734.0, 11_200.0), listOf(30.0, 14.0)), named = mapOf("Desk charger" to listOf(Hum(listOf(8_120.0), listOf(20.0)))),
        said = listOf(WhisperEngine.Said("Z Flip", "Come upstairs", 0), WhisperEngine.Said(null, "Two minutes", 0, mine = true)))
    private fun page(st: WhisperEngine.State, allowed: Boolean = true, act: WhisperDo = WhisperDo()) = compose.setContent { UltimateTheme { WhisperPage(st, allowed, false, act) } }

    @Test fun theyAreHere() { page(on); compose.onNodeWithText("3 of your devices are here").assertIsDisplayed(); save("whisper-here") }
    @Test fun nobodyYet() { page(WhisperEngine.State(on = true, linked = true)); compose.onNodeWithText("Who's nearby?").assertIsDisplayed(); save("whisper-start") }
    @Test fun withoutTheMicrophone() { page(WhisperEngine.State(), allowed = false); compose.onNodeWithText("Allow the microphone").assertIsDisplayed(); save("whisper-allow") }
    /** An answer is over, and the one who gave it hears again, before the next one starts. */
    @Test fun turnsNeverTouch() { val answer = WhisperCode.seconds(WhisperTalk.PROOF) * 1000; org.junit.Assert.assertTrue("$answer", answer + 250 + 200 + WhisperEngine.BLOCK / 48 < WhisperEngine.SLOT) }
    /** Without a code of your own nothing can be only for your devices, and the page says so. */
    @Test fun withoutACode() { page(WhisperEngine.State(on = true)); compose.onNodeWithText("Open Octopus Mesh").assertIsDisplayed(); compose.onNodeWithText("Only my devices").assertDoesNotExist() }
    @Test fun helpIsAskedForFirst() { var sent: String? = null; compose.mainClock.autoAdvance = false; fun wait() { compose.mainClock.advanceTimeBy(800) }; page(on, act = WhisperDo(sos = { sent = it })); wait(); compose.onNodeWithText("SOS").performClick(); wait(); assertNull(sent); save("whisper-sos"); compose.onNodeWithText("Send it three times").performClick(); wait(); assertEquals("I need help", sent) }
}
