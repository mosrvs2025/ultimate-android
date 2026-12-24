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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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
        val colors = listOf(GlowColor.Ocean, GlowColor.Ocean, GlowColor.Neon, GlowColor.Level, GlowColor.Rainbow, GlowColor.Sunset, GlowColor.Gold)
        compose.setContent { Row(Modifier.fillMaxSize().background(Color(0xFF05070B)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { GlowStyle.entries.forEachIndexed { i, s -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0.7f, 1.4f, 3.2f).forEach { t ->
            Box(Modifier.size(49.dp, 106.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF141A26))) { GlowStill(s, colors[i], 72, Modifier.fillMaxSize(), t, 9.dp) } } } } } }
        save("glow-styles")
    }

    /** Electric from the first moment to the last, at the size of a real screen. */
    @Test fun electric() {
        compose.setContent { Column(Modifier.fillMaxSize().background(Color(0xFF05070B)).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0.12f, 0.3f, 0.44f, 0.6f, 0.9f, 1.34f, 2f, 3f, 4.6f).chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { t ->
            Box(Modifier.size(121.dp, 262.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF141A26))) { GlowStill(GlowStyle.Electric, GlowColor.Ocean, 72, Modifier.fillMaxSize(), t, 14.dp) } } } } } }
        save("glow-electric")
    }

    @Test fun tapThePillToChangeIt() {
        compose.mainClock.autoAdvance = false; var tapped = 0
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1B2233))) { GlowScene(GlowChoice(), PlugFacts(64, false, "full in 48 min"), 40.dp, onPill = { tapped++ }) {} } } }
        compose.onNodeWithText("64%", substring = true).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(1_900); save("glow-plugged-in")
        compose.onNodeWithText("64%", substring = true).performClick(); assertEquals(1, tapped)
    }

    @Test fun pickOne() {
        val c = ApplicationProvider.getApplicationContext<UltimateApp>(); GlowChoice.save(c, GlowChoice())
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { GlowPage {} } }
        compose.mainClock.advanceTimeBy(1_600); save("glow-page")
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText("Lightning")) or (hasClickAction() and hasText("Lightning"))).performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(300)
        assertEquals(GlowStyle.Storm, GlowChoice.load(c).style); GlowChoice.save(c, GlowChoice())
    }
}
