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
import app.ultimate.echo.*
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
import kotlin.math.abs

/** Teaching Echo, fed with made-up echoes of a hand that goes past a few times. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h860dp-night-xxhdpi")
class TeachEchoShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    @Test fun oneGesture() {
        val h = SonarHistory(); val teach = Teaching(h, null); val sight = Sight(); val r = java.util.Random(3); var t = 0L
        fun hand(m: Double?) { t += 43; val motion = FloatArray(280) { b -> val d = b * Sonar.M_PER_SAMPLE; r.nextFloat() * 2f + if (m != null && abs(d - m) < 0.05) (26 * (1 - abs(d - m) / 0.05)).toFloat() else if (m != null && d > m && d < m + 0.3) 4f else 0f }
            sight.add(SonarFrame(SonarTracker.Fix(0.0, m ?: Double.NaN, if (m == null) 1.0 else 17.0, 0.0, 40.0, motion, motion), null, null, null, FloatArray(8), false, 1f, false)); h.add(t, SonarFeatures.frame(m ?: Double.NaN, 0.0, 17.0, null, motion)) }
        fun swipe(near: Double) { for (i in -8..8) hand(near + 0.0045 * i * i); teach.take("swipe_left", t) }
        fun push() { for (i in 0..15) hand(0.55 - 0.025 * i); teach.take("push", t) }
        push(); push(); repeat(20) { hand(null) }; repeat(4) { swipe(0.2 + 0.02 * it); repeat(18) { hand(null) } }; for (i in -8..3) hand(0.24 + 0.0045 * i * i)
        compose.setContent { UltimateTheme { Surface { Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(12.dp)) {
            TeachBoard("Swipe left", "Sweep your open hand from right to left across the phone, then rest.", "1 of 4", 6, teach, "swipe_left", sight, "✓ Got it. Again", true) { Box(it.background(Color(0xFF3A4152))) } } } } }
        compose.onNodeWithText("4 of 6").assertIsDisplayed(); save("echo-teach")
    }

    @Test fun whatItKnows() {
        val m = GestureModel(listOf("swipe_left" to 6, "push" to 55, "pull" to 76, "swipe_up" to 3).flatMap { (l, c) -> List(c) { GestureModel.Sample(l, FloatArray(4)) } })
        compose.setContent { UltimateTheme { Surface { Column(Modifier.padding(16.dp)) { EchoKnows(m, mapOf("swipe_left" to 0.5, "push" to 0.93, "pull" to 0.96, "swipe_up" to 0.0)) } } } }
        compose.onNodeWithText("96% · 76").assertIsDisplayed(); save("echo-knows")
    }
}
