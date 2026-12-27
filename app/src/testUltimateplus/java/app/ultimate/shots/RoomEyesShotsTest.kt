package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.room.*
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

/** Room tracking with a made-up person and two made-up phones. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h860dp-night-xxhdpi")
class RoomEyesShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    private val body = run { val j = Array<P3?>(33) { null }; fun set(i: Int, x: Double, y: Double, z: Double) { j[i] = P3(0.35 + x, y - 0.95, 2.3 + z) }
        set(0, 0.0, 1.6, -0.1); set(7, 0.08, 1.62, 0.0); set(8, -0.08, 1.62, 0.0); set(11, 0.2, 1.4, 0.0); set(12, -0.2, 1.4, 0.0); set(13, 0.3, 1.12, 0.0); set(15, 0.33, 0.88, -0.05); set(14, -0.42, 1.5, -0.1); set(16, -0.62, 1.68, -0.15)
        set(23, 0.12, 0.92, 0.0); set(24, -0.12, 0.92, 0.0); set(25, 0.14, 0.48, -0.03); set(26, -0.14, 0.48, -0.03); set(27, 0.15, 0.08, 0.0); set(28, -0.15, 0.08, 0.0); set(31, 0.17, 0.02, -0.16); set(32, -0.17, 0.02, -0.16); RoomBody(0, j.toList(), 26, 0.6) }
    private val helper = RoomTrack.Helper("b", "Z Flip", true); private val spot = AirSpot("1", "Flashlight", P3(-0.27, 0.73, 2.15), "torch")
    private val on = RoomTrack.State(RoomTrack.Phase.On, listOf(helper), listOf("Z Flip"), places = mapOf("b" to EyePlace(-1.4, P3(2.4, 0.1, 1.9))), seesYou = true, body = body, floor = -0.95, spots = listOf(spot, AirSpot("2", "Play or pause", P3(1.1, 0.1, 2.6), "play")), near = "1", filling = 0.7f)
    private fun page(name: String, st: RoomTrack.State, text: String, count: Int = 0) { compose.setContent { UltimateTheme { RoomMain(st, null, count, false, {}, {}, {}, {}, {}, {}) { m -> Box(m.background(Color(0xFF20303A))) } } }; compose.onNodeWithText(text).assertIsDisplayed(); save(name) }
    @Test fun start() { compose.setContent { UltimateTheme { RoomStart(false, {}, {}, {}) } }; compose.onNodeWithText("This phone helps").assertIsDisplayed(); save("room-start") }
    @Test fun helping() { compose.setContent { UltimateTheme { RoomHelping(true, "Z Fold6", true, null, {}, {}, {}) { m -> Box(m.background(Color(0xFF20303A))) } } }; compose.onNodeWithText("Helping Z Fold6").assertIsDisplayed(); save("room-help") }
    @Test fun waiting() = page("room-alone", RoomTrack.State(others = listOf("Z Flip"), seesYou = true), "Open this on your other phone")
    @Test fun walking() = page("room-walk", RoomTrack.State(RoomTrack.Phase.Walk, listOf(helper), seesYou = true, walk = WalkSoFar(9f, 1.6f, 0.5f)), "Walk around")
    @Test fun resting() = page("room-on", on, "I can see you")
    @Test fun pointing() = page("room-point", on.copy(near = null, filling = 0f, pointing = "b", said = "Z Flip it is"), "Z Flip it is")
    @Test fun making() = page("room-make", on.copy(spots = emptyList(), near = null), "Hold your hand there: 3", 3)
    @Test fun whatItDoes() { compose.setContent { UltimateTheme { SpotDo({}) { _, _ -> } } }; compose.onNodeWithText("What should this spot do?").assertIsDisplayed() }

    /** A phone standing up straight has up at the top of its picture, whichever camera, whichever way it is turned. */
    @Test fun upIsUp() { val eps = 1e-6; fun near(a: P3, x: Double, y: Double, z: Double) = org.junit.Assert.assertTrue("$a", (a - P3(x, y, z)).length < eps)
        for (front in listOf(true, false)) { near(EyeLens.up(0f, 9.8f, 0f, android.view.Surface.ROTATION_0, front), 0.0, -1.0, 0.0); near(EyeLens.up(9.8f, 0f, 0f, android.view.Surface.ROTATION_90, front), 0.0, -1.0, 0.0); near(EyeLens.up(-9.8f, 0f, 0f, android.view.Surface.ROTATION_270, front), 0.0, -1.0, 0.0) }
        // Lying on its back, the front camera looks straight up and the back camera straight down.
        near(EyeLens.up(0f, 0f, 9.8f, android.view.Surface.ROTATION_0, true), 0.0, 0.0, 1.0); near(EyeLens.up(0f, 0f, 9.8f, android.view.Surface.ROTATION_0, false), 0.0, 0.0, -1.0) }
    @Test fun aHelperOnlyAnswersWhileItsPageIsOpen() { org.junit.Assert.assertThrows(IllegalStateException::class.java) { EyeHelp.answer("Fold", emptyMap()) }; EyeHelp.set(true); val l = EyeLook(50, P3(0.0, -1.0, 0.0), List(33) { EyeJoint(0.0, 0.0, 1.0, P3.ZERO) }); repeat(9) { EyeHelp.saw(EyeLook(50L + it, l.up, l.joints)) }
        val r = EyeHelp.answer("Fold", mapOf("since" to "53")); org.junit.Assert.assertEquals(listOf(54L, 55L, 56L, 57L, 58L), EyeWire.readAll(r["looks"]!!).map { it.at }); org.junit.Assert.assertTrue(r.values.sumOf { it.length } < 14_000); EyeHelp.set(false); org.junit.Assert.assertThrows(IllegalStateException::class.java) { EyeHelp.answer("Fold", emptyMap()) } }
}
