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
import app.ultimate.air.*
import app.ultimate.watch.HandLook
import app.ultimate.watch.TeachTapsPage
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

/** The finger tap lesson, with a made-up hand. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h860dp-night-xxhdpi")
class TeachTapsShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    private val hand = run { val p = Array(21) { 0.5f to 0.86f }; val len = listOf(0.26f, 0.4f, 0.44f, 0.4f, 0.32f); for (f in 0..4) for (j in 0..3) { val a = Math.toRadians((-58 + f * 24).toDouble()); val r = 0.2f + (len[f] * (j / 3f)); p[f * 4 + 1 + j] = (0.5f + (r * kotlin.math.sin(a)).toFloat() * 1.1f) to (0.86f - (r * kotlin.math.cos(a)).toFloat()) }; p.toList() }
    private fun page(name: String, v: TapCourseView, open: Boolean = true, look: HandLook? = HandLook(hand, 0.75f, 0), text: String) {
        compose.setContent { UltimateTheme { TeachTapsPage(v, false, true, open, look, true, null, {}, {}, {}, {}, {}, {}) { Box(Modifier.fillMaxSize().background(Color(0xFF20303A))) } } }; compose.onNodeWithText(text).assertIsDisplayed(); save(name) }
    private fun counts(vararg n: Int) = Finger.entries.zip(n.toList()).toMap()
    @Test fun tapping() = page("taps-lesson", TapCourseView(TapCourse.Stage.Taps, Finger.Middle, counts(10, 9, 4, 6, 7), 0, emptySet()), text = "Middle finger")
    @Test fun theWatchFirst() = page("taps-watch", TapCourseView(TapCourse.Stage.Taps, Finger.Thumb, counts(0, 0, 0, 0, 0), 0, emptySet()), open = false, look = null, text = "Open Finger taps on your watch")
    @Test fun movingAround() = page("taps-moving", TapCourseView(TapCourse.Stage.Moving, null, counts(10, 10, 10, 10, 10), 4, emptySet()), text = "Now move around")
    @Test fun howItDid() = page("taps-result", TapCourseView(TapCourse.Stage.Done, null, counts(10, 10, 10, 10, 10), 10, emptySet(), Finger.entries.zip(listOf(10 to 10, 9 to 10, 8 to 10, 5 to 10, 9 to 10)).toMap()), text = "Your watch knows 4 of 5")
}
