package app.ultimate.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.drive.DashCam
import app.ultimate.drive.DashState
import app.ultimate.drive.PopOutView
import app.ultimate.drive.RoadState
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The dash cam's floating window, with a drawn (synthetic) road. The checks always run; the picture only with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class DashPopOutShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    @After fun clear() { DashCam.frame.value = null }

    private fun road(): Bitmap {
        val b = Bitmap.createBitmap(360, 203, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF6F8FB0.toInt(); c.drawRect(0f, 0f, 360f, 95f, p)
        p.color = 0xFF3A3F45.toInt(); c.drawRect(0f, 95f, 360f, 203f, p)
        p.color = 0xFFE8E8E8.toInt(); p.strokeWidth = 4f
        c.drawLine(180f, 100f, 170f, 203f, p); c.drawLine(150f, 100f, 20f, 203f, p); c.drawLine(210f, 100f, 340f, 203f, p)
        p.color = 0xFF1E2A36.toInt(); c.drawRect(160f, 108f, 200f, 132f, p)
        return b
    }

    @Test fun floatingWindowShowsThePictureAndHowLongItHasRecorded() {
        DashCam.frame.value = road()
        val dash = DashState(recording = true, startedMs = System.currentTimeMillis() - 125_000)
        compose.mainClock.autoAdvance = false
        compose.setContent { Box(Modifier.size(256.dp, 144.dp)) { PopOutView(dash, RoadState()) } }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("REC 2:0", substring = true).assertExists()
        dir?.let {
            compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("dashcam-popout.png").path,
                roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
        }
    }

    @Test fun saysWhenTheCameraHasStopped() {
        compose.setContent { Box(Modifier.size(256.dp, 144.dp)) { PopOutView(DashState(), RoadState()) } }
        compose.onNodeWithText("Dash cam stopped").assertExists()
    }
}
