package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.drive.AroundYou
import app.ultimate.drive.BlueprintSense
import app.ultimate.drive.Glyph
import app.ultimate.drive.SourceChip
import app.ultimate.drive.Tile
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

/** Blueprint's "Around you" panel with readings like the ones in the walkthrough. The tap test always runs; the picture only with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class BlueprintShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    @Test fun aroundYouExplainsEachReading() {
        val wave = List(40) { 9.81f + 0.12f * kotlin.math.sin(it / 3f) }
        val tiles = listOf(
            Tile(BlueprintSense.motion(BlueprintSense.spread(wave)), Glyph.Wave, wave),
            Tile(BlueprintSense.light(59f), Glyph.Glow),
            Tile(BlueprintSense.heading(42f), Glyph.Compass, 42f),
            Tile(BlueprintSense.tilt(0.4f, 6.5f, 7.2f), Glyph.Level, floatArrayOf(0.4f, 6.5f, 7.2f)),
            Tile(BlueprintSense.pressure(1002f, 0.02f), Glyph.Bars),
            Tile(BlueprintSense.magnetic(48f), Glyph.Gauge),
            Tile(BlueprintSense.gps(8f, 0.1f, 1), Glyph.Pin),
            Tile(BlueprintSense.bluetooth(12, -48), Glyph.Rings),
            Tile(BlueprintSense.wifi(listOf(2437 to -60, 5180 to -48, 5745 to -80, 5200 to -71)), Glyph.Rings),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF08111C)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Around you", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                AroundYou(tiles)
                Text("Sense more", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceChip("Location", "Found you · within 8 m", true, false, true) {}
                    SourceChip("Bluetooth", "12 devices nearby", true, false, true) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Dim").assertExists()
        compose.onNodeWithText("Facing north-east").assertExists()
        compose.onNodeWithContentDescription("Light: Dim, 59 lx. Tap for what this means.").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(BlueprintSense.light(59f).meaning).assertExists()
        dir?.let {
            compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("blueprint-around-you.png").path,
                roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
        }
    }
}
