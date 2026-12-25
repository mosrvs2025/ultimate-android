package app.ultimate.shots

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import app.ultimate.launcher.Effects
import app.ultimate.launcher.Goodbye
import app.ultimate.launcher.PageTurn
import app.ultimate.launcher.SideFacts
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The showy effects, caught half way, and home as it was once they are over. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class FxShotsTest {
    /** What the screen showed a moment ago, cut to what is leaving: there is no graphics chip here to take it from. */
    private var seen: android.graphics.Bitmap? = null
    @org.junit.Before fun pictures() { app.ultimate.launcher.FxPicture.take = { _, box -> val b = seen!!; val x = box.left.toInt().coerceIn(0, b.width - 2); val y = box.top.toInt().coerceIn(0, b.height - 2)
        android.graphics.Bitmap.createBitmap(b, x, y, box.width.toInt().coerceAtMost(b.width - x), box.height.toInt().coerceAtMost(b.height - y)) } }
    @org.junit.After fun real() { app.ultimate.launcher.FxPicture.take = app.ultimate.launcher.FxPicture.real }
    private fun look() { val f = File.createTempFile("fxlook", ".png"); compose.onRoot().captureRoboImage(f.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)); seen = android.graphics.BitmapFactory.decodeFile(f.path); f.delete() }
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val apps = listOf("YouTube", "Chrome", "Messages", "Spotify", "Maps", "Discord", "Camera", "Gmail", "Notes", "Gallery", "Phone", "Clock").map { HomeApp("demo." + it.lowercase(), it) }

    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    private fun settle(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }

    private fun home(fx: Effects = Effects.Fun, facts: SideFacts = SideFacts(note = "Pick up the parcel", calendar = true, next = "Dentist" to "3:30 pm", battery = 82, torch = false, drive = "12 mi" to "Last drive, 24 min")): LauncherRepo {
        assumeTrue(dir != null)
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("dockLog", DockRank.encodeLog(apps.drop(5).flatMap { a -> List(4) { a.pkg to now - it * 5_400_000L } }.sortedBy { it.second }))
            .putString("dockPinned", "demo.maps,demo.camera").putBoolean("dockOpen", true).commit()
        val repo = LauncherRepo(ctx)
        repo.sideFixed = facts
        repo.seed(apps, apps.take(4).map { it.pkg }); repo.usageForTests = false
        repo.update { it.copy(clockLayout = ClockLayout.Digital, effects = fx) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, presses, {}, autoLoad = false) } }
        repeat(4) { settle(500); Thread.sleep(120) }
        return repo
    }
    private var presses by androidx.compose.runtime.mutableIntStateOf(0)
    private val root get() = compose.onRoot()
    private fun tap(x: Float, y: Float) = root.performTouchInput { click(Offset(x, y)) }
    /** Lets what the last touch started begin, then [ms] of it pass. */
    private fun run(ms: Long) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); repeat((ms / 16).toInt()) { compose.mainClock.advanceTimeByFrame() } }
    private fun openMonth() { tap(220f, 260f); settle(); compose.onNodeWithContentDescription("Next month").assertIsDisplayed() }
    /** How many points of the two pictures differ clearly. */
    private fun differ(a: String, b: String): Int { val p = android.graphics.BitmapFactory.decodeFile(dir!!.resolve("$a.png").path); val q = android.graphics.BitmapFactory.decodeFile(dir!!.resolve("$b.png").path)
        var n = 0; for (y in 0 until minOf(p.height, q.height) step 3) for (x in 0 until minOf(p.width, q.width) step 3) { val c = p.getPixel(x, y); val d = q.getPixel(x, y); if (Math.abs(Color(c).green - Color(d).green) + Math.abs(Color(c).red - Color(d).red) > 0.06f) n++ }; return n }

    @Test fun waterRipplesThenLiesStill() {
        home(); save("fx-still"); tap(600f, 1500f); run(420); save("fx-water"); run(1_700); save("fx-after")
        val wet = differ("fx-still", "fx-water"); val dry = differ("fx-still", "fx-after"); assertTrue("$wet $dry", wet > 150 && dry < 40); dir!!.resolve("fx-after.png").delete(); dir!!.resolve("fx-still.png").delete()
    }

    private fun goodbye(how: Goodbye, at: Long) {
        home(Effects.Fun.copy(goodbye = how)); openMonth(); look(); tap(220f, 260f); run(at); save("fx-" + how.name.lowercase())
        run(1_500); compose.onNodeWithContentDescription("Next month").assertDoesNotExist(); save("fx-gone"); assertTrue(differ("fx-" + how.name.lowercase(), "fx-gone") > 100)
        openMonth(); tap(220f, 260f); run(1_600); compose.onNodeWithContentDescription("Next month").assertDoesNotExist(); dir!!.resolve("fx-gone.png").delete()
    }
    /** Home after leaving Maps, which is in the dock: its card on the way, and nothing left of it afterwards. */
    private fun leaveMaps(how: Goodbye, name: String, at: Long) {
        val icon = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(icon).apply { val p = android.graphics.Paint(1); p.color = 0xFF1FA463.toInt(); drawRoundRect(8f, 8f, 184f, 184f, 44f, 44f, p); p.color = -1; drawCircle(96f, 82f, 34f, p) }
        app.ultimate.launcher.AppLeaving.forTests = "demo.maps" to icon
        try {
            home(Effects.Fun.copy(goodbye = how, water = false)); save("fx-app-before"); presses++
            compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame(); repeat(5) { Thread.sleep(60); compose.waitForIdle() }
            run(at); save(name); run(1_500); save("fx-app-after")
            assertTrue(differ("fx-app-before", name) > 300); assertTrue(differ("fx-app-before", "fx-app-after") < 60)
        } finally { app.ultimate.launcher.AppLeaving.forTests = null; for (x in listOf("before", "after")) dir?.resolve("fx-app-$x.png")?.delete() }
    }
    @Test fun leavingAnAppPoursItIntoItsIcon() = leaveMaps(Goodbye.Lamp, "fx-app-lamp", 430)
    /** The fire itself can't be drawn on a computer, but what it eats can: the whole card, not a small one in the corner. */
    @Test fun whatBurnsFillsItsPlace() {
        val small = android.graphics.Bitmap.createBitmap(10, 20, android.graphics.Bitmap.Config.ARGB_8888); small.eraseColor(-0x10000)
        val out = android.graphics.Bitmap.createBitmap(60, 100, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).drawPaint(android.graphics.Paint().apply { shader = app.ultimate.launcher.fitted(small, 30f, 80f) })
        assertEquals(listOf("ffff0000", "ffff0000", "0", "0"), listOf(2 to 2, 27 to 76, 40 to 50, 10 to 90).map { (x, y) -> Integer.toHexString(out.getPixel(x, y)) })
    }
    @Test fun leavingAnAppShattersIt() = leaveMaps(Goodbye.Shatter, "fx-app-shatter", 330)
    @Test fun lamp() = goodbye(Goodbye.Lamp, 210)
    @Test fun burn() = goodbye(Goodbye.Burn, 400)
    @Test fun shatter() = goodbye(Goodbye.Shatter, 330)
    @Test fun fadeStillWorks() { home(Effects.Calm); openMonth(); tap(220f, 260f); settle(); compose.onNodeWithContentDescription("Next month").assertDoesNotExist() }

    @Test fun monthTurnsAsACube() { home(); openMonth(); compose.onNodeWithContentDescription("Next month").performTouchInput { click() }; run(190); save("fx-cube"); run(800); save("fx-cube-done"); assertTrue(differ("fx-cube", "fx-cube-done") > 100); dir!!.resolve("fx-cube-done.png").delete() }

    @Test fun carriedThingsWobble() {
        home(); root.performTouchInput { longClick(Offset(220f, 260f)) }; settle(); look()
        root.performTouchInput { down(Offset(150f, 240f)) }; repeat(3) { root.performTouchInput { moveBy(Offset(14f, 12f)) }; run(32) }
        repeat(6) { root.performTouchInput { moveBy(Offset(36f, 22f)) }; run(16) }; save("fx-wobble")
        root.performTouchInput { up() }; settle(3_000); compose.onNodeWithText("Drag to move. Pull the corner to resize.").assertExists()
    }

    @Test fun settingsPourIntoTheGear() {
        home(); compose.onNodeWithContentDescription("Launcher settings").performClick(); settle(); look(); compose.onNodeWithContentDescription("Close settings").performClick(); run(200); save("fx-settings"); run(700)
        compose.onNodeWithContentDescription("Close settings").assertDoesNotExist(); compose.onNodeWithContentDescription("Launcher settings").assertIsDisplayed()
    }

    @Test fun thePlayground() {
        assumeTrue(dir != null); compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Column(Modifier.background(Color(0xFF111821)).padding(20.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) { app.ultimate.launcher.FxPlay(Effects.Wild, Color(0xFF4DE0D0), Color(0xFF9B8CFF)) } } }
        settle(); save("fx-play"); look(); compose.onNodeWithText("Close me").performClick(); run(380); save("fx-play-burn"); compose.onNodeWithText("Close me").assertDoesNotExist()
        repeat(3) { settle() }; compose.onNodeWithText("Close me").assertIsDisplayed()
    }

    /** The page as you see it in Settings: everything on it can be seen and used. */
    private fun effectsPage(name: String) {
        assumeTrue(dir != null); ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().commit()
        val repo = LauncherRepo(ctx); repo.seed(apps, apps.take(4).map { it.pkg }); fun now() = repo.settings.value.effects
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { app.ultimate.launcher.LauncherSettingsSheet(repo, apps, repo.settings.collectAsState().value, app.ultimate.launcher.SettingsPage.Effects, {}, {}, draft = null, onDraft = {}) } }
        settle(); save(name); look()
        compose.onNodeWithText("Close me").assertIsDisplayed(); compose.onNodeWithText("When you close something").assertIsDisplayed()
        compose.onNodeWithText("Shatter").assertIsDisplayed().performClick(); run(480); assertEquals(Goodbye.Shatter, now().goodbye); save("$name-picked"); settle(2_500); compose.onNodeWithText("Close me").assertIsDisplayed()
        fun to(i: Int) { compose.onNode(androidx.compose.ui.test.hasTestTag(app.ultimate.launcher.SettingsTags.PAGE)).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex].action!!.invoke(i); settle(400) }
        to(3); compose.onNodeWithText("Cards").performClick(); settle(); assertEquals(PageTurn.Cards, now().pages); save("$name-more")
        to(0); compose.onAllNodes(androidx.compose.ui.test.isToggleable())[0].performClick(); settle(); assertEquals(false, now().on); assertEquals("kept for later", Goodbye.Shatter, now().goodbye)
        compose.onAllNodesWithText("When you close something").assertCountEquals(0); save("$name-off")
    }
    @Test fun theSettingsPage() = effectsPage("settings-effects")
    @Test @Config(qualifiers = "w704dp-h800dp-notnight-xhdpi") fun theSettingsPageUnfolded() = effectsPage("settings-effects-unfolded")
}
