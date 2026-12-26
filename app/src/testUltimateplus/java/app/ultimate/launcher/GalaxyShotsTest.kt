package app.ultimate.launcher

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.AliveShader
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Home in the galaxy, with the Start menu, the taskbar, the people page and what a guest sees. */
@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class GalaxyShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val apps = listOf("YouTube", "Chrome", "Messages", "Spotify", "Maps", "Discord", "Camera", "Gmail", "Notes", "Gallery", "Phone", "Clock").map { HomeApp("demo." + it.lowercase(), it) }

    @Before fun sky() { AliveShader.picture = dir?.resolve("../readme/sky.jpg")?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    @After fun noSky() { AliveShader.picture = null; ctx.getSharedPreferences("people", Context.MODE_PRIVATE).edit().clear().commit() }

    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    private fun settle(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }
    private fun fresh(): LauncherRepo {
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("dockLog", DockRank.encodeLog(apps.drop(5).flatMap { a -> List(4) { a.pkg to now - it * 5_400_000L } }.sortedBy { it.second }))
            .putString("dockPinned", "demo.maps,demo.camera").putBoolean("dockOpen", true).commit()
        return LauncherRepo(ctx).also { it.sideFixed = SideFacts(note = "Pick up the parcel", calendar = true, next = "Dentist" to "3:30 pm", battery = 82, torch = false, drive = null); it.seed(apps, apps.take(4).map { a -> a.pkg }); it.usageForTests = false }
    }
    private fun home(taskbar: Boolean = false): LauncherRepo {
        assumeTrue(dir != null); val repo = fresh()
        repo.update { it.copy(clockLayout = ClockLayout.Digital, taskbar = taskbar) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false, onPerson = {}) } }
        repeat(4) { settle(500); java.lang.Thread.sleep(120) }
        return repo
    }

    @Test fun theGalaxyIsTheSkyHomeStartsWith() { val r = home(); assertEquals(Backdrop.Galaxy, r.settings.value.backdrop); save("galaxy-home") }

    @Test fun aSkyYouPickedStays() {
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("backdrop", "Dusk").commit(); assertEquals(Backdrop.Dusk, LauncherRepo(ctx).settings.value.backdrop)
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("backdrop", "Aurora").commit(); val r = LauncherRepo(ctx); assertEquals(Backdrop.Galaxy, r.settings.value.backdrop)
        // Only once: going back to the plain one afterwards holds.
        r.update { it.copy(backdrop = Backdrop.Aurora) }; assertEquals(Backdrop.Aurora, LauncherRepo(ctx).settings.value.backdrop)
    }

    @Test fun startOpensAMenu() {
        home(); compose.onNodeWithContentDescription("Start").performTouchInput { click() }; settle(); settle()
        for (t in listOf("Pinned", "All apps", "Looks", "Settings")) compose.onNodeWithText(t).assertIsDisplayed()
        save("start-menu")
        compose.onNodeWithContentDescription("Close the Start menu").performTouchInput { click(Offset(width / 2f, 60f)) }; settle()
        compose.onNodeWithText("Pinned").assertDoesNotExist()
    }

    @Test fun theTaskbar() { home(taskbar = true); compose.onNodeWithContentDescription("Start").assertIsDisplayed(); save("taskbar") }

    @Test fun people() {
        assumeTrue(dir != null); val repo = fresh(); val p = People.get(ctx); p.add("Ana"); p.add("Sam")
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { PeopleSheet(p, repo, apps, {}, {}) } }
        settle(); compose.onNodeWithText("Ana").assertIsDisplayed(); save("people")
    }

    @Test fun aGuestSeesOnlyWhatYouPicked() {
        assumeTrue(dir != null); val repo = fresh(); compose.mainClock.autoAdvance = false; var back = 0
        compose.setContent { UltimateTheme { GuestHome(repo, listOf("demo.youtube", "demo.camera", "demo.clock")) { back++ } } }
        settle(); compose.onNodeWithText("YouTube").assertIsDisplayed(); compose.onNodeWithText("Gmail").assertDoesNotExist(); save("guest-home")
        compose.onNodeWithText("Not a guest").performTouchInput { click() }; assertEquals(1, back)
    }
}
