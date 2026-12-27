package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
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
import app.ultimate.air.*
import app.ultimate.health.*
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

/** Racing your best set, with made-up bodies. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h860dp-night-xxhdpi")
class GhostShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    private val B = BodyPose
    private fun body(at: Float, d: Float): BodyPose { val p = MutableList(33) { Triple(0f, 0f, 0f) }; fun set(i: Int, x: Float, y: Float) { p[i] = Triple(at + x, y, 0.9f) }; val y = 0.12f * d
        set(B.L_SHOULDER, 0.09f, 0.38f + y); set(B.R_SHOULDER, -0.09f, 0.38f + y); set(B.L_ELBOW, 0.15f, 0.47f + y * 0.7f); set(B.R_ELBOW, -0.15f, 0.47f + y * 0.7f); set(B.L_WRIST, 0.05f, 0.44f + y); set(B.R_WRIST, -0.05f, 0.44f + y)
        set(B.L_HIP, 0.06f, 0.58f + y); set(B.R_HIP, -0.06f, 0.58f + y); set(B.L_KNEE, 0.07f + 0.06f * d, 0.73f + y * 0.3f); set(B.R_KNEE, -0.07f - 0.06f * d, 0.73f + y * 0.3f); set(B.L_ANKLE, 0.07f, 0.88f); set(B.R_ANKLE, -0.07f, 0.88f); return BodyPose(p, 0) }
    @Test fun besideYou() {
        val r = GhostRecorder(Exercise.SQUAT, 0); for (t in 0L..8_000 step 40) r.sample(t, body(0.5f, ((1 - kotlin.math.cos(t / 2_000.0 * 2 * Math.PI)) / 2).toFloat()), false); (1..4).forEach { r.rep(it * 2_000L, 0.95f) }; val g = r.done("a", 0, 8_000); val you = body(0.34f, 0.25f)
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color.Black)) { val pic = Modifier.align(androidx.compose.ui.Alignment.Center).aspectRatio(Stand.WIDE); Box(pic.background(Color(0xFF26323A)))
            GhostLayer(g, 5_000, Stand.of(you, false), pic); androidx.compose.foundation.Canvas(pic) { B.BONES.forEach { (a, b) -> val p = you.at(a, false); val q = you.at(b, false); if (p != null && q != null) drawLine(Color(0xFF3DDC97), androidx.compose.ui.geometry.Offset(p.first * size.width, p.second * size.height), androidx.compose.ui.geometry.Offset(q.first * size.width, q.second * size.height), 7f) } }
            Column(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 60.dp)) { GapPill("1 ahead"); GapPill("2 behind"); GapPill("Level") } } } }
        compose.onNodeWithText("1 ahead").assertIsDisplayed(); save("ghost-beside")
    }
    @Test fun whatThereIsToRace() {
        val g = Ghost("a", Exercise.PUSH_UP, 0, 41_000, List(18) { Ghost.Rep((it + 1) * 2_200L, 0.9f) }, "")
        compose.setContent { UltimateTheme { Surface { Column(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) { GhostLine(g) {}; GhostLine(null) {} } } } }; compose.onNodeWithText("You're up against your best: 18 in 0:39.").assertIsDisplayed(); save("ghost-line")
    }
}
