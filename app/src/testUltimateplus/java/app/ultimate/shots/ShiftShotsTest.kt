package app.ultimate.shots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import app.ultimate.core.UltimateTheme
import app.ultimate.shift.Shift
import app.ultimate.shift.ShiftMath
import app.ultimate.shift.ShiftScreen
import app.ultimate.shift.Shifts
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

/** A made-up shift. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi", application = android.app.Application::class)
class ShiftShotsTest {
    @get:Rule val compose = createComposeRule()
    private val c = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val dir = System.getProperty("screenshots.dir")?.let(::File)
    private fun save(n: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun run(ms: Long) { compose.waitForIdle(); compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
    private fun made(start: Long, scale: Float): Shift { val m = ShiftMath.MIN; var s = Shift(start, until = start + 480 * m)
        for ((job, at, pace) in listOf(Triple("Sweeps", 0, 44), Triple("Carts", 55, 92), Triple("Break", 150, 2), Triple("Carts", 180, 86), Triple("Sweeps", 240, 48))) s = ShiftMath.on(s, job, start + at * m)
        for (i in 0 until 285) { val p = when { i < 55 -> 44; i < 150 -> 92; i < 180 -> 2; i < 240 -> 86; else -> 48 }; s = ShiftMath.add(s, start + i * m, start + i * m + 1000, (p * scale * (0.75f + 0.5f * ((i * 37 % 19) / 19f))).toInt()) }
        return s }

    @Test fun aShift() {
        shadow(); compose.mainClock.autoAdvance = false; val start = 1_766_600_000_000L; var now = start
        val all = Shifts(c, File(c.cacheDir, "shot-${System.nanoTime()}.json")) { now }
        for (d in 3 downTo 1) { val s = made(start - d * 86_400_000L, 0.8f + 0.05f * d); now = s.start; all.begin(); all.change { s }; now += 285 * ShiftMath.MIN; all.finish() }
        compose.setContent { UltimateTheme { ShiftScreen(all, {}, start + 285 * ShiftMath.MIN) } }; run(500); save("shift-start"); compose.onNodeWithText("Start my shift").assertExists()
        now = start; all.begin(); all.change { made(start, 1f) }; now = start + 285 * ShiftMath.MIN; run(1_500); save("shift"); compose.onNodeWithText("On Sweeps").assertExists()
        compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, bottom * 0.8f), androidx.compose.ui.geometry.Offset(centerX, bottom * 0.3f), 500) }; run(900); save("shift-hours"); compose.onAllNodesWithText("Nothing")[0].performClick(); run(300); assertEquals(1, all.now.value!!.plan.size)
        compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, bottom * 0.3f), androidx.compose.ui.geometry.Offset(centerX, bottom * 0.95f), 200) }; run(900)
        compose.onAllNodesWithText("Break")[0].performClick(); run(800); assertEquals("Break", all.now.value!!.job); compose.onNodeWithText("On Break").assertExists()
        repeat(3) { compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, bottom * 0.85f), androidx.compose.ui.geometry.Offset(centerX, bottom * 0.2f), 300) }; run(900) }; save("shift-more")
    }
    private fun shadow() { org.robolectric.Shadows.shadowOf(c).grantPermissions(android.Manifest.permission.ACTIVITY_RECOGNITION); org.robolectric.Shadows.shadowOf(c.getSystemService(android.hardware.SensorManager::class.java)).addSensor(org.robolectric.shadows.ShadowSensor.newInstance(android.hardware.Sensor.TYPE_STEP_COUNTER)) }
}
