package app.ultimate.room

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Being led to a thing, over a made-up room: no camera, no real place. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h860dp-night-xxhdpi")
class FindShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    /** A phone at eye height looking along -z and a little down. */
    private val view = FloatArray(16).also { m -> val p = Math.toRadians(12.0); val c = Math.cos(p).toFloat(); val s = Math.sin(p).toFloat(); m[0] = 1f; m[5] = c; m[9] = -s; m[6] = s; m[10] = c; m[13] = -1.4f * c; m[14] = -1.4f * s; m[15] = 1f }
    private val proj = FloatArray(16).also { it[0] = 2.1f; it[5] = 0.95f; it[10] = -1f; it[11] = -1f; it[14] = -0.2f }
    private var found = 0; private var gone = 0

    private fun show(name: String, f: Finding, v: FloatArray? = view) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF4A4038), Color(0xFF77695A), Color(0xFF3B332C))))) { FindLayer(f, v, proj, {}, {}, { found++ }, { gone++ }) } } }
        compose.mainClock.advanceTimeBy(600); save(name)
    }
    private fun lead(at: P3, sure: Boolean = true): Finding { val way = List(14) { k -> P3(at.x * k / 14f + 0.5f * Math.sin(k * Math.PI / 14).toFloat(), 0f, at.z * k / 14f) }; return Finding("backpack", "the bedroom", at, Guide.aim(view, at), way = if (sure) way else emptyList()) }

    @Test fun thatWay() { assertEquals(1.4f, Guide.eye(view).y, 0.001f); show("find-ahead", lead(P3(-0.3f, 0.4f, -3.4f))); compose.onNodeWithText("Straight ahead").assertIsDisplayed(); compose.onNodeWithText("About 5 steps").assertIsDisplayed()
        compose.onNodeWithText("Found it").performClick(); compose.onNodeWithText("It's not there").performClick(); assertEquals(1 to 1, found to gone) }
    @Test fun turnRound() { show("find-side", lead(P3(3f, 0.4f, -0.5f), false)); compose.onNodeWithText("To your right").assertIsDisplayed() }
    @Test fun atYourFeet() { show("find-low", lead(P3(0.1f, 0.1f, -0.9f), false)); compose.onNodeWithText("Straight ahead").assertIsDisplayed() }
    @Test @Config(qualifiers = "w352dp-h800dp-night-xxhdpi") fun whereAreWe() { show("find-start", Finding("backpack", "the bedroom", seen = 0.4f)); compose.onNodeWithText("Look slowly around the bedroom").assertIsDisplayed(); compose.onNodeWithText("Found it").assertDoesNotExist() }
    @Test fun lost() { show("find-lost", lead(P3(0f, 0.4f, -3f)).copy(aim = null, lead = null, lost = true), null); compose.onNodeWithText("Hold on, I lost my place").assertIsDisplayed() }
}
