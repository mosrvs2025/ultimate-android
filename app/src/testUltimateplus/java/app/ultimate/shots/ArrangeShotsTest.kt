package app.ultimate.shots

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.ask.AskMemory
import app.ultimate.core.UltimateTheme
import app.ultimate.drive.RoadEvent
import app.ultimate.drive.RoadEventKind
import app.ultimate.drive.RoadSignals
import app.ultimate.drive.RoadStore
import app.ultimate.drive.Trip
import app.ultimate.launcher.GestureAction
import app.ultimate.launcher.ClockLayout
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.HomeArrange
import app.ultimate.launcher.HomePart
import app.ultimate.launcher.HomeStyle
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Moving and resizing the home screen in place, and the tap that used to open a random app. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class ArrangeShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app: UltimateApp get() = ApplicationProvider.getApplicationContext()

    private fun home(set: (LauncherSettings) -> LauncherSettings = { it }): LauncherRepo {
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext<Context>())
        repo.seed(listOf("Camera", "Discord", "Gmail", "Maps", "Messages", "Opera", "Phone", "Photos", "Spotify", "YouTube").map { HomeApp(it.lowercase(), it) }, listOf("phone", "messages", "camera", "discord"))
        repo.update { set(it.copy(clockLayout = ClockLayout.Digital)) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        compose.mainClock.advanceTimeBy(1_500)
        return repo
    }
    private fun settle() { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(900) }
    private fun carry(what: String, dx: Float, dy: Float) {
        compose.onNodeWithContentDescription(what).performTouchInput { swipe(center, androidx.compose.ui.geometry.Offset(center.x + dx * density, center.y + dy * density), 300) }; settle()
    }
    private fun save(name: String) {
        val out = System.getProperty("screenshots.dir")?.let(::File)?.apply { mkdirs() }?.resolve("$name.png") ?: return
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }
    private fun edit() { compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(80 * density, 100 * density)) }; compose.mainClock.advanceTimeBy(900); compose.onRoot().performTouchInput { up() }; settle() }

    @Test fun holdTheClockThenMoveAndResizeIt() {
        val repo = home(); edit()
        compose.onNodeWithText("Done").assertIsDisplayed(); save("home_arrange")
        carry("Clock: drag to move", 300f, 30f)
        val moved = repo.settings.value.arrange.spot(HomePart.Clock)
        assertEquals("against the right edge", 1f, moved.x); org.junit.Assert.assertTrue("${moved.gap}", moved.gap in 15..32)
        carry("Resize clock", -60f, -20f)
        org.junit.Assert.assertTrue(repo.settings.value.arrange.spot(HomePart.Clock).scale < 0.95f)
        save("home_arrange_moved")
        compose.onNodeWithText("Done").performClick(); settle()
        compose.onAllNodesWithText("Done").assertCountEquals(0)
        // Read back from what was stored, as after a restart.
        assertEquals(repo.settings.value.arrange, LauncherRepo(ApplicationProvider.getApplicationContext<Context>()).settings.value.arrange)
    }

    /** Pulling on home stretches it and it comes back, with nothing opened. */
    @Test fun homeStretchesAndSpringsBack() {
        val repo = home()
        fun top() = compose.onNodeWithText("Discord").getUnclippedBoundsInRoot().top.value
        val rest = top()
        compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(150 * density, 600 * density)); repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, 8 * density)) } }
        compose.mainClock.advanceTimeBy(50)
        val pulled = top(); org.junit.Assert.assertTrue("$rest $pulled", pulled - rest in 5f..45f)
        compose.onRoot().performTouchInput { up() }; settle(); compose.mainClock.advanceTimeBy(1_500)
        assertEquals(rest, top(), 0.5f); assertEquals(emptyList<String>(), repo.recent.value)
    }

    /** With no dock there is no search bar, so there is a button. */
    @Test fun everyHomeCanStillSearch() {
        home { it.copy(homeStyle = HomeStyle.Sketch) }
        compose.onNodeWithContentDescription("Search").assertIsDisplayed(); save("home_search_button")
        compose.onNodeWithContentDescription("Search").performClick(); settle()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
    }

    @Test fun theClockCanGoUnderTheApps() {
        val repo = home(); edit(); carry("Clock: drag to move", 0f, 520f)
        assertEquals(HomePart.Clock, repo.settings.value.arrange.order.last())
        save("home_arrange_under"); compose.onNodeWithText("Reset").performClick(); settle()
        assertEquals(HomeArrange(), repo.settings.value.arrange)
    }

    /** Well inside the screen, beside the letters: this opened whichever app came up under the finger. Sliding from the letters still works. */
    @Test fun aTapBesideTheLettersOpensNothing() {
        val repo = home()
        for (y in listOf(300, 450, 600)) {
            compose.onRoot().performTouchInput { val o = androidx.compose.ui.geometry.Offset(width - 102 * density, y * density); down(o); moveBy(androidx.compose.ui.geometry.Offset(1f, 1f)); up() }
            settle()
        }
        assertEquals(emptyList<String>(), repo.recent.value)
        compose.onNodeWithContentDescription("Letter rail: slide to find an app").performTouchInput { down(center); up() }; settle()
        assertEquals("a letter only shows its apps", emptyList<String>(), repo.recent.value)
    }
}
