package app.ultimate.shots

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.Liquid
import app.ultimate.core.UltimateTheme
import app.ultimate.edge.AppDrawerPanel
import app.ultimate.edge.Direction
import app.ultimate.edge.DrawerApp
import app.ultimate.edge.Edge
import app.ultimate.edge.EdgePoint
import app.ultimate.edge.EdgeSettings
import app.ultimate.edge.EdgeSettingsPage
import app.ultimate.edge.GooColour
import app.ultimate.edge.GooFrame
import app.ultimate.edge.GooStage
import app.ultimate.edge.QuickToolsPanel
import app.ultimate.edge.QuickToolsState
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Phone-sized renderings of Edge gestures (390 × 844 after the 0.5 resize): the settings page, the goo mid-swipe, the hold
 * circle, Quick tools and the app drawer. Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w390dp-h844dp-notnight-xhdpi")
class EdgeGestureShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ice = Color(GooColour.ICE.argb)

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        val out = dir!!.apply { mkdirs() }.resolve("$name.png")
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    private fun still(block: () -> Unit) {
        val r = ApplicationProvider.getApplicationContext<UltimateApp>().contentResolver
        Settings.Global.putFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try { block() } finally { Settings.Global.putFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
    }

    @Test fun settingsPage() {
        assumeTrue(dir != null)
        still {
            compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Liquid.bg)) {
                Column { Text("Edge gestures", color = Color.White, fontSize = 24.sp, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp))
                    EdgeSettingsPage(initial = EdgeSettings(), serviceOnOverride = true, scrollable = true) }
            } } }
            save("edge-settings")
        }
    }

    private fun swap(name: String, v: app.ultimate.edge.SwapView, same: Boolean, says: String, tap: String? = null, does: app.ultimate.edge.SwapDo? = null) {
        val did = mutableListOf<app.ultimate.edge.SwapDo>()
        still {
            compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Liquid.bg).padding(16.dp)) { app.ultimate.edge.SwapCard(v, ice, same, {}) { did += it } } } }
            compose.onNodeWithText(says).assertExists()
            if (tap != null) { compose.onNodeWithText(tap).performClick(); org.junit.Assert.assertEquals(listOf(does), did) }
            if (dir != null) save(name)
        }
    }

    @Test fun oneHandStillThere() = swap("edge-swap-there", app.ultimate.edge.SwapView(app.ultimate.edge.SwapStage.There, was = app.ultimate.edge.Pace(11.4f, 1.1f, 4f, 14f, 60f)), false, "Use its swipes on the right edge", "Uninstall it", app.ultimate.edge.SwapDo.Remove)
    @Test fun oneHandAsked() = swap("edge-swap-asked", app.ultimate.edge.SwapView(app.ultimate.edge.SwapStage.Asked, was = app.ultimate.edge.Pace(null, null, null, 0f, 0f)), true, "Did you switch it off?", "Yes, it's off", app.ultimate.edge.SwapDo.ItIsOff)
    @Test fun oneHandGone() = swap("edge-swap-gone", app.ultimate.edge.SwapView(app.ultimate.edge.SwapStage.Gone, app.ultimate.edge.Pace(11.4f, 1.1f, 4f, 14f, 60f), app.ultimate.edge.Pace(9.2f, 0.9f, 3f, 6f, 20f), System.currentTimeMillis() - 3 * 86_400_000L), true, "Saving 2.2% an hour with the screen on")

    private fun gooShot(name: String, hold: Float, label: String?) {
        assumeTrue(dir != null)
        compose.setContent { UltimateTheme {
            GooStage({ w, h -> GooFrame(Edge.RIGHT, w, h * 0.5f, EdgePoint(w * 0.62f, h * 0.36f), Direction.DIAGONAL_UP, hold = hold, label = label) }, ice, Modifier.fillMaxSize())
            if (label != null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(start = 205.dp, top = 336.dp))
            }
        } }
        save(name)
    }

    @Test fun gooMidSwipe() = gooShot("edge-goo-midswipe", 0f, null)
    @Test fun holdCircle() = gooShot("edge-hold-circle", 1f, "App drawer")

    @Test fun quickTools() {
        assumeTrue(dir != null)
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF0B1220)).background(Color(0x33000000))) {
            QuickToolsPanel(QuickToolsState(brightness = 0.62f, torch = true, muted = true, playing = true), ice, Edge.RIGHT, 1_250f, moving = false)
        } } }
        save("edge-quick-tools")
        compose.onNodeWithContentDescription("Screen off after 1 min").performTouchInput { longClick() }; compose.waitForIdle()
        save("edge-quick-tools-swap")
    }

    @Test fun appDrawer() {
        assumeTrue(dir != null)
        val names = listOf("Camera", "Gallery", "Messages", "Phone", "Chrome", "Maps", "Spotify", "YouTube", "Gmail", "Calendar", "Notes", "Clock", "Calculator", "Settings", "Ultimate", "Discord")
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF0B1220)).padding(18.dp), contentAlignment = Alignment.Center) {
            AppDrawerPanel(names.map { DrawerApp("x.$it", it, null) }, ice)
        } } }
        save("edge-app-drawer")
    }

    /** The list opens by the thumb; the finger that opened it slides to an app, and pins stay tappable. */
    @Test fun recentList() {
        val slide = app.ultimate.edge.RecentSlide(); val pinned = mutableListOf<String>(); var opened: String? = null
        val names = listOf("Camera", "Gallery", "Messages", "Chrome", "Maps", "Music", "Notes", "Clock", "Calculator", "Calendar")
        still {
            compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF26364C))) {
                app.ultimate.edge.RecentListPanel(names.map { DrawerApp("x.$it", it, null) }, listOf("x.Camera"), true, Edge.RIGHT, 1000f, ice, slide, false, onOpen = { opened = it }, onPin = { pinned += it })
            } } }
            compose.waitForIdle()
            val row = compose.onNodeWithText("Chrome", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            compose.runOnIdle { org.junit.Assert.assertTrue(slide.move(row)); org.junit.Assert.assertFalse("the same app again", slide.move(row)); org.junit.Assert.assertEquals("x.Chrome", slide.over) }
            compose.waitForIdle(); if (dir != null) save("edge-recent-list")
            compose.runOnIdle { slide.move(androidx.compose.ui.geometry.Offset(5f, 5f)); org.junit.Assert.assertNull(slide.over) }
            compose.onNodeWithContentDescription("Keep Maps on top").performClick(); org.junit.Assert.assertEquals(listOf("x.Maps"), pinned); org.junit.Assert.assertNull(opened)
            compose.onNodeWithText("Maps").performClick(); org.junit.Assert.assertEquals("x.Maps", opened)
        }
    }

    @Test fun recordCard() {
        var look = app.ultimate.capture.CaptureLook(); var began: app.ultimate.capture.Mode? = null
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF0B1220)).padding(18.dp), contentAlignment = Alignment.Center) { app.ultimate.edge.RecordPanel(look, ice, { look = it }, onBegin = { began = it }) } } }
        if (dir != null) save("edge-record")
        compose.onNodeWithText("No sound").performClick(); org.junit.Assert.assertEquals(app.ultimate.capture.Hear.Nothing, look.hear)
        compose.onNodeWithText("Record the screen").performClick(); org.junit.Assert.assertEquals(app.ultimate.capture.Mode.Screen, began)
    }
}
