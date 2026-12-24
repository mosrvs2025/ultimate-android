package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.glow.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The charging light: every animation at three moments, and the page where you pick one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class GlowShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private fun save(name: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }

    @Test fun everyAnimation() {
        val colors = listOf(GlowColor.Ocean, GlowColor.Neon, GlowColor.Level, GlowColor.Rainbow, GlowColor.Sunset, GlowColor.Gold)
        compose.setContent { Row(Modifier.fillMaxSize().background(Color(0xFF05070B)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { GlowStyle.entries.forEachIndexed { i, s -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0.7f, 1.4f, 3.2f).forEach { t ->
            Box(Modifier.size(58.dp, 126.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF141A26))) { GlowStill(s, colors[i], 72, Modifier.fillMaxSize(), t, 9.dp) } } } } } }
        save("glow-styles")
    }

    @Test fun overAnApp() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1B2233))) { GlowScene(GlowChoice(), PlugFacts(64, true, "full in 48 min"), 40.dp) {} } } }
        compose.mainClock.advanceTimeBy(1_900); save("glow-plugged-in")
    }

    @Test fun pickOne() {
        val c = ApplicationProvider.getApplicationContext<UltimateApp>(); GlowChoice.save(c, GlowChoice())
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { GlowPage {} } }
        compose.mainClock.advanceTimeBy(1_600); save("glow-page")
        compose.onNodeWithText("Lightning").performClick(); compose.mainClock.advanceTimeBy(300)
        assertEquals(GlowStyle.Storm, GlowChoice.load(c).style); GlowChoice.save(c, GlowChoice())
    }
}
