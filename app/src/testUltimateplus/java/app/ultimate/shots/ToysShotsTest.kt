package app.ultimate.shots

import android.content.Context
import android.media.AudioManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.inbox.Waiting
import app.ultimate.launcher.ClockLayout
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.HomeStyle
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.SideFacts
import app.ultimate.launcher.ToyFacts
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Every home style's own toy, on made-up facts. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class ToysShotsTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private var tool: Pair<String, String?>? = null
    private val facts = ToyFacts(SideFacts(note = "Pick up the parcel", next = "Dentist" to "3:30 pm", calendar = true, battery = 72, charging = false, torch = true), 5_240, 8_000, "Night Drive", "The Examples", true,
        listOf(Waiting("1", "messages", "Messages", "Sam", "Are we still on for tonight? I can bring the snacks.", 5), Waiting("2", "messages", "Messages", "Alex", "Hi", 4), Waiting("3", "gmail", "Gmail", "Order shipped", "It arrives on Friday.", 3)),
        listOf("Pick up the parcel", "Ideas for the garden: beans, a bench, lights", "Call the bank"))

    private fun home(style: HomeStyle, toys: Boolean = true, f: ToyFacts = facts): LauncherRepo {
        val repo = LauncherRepo(context)
        repo.seed(listOf("Calendar", "Camera", "Clock", "Discord", "Files", "Gmail", "Maps", "Messages", "Notes", "Opera", "Phone", "Photos", "Settings", "Spotify", "Wallet", "Weather", "YouTube").map { HomeApp(it.lowercase(), it) }, listOf("phone", "messages", "camera", "gmail", "discord"))
        repo.toysFixed = f; repo.update { it.copy(clockLayout = ClockLayout.Digital, homeStyle = style, toys = toys) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false, onOpenTool = { t, a -> tool = t to a }) } }
        settle(1_400); return repo
    }
    private fun settle(ms: Long = 900) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }
    private fun save(name: String) {
        val out = System.getProperty("screenshots.dir")?.let(::File)?.apply { mkdirs() }?.resolve("$name.png") ?: return
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }
    private fun type(s: String) { compose.onNode(hasSetTextAction()).performTextInput(s); settle(300) }

    @Test fun theCubeSpinsAndItsFaceOpens() {
        home(HomeStyle.Pages); save("toy-cube")
        val cube = compose.onNodeWithContentDescription("Cube, on", substring = true)
        compose.onNodeWithContentDescription("Cube, on Next up", substring = true).assertIsDisplayed()
        cube.performTouchInput { down(center); repeat(6) { moveBy(Offset(-12 * density, 0f), 16) } }; settle(50); save("toy-cube-turning")
        cube.performTouchInput { up() }; settle(2_500)
        compose.onNodeWithContentDescription("Cube, on Battery", substring = true).performClick(); settle(); assertEquals("tune", tool?.first)
    }
    @Test fun honey() { home(HomeStyle.Hive); save("toy-honey"); compose.onNodeWithContentDescription("Steps: 5,240", substring = true).performClick(); settle(); assertEquals("timeline" to "activity", tool) }
    @Test fun theRingInsideTheDialIsTheVolume() {
        val audio = context.getSystemService(AudioManager::class.java); audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        home(HomeStyle.Dial); save("toy-volume")
        compose.onNodeWithContentDescription("Volume ring", substring = true).performTouchInput {
            // From the left of the corner round to above it, inside the apps.
            val c = Offset(width - 28 * density, height - 28 * density); val r = 150 * density
            fun at(deg: Int) = Offset(c.x + r * kotlin.math.cos(Math.toRadians(deg.toDouble())).toFloat(), c.y + r * kotlin.math.sin(Math.toRadians(deg.toDouble())).toFloat())
            down(at(190)); for (d in 195..240 step 5) moveTo(at(d))
        }
        settle(100); compose.onNodeWithText("Volume").assertIsDisplayed(); save("toy-volume-turning")
        compose.onRoot().performTouchInput { up() }
        assertTrue("${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}", audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 7)
    }
    @Test fun tilesTurnToWhatIsWaiting() { home(HomeStyle.Tiles); compose.mainClock.advanceTimeBy(2_600); save("toy-tiles"); compose.onNodeWithText("Are we still on", substring = true).assertExists() }
    @Test fun theCommandLineDoesThings() {
        home(HomeStyle.Prompt); save("toy-prompt")
        val before = HomeNotes.get(context).all.value.size
        type("note buy milk"); compose.onNodeWithText("keep the note", substring = true).assertIsDisplayed(); save("toy-prompt-command")
        compose.onNode(hasSetTextAction()).performImeAction(); settle()
        assertEquals(before + 1, HomeNotes.get(context).all.value.size); compose.onNodeWithText("kept: buy milk").assertIsDisplayed()
        type("sp"); compose.onNodeWithText("Spotify", substring = true).assertExists()
    }
    @Test fun paper() {
        home(HomeStyle.Sketch); save("toy-paper")
        compose.onNodeWithText("Pick up the parcel").performTouchInput { swipe(center, center + Offset(150 * density, 0f), 120) }; settle(1_500); save("toy-paper-next")
        compose.onNodeWithText("Ideas for the garden", substring = true).assertIsDisplayed()
    }
    @Test fun bubblesAreThrownAndPop() {
        home(HomeStyle.Bubbles); save("toy-bubbles")
        val b = compose.onNodeWithContentDescription("Battery: 72%", substring = true)
        val y0 = b.fetchSemanticsNode().boundsInRoot.top
        b.performTouchInput { down(center); repeat(8) { moveBy(Offset(4 * density, 45 * density), 16) } }; settle(60); save("toy-bubbles-thrown")
        assertTrue(b.fetchSemanticsNode().boundsInRoot.top > y0 + 300); b.performTouchInput { up() }
        repeat(8) { settle(1_000) }; assertEquals(y0, b.fetchSemanticsNode().boundsInRoot.top, 20f)
        b.performTouchInput { down(center); up() }; settle(); assertEquals("tune", tool?.first)
    }
    @Test fun theShelf() { home(HomeStyle.Shelves); save("toy-shelf"); compose.onNodeWithContentDescription("Battery: 72%", substring = true).performClick(); settle(); assertEquals("tune", tool?.first) }
    @Test fun aGrownPlantAndADarkLamp() { home(HomeStyle.Shelves, f = facts.copy(side = facts.side.copy(torch = false, battery = 12), steps = 8_400, playing = false)); save("toy-shelf-goal") }
    @Test fun theBoardTurnsOver() {
        home(HomeStyle.Desktop); save("toy-flaps"); compose.onNodeWithContentDescription("Next up: Dentist, 3:30 pm").assertExists()
        compose.mainClock.advanceTimeBy(7_300); save("toy-flaps-turning"); compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithContentDescription("Waiting: Messages, 2 waiting").assertExists()
    }
    /** Switched off, every style is as it was. */
    @Test fun offIsOff() { home(HomeStyle.Shelves, toys = false); compose.onAllNodesWithContentDescription("Battery: 72%", substring = true).assertCountEquals(0) }
}
