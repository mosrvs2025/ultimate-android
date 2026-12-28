package app.ultimate.shots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.ultimate.core.UltimateTheme
import app.ultimate.shift.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Teaching and playing back, with a made-up shift. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi", application = android.app.Application::class)
class FeelShotsTest {
    @get:Rule val compose = createComposeRule()
    private val r = Random(4); private val feels = mapOf("Pushing carts" to doubleArrayOf(0.1, -0.3, 0.6, -1.0, 0.7, 1.45, 0.0), "Walking" to doubleArrayOf(0.7, 0.4, -0.4, -0.8, 0.9, 1.85, 0.0), "Standing" to doubleArrayOf(-2.6, -2.5, -3.0, -3.2, 0.1, 0.0, 1.0))
    private fun some(what: String, from: Long, n: Int, turned: (Int) -> Double = { 0.0 }) = List(n) { i -> Look(from + i * 2_000L, DoubleArray(7) { k -> feels[what]!![k] + if (k < 5) (r.nextDouble() - 0.5) * 0.3 else 0.0 }, turned(i) + (r.nextDouble() - 0.5) * 6) }
    private val lessons = feels.keys.associateWith { some(it, 0, 29) }
    /** Out to the far end, and back with a row, eight times. */
    private val day = run { val out = ArrayList<Look>(); var t = 1_766_600_000_000L; fun go(w: String, n: Int, turn: (Int) -> Double = { 0.0 }) { out += some(w, t, n, turn); t += n * 2_000L }
        repeat(8) { k -> go("Walking", 40 + k * 3) { if (it == 20) 90.0 + k * 9 else 0.0 }; go("Standing", 12); go("Pushing carts", 45 + k * 3) { if (it < 4) 90.0 else if (it == 24) -80.0 else 0.0 }; go("Standing", 14) { if (it < 4) 90.0 else 0.0 } }; out }
    private fun save(n: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun show(body: @Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Surface { Column(Modifier.fillMaxWidth().padding(16.dp)) { body() } } } }; compose.mainClock.advanceTimeBy(500) }

    @Test fun again() { val f = Felts.of(day, lessons)!!; assertEquals("Pushing carts" to 8, f.runs.first { it.first == "Pushing carts" }); show { FeelReplay(Felts(f.story, f.path, f.runs.sortedByDescending { it.first == "Pushing carts" }), lessons.keys, false, 0.86f) }; compose.onNodeWithText("8 runs of pushing carts").assertExists(); save("feel-replay") }
    @Test fun teaching() { var got: String? = null; show { FeelTeach(FeelStore.State(), false, 0, {}, { got = it }, {}, {}) }; save("feel-start"); compose.onNodeWithText("Pushing carts").performClick(); compose.mainClock.advanceTimeBy(500); assertNull(got); compose.onNodeWithText("Teach it pushing carts").performClick(); assertEquals("Pushing carts", got) }
    @Test fun knows() { show { FeelTeach(FeelStore.State(lessons = lessons), true, 0, {}, {}, {}, {}) }; compose.onNodeWithText("Feel my shifts").assertExists(); save("feel-knows") }
    @Test fun during() { show { FeelTeach(FeelStore.State(teaching = "Walking", from = 10_000, to = 70_000), false, 34_000, {}, {}, {}, {}) }; compose.onNodeWithText("Keep going. It buzzes when it's done.").assertExists(); save("feel-lesson") }
    @Test fun kept() { val dir = File(System.getProperty("java.io.tmpdir"), "feel-${System.nanoTime()}"); val s = FeelStore(dir); s.learn("Walking", lessons["Walking"]!!); s.add(5, day.take(20)); s.add(5, day.drop(20)); val again = FeelStore(dir); assertEquals(29, again.state.value.lessons["Walking"]!!.size); assertEquals(day.size, again.looks(5).size); again.remove(5); assertTrue(again.looks(5).isEmpty()); repeat(34) { again.add(1_000L + it, day.take(1)) }; assertEquals(FeelStore.KEEP, dir.listFiles { f -> f.name.startsWith("shift-") }!!.size) }
}
