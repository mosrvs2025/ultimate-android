package app.ultimate.shots

import android.content.Context
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertCountEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.drive.RoadEvent
import app.ultimate.launcher.ClockLayout
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Every app in one list, pulled up by the finger or opened at a letter, and search pulled away. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class AppsSheetShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app: UltimateApp get() = ApplicationProvider.getApplicationContext()

    private fun home(set: (LauncherSettings) -> LauncherSettings = { it }): LauncherRepo {
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext<Context>())
        repo.seed(listOf("Amazon", "Calendar", "Camera", "Chrome", "Clock", "Contacts", "Discord", "Files", "Gallery", "Gmail", "Maps", "Messages", "Music", "Netflix", "News", "Notes", "Opera", "Outlook", "Phone", "Photos", "Reddit", "Spotify", "Uber", "Wallet", "Waze", "YouTube").map { HomeApp(it.lowercase(), it) }, listOf("phone", "messages", "camera", "discord"))
        repo.update { set(it.copy(clockLayout = ClockLayout.Digital)) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        compose.mainClock.advanceTimeBy(1_500)
        return repo
    }
    private fun settle() { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(900) }
    private fun save(name: String) {
        val out = System.getProperty("screenshots.dir")?.let(::File)?.apply { mkdirs() }?.resolve("$name.png") ?: return
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    private fun drag(y: Float, by: Float, lift: Boolean = true) = compose.onRoot().run {
        performTouchInput { down(Offset(120 * density, y * density)) }
        for (i in 1..12) { compose.mainClock.advanceTimeByFrame(); performTouchInput { moveBy(Offset(0f, by * density / 12)) } }
        compose.mainClock.advanceTimeBy(200)
        if (lift) { performTouchInput { up() }; settle() }
    }
    private fun top() = compose.onNodeWithContentDescription("All apps").getUnclippedBoundsInRoot().top.value
    private fun gone() = compose.onAllNodesWithContentDescription("All apps").assertCountEquals(0)

    @Test fun theListFollowsTheFingerUpAndDown() {
        home(); gone()
        drag(520f, -260f, lift = false); val part = top(); assertTrue("part way: $part", part in 300f..800f); save("home_apps_pulling")
        compose.onRoot().performTouchInput { up() }; settle()
        compose.onNodeWithText("Amazon").assertIsDisplayed(); val open = top(); assertTrue("open: $open", open < 200f); save("home_apps_open")
        drag(400f, 120f, lift = false); assertTrue("moved with the finger", top() > open + 60f)
        compose.onRoot().performTouchInput { moveBy(Offset(0f, 200 * density)); up() }; settle(); gone()
    }

    @Test fun aLetterIsOnlyTheStart() {
        val repo = home()
        val rail = compose.onNodeWithContentDescription("Letter rail: slide to find an app")
        rail.performTouchInput { down(center); up() }; settle()
        assertEquals(emptyList<String>(), repo.recent.value)
        save("home_apps_letter")
        compose.onNodeWithText("Opera").assertIsDisplayed()
        repeat(2) { drag(300f, 420f) }; compose.onNodeWithText("Files").assertIsDisplayed()       // back up past the letter
        repeat(3) { drag(700f, -500f) }; compose.onNodeWithText("YouTube").assertIsDisplayed()   // and on to the end
        compose.onNodeWithContentDescription("Letters: slide to jump").performTouchInput { down(Offset(centerX, 24 * density)); up() }; settle()
        compose.onNodeWithText("Amazon").assertIsDisplayed()
    }

    /** Four favourites and room for fewer: the ones that show are whole, clear of the dock. */
    @Test @Config(qualifiers = "w384dp-h560dp-notnight-xxhdpi") fun noFavouriteIsCutInHalf() {
        home(); save("home_short")
        val dock = compose.onNodeWithContentDescription("Dock.", substring = true).getUnclippedBoundsInRoot().top.value
        for (n in listOf("Phone", "Messages", "Camera")) { compose.onNodeWithText(n).assertIsDisplayed(); assertTrue("$n above the dock", compose.onNodeWithText(n).getUnclippedBoundsInRoot().bottom.value < dock) }
        compose.onNodeWithText("Discord").assertIsNotDisplayed()
    }

    @Test fun searchPullsAway() {
        home(); drag(520f, -300f)
        compose.onNodeWithContentDescription("Search or ask").performClick(); settle()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1); gone()
        compose.onRoot().performTouchInput { down(Offset(centerX, 14 * density)) }
        for (i in 1..12) { compose.mainClock.advanceTimeByFrame(); compose.onRoot().performTouchInput { moveBy(Offset(0f, 14 * density)) } }
        save("home_search_pulling"); compose.onRoot().performTouchInput { up() }; settle()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }
}
