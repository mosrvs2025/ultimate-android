package app.ultimate.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The report of a made-up drive: rate a warning, and see that nothing private is in it until it is added. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-night-xxhdpi")
class ReportShotsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun saysWhenInWords() {
        org.junit.Assert.assertEquals("1 min in · Seat belt reminder", sayWarning("+65000 ms | Warning · Seat belt reminder | rated wrong"))
        org.junit.Assert.assertEquals("At the start · Seat belt reminder", sayWarning("+900 ms | Warning · Seat belt reminder"))
        org.junit.Assert.assertEquals("1 h 5 min in · Too close", sayWarning("+3900000 ms | Warning · Too close"))
    }

    @Test fun rateAWarning() {
        val c = ApplicationProvider.getApplicationContext<UltimateApp>(); val f = ReviewLog.file(c, 1_000L).apply { parentFile!!.mkdirs() }
        val j = DriveJournal(); j.record(0, "Ultimate · test phone"); j.record(65_000, "Warning · Seat belt reminder · drive started"); j.record(610_000, "Warning · Too close to the car ahead"); f.writeText(j.render())
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF0B0F14))) { ReportReview(Trip(1_000L, 1_800_000L, 12_000.0, 1_500_000L, 200_000L, 20f, 3, 1, 0, 1, 0, 0, 0, emptyList())) {} } } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Right").fetchSemanticsNodes().size == 2 }
        compose.onAllNodesWithText("Right")[0].performClick()
        compose.waitUntil(5_000) { f.readText().contains("| rated right") }
        compose.waitForIdle()
        System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.resolve("drive-report.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }
        // What was chosen is remembered, and the other warning is untouched.
        assertTrue(f.readLines().count { it.contains("| rated") } == 1)
        f.delete()
    }
}
