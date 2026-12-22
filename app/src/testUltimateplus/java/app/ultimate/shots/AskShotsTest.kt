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
import app.ultimate.launcher.HomeApp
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

/** Asking from the home screen, with made-up drives. The checks always run; the pictures only with -Pscreenshots. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class AskShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app: UltimateApp get() = ApplicationProvider.getApplicationContext()

    @Before fun drives() {
        val day = 86_400_000L; val end = System.currentTimeMillis() - 2 * 3_600_000L
        fun trip(ago: Int, stopped: Long) = (end - ago * day).let { e -> Trip(e - 26 * 60_000L, e, 17_300.0, 1_200_000, stopped, 29f, 6, 1, 0, 0, 0, 3, 1, listOf(39.0 to -76.0, 39.1 to -76.0)) }
        val t = listOf(trip(0, 540_000), trip(1, 60_000), trip(2, 60_000)); val s = t[0].startMs
        File(app.filesDir, "trips.txt").writeText(t.joinToString("\n") { it.encode() })
        fun b(at: Long, lat: Double, g: Float) = RoadEvent(RoadEventKind.Bump, at, lat, -76.0, g, 14f)
        RoadStore.add(app, listOf(b(s + 300_000, 39.02, 1.42f), b(s + 700_000, 39.05, 0.7f), b(t[1].startMs + 300_000, 39.02, 1.1f), b(t[2].startMs + 300_000, 39.02, 0.9f), RoadEvent(RoadEventKind.HardBrake, s + 900_000, 39.06, -76.0, 0f, 18f)), RoadSignals(s, 63, listOf("Pixel hotspot")))
        AskMemory.of(app).parser()
    }

    private fun open(search: Boolean = true, swipeUp: GestureAction = GestureAction.None): LauncherRepo {
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext<Context>())
        repo.seed(listOf("Camera", "Discord", "Gmail", "Maps", "Messages", "Phone", "Photos", "Spotify", "Weather", "YouTube").map { HomeApp(it.lowercase(), it) }, listOf("phone", "messages", "camera", "discord"))
        if (swipeUp != GestureAction.None) repo.update { it.copy(swipeUp = swipeUp) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        compose.mainClock.advanceTimeBy(1_500)
        if (!search) return repo
        compose.onNodeWithContentDescription("Search or ask").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        return repo
    }
    private fun type(t: String, until: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(t)
        // Reading and looking up happen off the main thread.
        val stop = System.currentTimeMillis() + 15_000
        do { compose.mainClock.advanceTimeBy(300); Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper() } while (compose.onAllNodesWithText(until, substring = true).fetchSemanticsNodes().isEmpty() && System.currentTimeMillis() < stop)
        compose.mainClock.advanceTimeBy(600)
        compose.onAllNodesWithText(until, substring = true)[0].assertIsDisplayed()
    }
    private fun save(name: String) {
        val out = System.getProperty("screenshots.dir")?.let(::File)?.apply { mkdirs() }?.resolve("$name.png") ?: return
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    @Test fun bumpsOnMyLastDrive() {
        open(); compose.onNodeWithText("Ask your phone").assertIsDisplayed(); save("ask_before_typing")
        type("where were the bumps on my last drive", "2 bumps on your last drive")
        compose.onNodeWithText("Big bump, hit on 3 drives").assertIsDisplayed(); compose.onNodeWithText("Share as a report").assertIsDisplayed()
        save("ask_bumps")
    }

    /** A swipe up never opens search until you choose it (it brings up your apps); then one above the dock opens search, and growing the dock still doesn't. */
    @Test fun onlyASwipeAboveTheDockOpensSearch() {
        val repo = open(search = false)
        fun top() = compose.onNodeWithContentDescription("Dock.", substring = true).getUnclippedBoundsInRoot().top.value
        fun up(fromDp: Float) { compose.onRoot().performTouchInput { val y = fromDp * density; swipe(androidx.compose.ui.geometry.Offset(width * 0.3f, y), androidx.compose.ui.geometry.Offset(width * 0.3f, y - 260 * density), 250) }; compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(1_500) }
        up(top() + 10); compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        up(top() - 12); compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        save("ask_home"); up(top() - 60); compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithContentDescription("All apps").assertIsDisplayed()
        compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.3f, 100 * density), androidx.compose.ui.geometry.Offset(width * 0.3f, 600 * density), 300) }; compose.mainClock.advanceTimeBy(1_500)
        repo.update { it.copy(swipeUp = GestureAction.Search) }; compose.mainClock.advanceTimeBy(300)
        up(top() - 12); compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        up(top() - 60); compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
    }

    @Test fun anythingCurious() {
        open(); type("what did you pick up that was curious on our last drive", "stood out")
        compose.onNodeWithText("Pixel hotspot", substring = true).assertIsDisplayed(); save("ask_curious")
    }

    @Test fun controlsInResults() {
        shadowOf(true)
        open(); type("volume", "Media volume"); compose.onNodeWithContentDescription("Media volume").assertIsDisplayed(); save("ask_volume")
        type("brightness", "Brightness"); save("ask_brightness")
        type("flashlight", "Flashlight"); save("ask_flashlight")
        type("15% of 80", "12"); save("ask_sum")
    }
    private fun shadowOf(canWrite: Boolean) = org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(canWrite)

    @Test fun notWhatYouMeantSticks() {
        open(); type("how much space do i have", "Not what you meant?")
        compose.onNodeWithText("Not what you meant?").performClick(); compose.mainClock.advanceTimeBy(300)
        val was = AskMemory.of(app).learned().size
        val q = AskMemory.of(app).parser().parse("how much space do i have", emptyList(), emptyList(), System.currentTimeMillis())
        val picked = q.next.first().label
        compose.onNodeWithText(picked).performClick()
        val stop = System.currentTimeMillis() + 10_000
        while (AskMemory.of(app).learned().size == was && System.currentTimeMillis() < stop) { compose.mainClock.advanceTimeBy(200); Thread.sleep(50) }
        assertEquals(was + 1, AskMemory.of(app).learned().size)
        assertEquals(q.next.first(), AskMemory.of(app).learned().last().first)
        assertEquals(q.next.first(), AskMemory.of(app).parser().parse("how much space do i have", emptyList(), emptyList(), System.currentTimeMillis()).kind)
    }
}
