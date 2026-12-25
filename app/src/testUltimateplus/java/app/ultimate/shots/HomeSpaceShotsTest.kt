package app.ultimate.shots

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.ClockLayout
import app.ultimate.launcher.DockRank
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LiveLine
import app.ultimate.launcher.MusicCard
import app.ultimate.launcher.SettingsTags
import app.ultimate.launcher.SideFacts
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The dial, the clock's month, the notes, the dock's magnifier and the now-playing card, used by a finger, with made-up apps and events. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class HomeSpaceShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val apps = listOf("YouTube", "Chrome", "Messages", "Spotify", "Maps", "Discord", "Camera", "Gmail", "Notes", "Gallery", "Phone", "Clock").map { HomeApp("demo." + it.lowercase(), it) }

    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    private fun settle(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }

    private fun home(facts: SideFacts = SideFacts(note = "Pick up the parcel", calendar = true, next = "Dentist" to "3:30 pm", battery = 82, torch = false, drive = "12 mi" to "Last drive, 24 min")): LauncherRepo {
        assumeTrue(dir != null)
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("dockLog", DockRank.encodeLog(apps.drop(5).flatMap { a -> List(4) { a.pkg to now - it * 5_400_000L } }.sortedBy { it.second }))
            .putString("dockPinned", "demo.maps,demo.camera").putBoolean("dockOpen", true).commit()
        val repo = LauncherRepo(ctx)
        repo.sideFixed = facts
        repo.seed(apps, apps.take(4).map { it.pkg }); repo.usageForTests = false
        repo.update { it.copy(clockLayout = ClockLayout.Digital) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().then(if (tall.value > 0) Modifier.requiredHeight(tall.value.dp) else Modifier.fillMaxHeight())) { LauncherHome(repo, 0, {}, autoLoad = false) } } }
        repeat(4) { settle(500); Thread.sleep(120) }
        return repo
    }
    /** How high home is, in dp; 0 is the whole screen. */
    private val tall = androidx.compose.runtime.mutableStateOf(0)
    private fun dial() = compose.onNode(hasContentDescription("Dial, on", substring = true))

    @Test fun theDialTurnsAndWritesANote() {
        val repo = home()
        save("home-dial")
        dial().assertIsDisplayed()
        // One card up under the thumb: the next one comes to the front, and home doesn't open the list of apps.
        dial().performTouchInput { down(center) }
        repeat(8) { compose.mainClock.advanceTimeByFrame(); dial().performTouchInput { moveBy(Offset(0f, -30f)) } }
        settle(80); dial().performTouchInput { up() }; settle()
        compose.onNode(hasContentDescription("Dial, on Next up", substring = true)).assertIsDisplayed()
        assertEquals("Next", repo.dialAt?.name)
        save("home-dial-turned")
        dial().performTouchInput { click(center) }; settle()
        compose.onNodeWithContentDescription("Next month").assertIsDisplayed()            // "Next up" opens the month
        compose.onNodeWithContentDescription("Next month").performTouchInput { click() }; settle()
    }

    /** Short of room for a while, as on its side, the names fold into icons. With the room back, so are the names and the dial. */
    @Test fun theListAndTheDialComeBackWithTheRoom() {
        home(); dial().assertIsDisplayed(); compose.onNodeWithText("Messages").assertIsDisplayed()
        tall.value = 380; repeat(6) { settle(400) }; dial().assertDoesNotExist()
        tall.value = 0; repeat(6) { settle(400) }; save("home-room-back"); dial().assertIsDisplayed(); compose.onNodeWithText("Messages").assertIsDisplayed()
    }

    @Test fun aNoteIsKept() {
        val file = File(ctx.filesDir, "home_notes.json").apply { delete() }
        home()
        dial().performTouchInput { click(center) }; settle()
        compose.onNode(hasSetTextAction()).performTextInput("Water the plants\nand the lemon tree"); settle()
        HomeNotes.get(ctx).add("Return the library books")
        settle(); save("home-notes")
        assert(file.readText().contains("lemon tree"))
        compose.onNodeWithText("Done").performTouchInput { click() }; settle()
        assertEquals(2, HomeNotes.get(ctx).all.value.size)
        HomeNotes.get(ctx).all.value.forEach { HomeNotes.get(ctx).remove(it.id) }
    }

    @Test fun theClockOpensAndCloses() {
        home()
        val clock = compose.onRoot()
        clock.performTouchInput { click(Offset(220f, 260f)) }; settle()
        save("home-clock-open")
        compose.onNodeWithContentDescription("Next month").assertIsDisplayed()
        compose.onNodeWithText("Show my events").assertExists()                       // never asked for by itself
        dial().assertDoesNotExist()
        clock.performTouchInput { click(Offset(220f, 260f)) }; settle()
        compose.onNodeWithContentDescription("Next month").assertDoesNotExist()
        dial().assertIsDisplayed()
        clock.performTouchInput { longClick(Offset(220f, 260f)) }; settle()
        compose.onNodeWithText("Drag to move. Pull the corner to resize.").assertExists()   // holding still arranges
    }

    @Test fun theDockSwells() {
        home()
        val row = compose.onNodeWithContentDescription("Dock. Swipe down to shrink, up to grow.")
        row.performTouchInput { down(Offset(width * 0.55f, height * 0.3f)) }
        repeat(6) { compose.mainClock.advanceTimeByFrame(); row.performTouchInput { moveBy(Offset(-24f, 0f)) } }
        settle(400)
        save("home-dock-lens")
        row.performTouchInput { up() }; settle()
        save("home-dock-rest")
    }

    @Test fun aLookWithNoRoomHasNoDial() { val r = home(); compose.runOnUiThread { r.update { it.copy(dial = emptySet()) } }; settle(); dial().assertDoesNotExist() }

    @Test fun nowPlaying() {
        assumeTrue(dir != null)
        val repo = LauncherRepo(ctx)
        fun art(w: Int, h: Int, c: Int) = androidx.compose.ui.graphics.ImageBitmap(w, h).also { androidx.compose.ui.graphics.Canvas(it).drawRect(0f, 0f, w.toFloat(), h.toFloat(), androidx.compose.ui.graphics.Paint().apply { color = Color(c) }) }
        compose.setContent { UltimateTheme { Column(Modifier.background(Color(0xFF111821)).padding(20.dp)) {
            MusicCard(repo, null, LiveLine.Playing("How a tiny workshop builds the world's quietest fans", "Workshop Weekly", true, ctx.packageName), art(320, 180, 0xFFB5523B.toInt()), Modifier)
            Spacer(Modifier.height(16.dp))
            MusicCard(repo, null, LiveLine.Playing("Slow river", "The Lanterns", false, ctx.packageName), art(200, 200, 0xFF3B7FB5.toInt()), Modifier)
        } } }
        compose.mainClock.advanceTimeBy(2_000)
        save("now-playing")
    }

    /** Under the clock the card once got no width at all, so its words vanished. */
    @Test fun nowPlayingHasRoomUnderTheClock() {
        assumeTrue(dir != null)
        val repo = LauncherRepo(ctx)
        val place = app.ultimate.launcher.ArrangeState()
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Box(Modifier.background(Color(0xFF111821)).padding(20.dp)) {
            app.ultimate.launcher.ArrangePart(app.ultimate.launcher.HomePart.Clock, place, app.ultimate.launcher.HomeArrange(), false, {}, Modifier.fillMaxWidth()) {
                MusicCard(repo, null, LiveLine.Playing("Quiet fans", "Workshop Weekly", true, ctx.packageName), null, Modifier)
            }
        } } }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Quiet fans").assertIsDisplayed()
        assert(compose.onNodeWithContentDescription("Playing Quiet fans", substring = true).fetchSemanticsNode().boundsInRoot.width > 900f)
    }

    @Test fun settingsShowTheVersionAndGoStraightToTheApp() {
        home()
        compose.onNodeWithContentDescription("Launcher settings").performTouchInput { click() }; settle()
        compose.onNodeWithText("v${app.ultimate.BuildConfig.VERSION_NAME}").assertIsDisplayed()
        save("settings-hub")
        compose.onNodeWithContentDescription("Go to Ultimate+ settings").performTouchInput { click() }; settle(2_500)
        compose.onNodeWithText("What's new & version").assertIsDisplayed()
        save("settings-hub-app")
        compose.onNodeWithText("v${app.ultimate.BuildConfig.VERSION_NAME}").performTouchInput { click() }; settle()
        compose.onNodeWithTag(SettingsTags.TITLE).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w704dp-h800dp-notnight-xhdpi") fun unfolded() { home(); save("home-dial-unfolded") }
}
