package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.CameraModeActions
import app.ultimate.mesh.CameraModeCard
import app.ultimate.mesh.HealthPanel
import app.ultimate.mesh.home.CameraConfig
import app.ultimate.mesh.home.CameraHealth
import app.ultimate.mesh.home.CameraQuality
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import app.ultimate.mesh.home.CaptureProfile
import app.ultimate.mesh.home.LinkQuality
import app.ultimate.mesh.home.RestoreNotice
import app.ultimate.mesh.home.ThermalLevel
import app.ultimate.mesh.home.ViewerGrants
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Octopus Home camera screens with made-up data: a rendering in a simulated phone, not a photo and not a real camera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h1150dp-notnight-xxhdpi")
class OctopusCameraShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private fun shoot(file: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        assumeTrue(dir != null)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFFFAFAFC)).padding(8.dp)) { content() } } }
        compose.mainClock.advanceTimeBy(1_000)
        val out = dir!!.apply { mkdirs() }.resolve(file)
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    private val health = CameraHealth(batteryPct = 74, charging = true, tempC = 33.8, thermal = ThermalLevel.NORMAL, link = LinkQuality.GOOD, uptimeMs = 3 * 3_600_000L + 12 * 60_000L,
        lastError = "router rebooted (recovered)", profile = CaptureProfile(640, 480, 20))
    private val grants = listOf(
        ViewerGrants.Grant("7F3A-91C2", "Z Flip 6", "k", ViewerGrants.State.APPROVED, 1, 2),
        ViewerGrants.Grant("0B44-D5E8", "Pixel 8", "k", ViewerGrants.State.PENDING, 1, 2),
    )

    @Test fun stopped() = shoot("octopus-camera-stopped.png") {
        CameraModeCard(CameraStatus(CameraState.Stopped, CameraConfig("Garage", CameraQuality.STANDARD), restore = RestoreNotice.Interrupted(1)), grants, emptyList(), "7F3A-91C2", CameraModeActions())
    }

    @Test fun armed() = shoot("octopus-camera-armed.png") {
        CameraModeCard(CameraStatus(CameraState.Live(listOf("Z Flip 6")), CameraConfig("Garage", CameraQuality.STANDARD), health), grants, emptyList(), "7F3A-91C2", CameraModeActions())
    }

    @Test fun healthWhileThrottled() = shoot("octopus-camera-health.png") {
        HealthPanel(health.copy(tempC = 43.6, thermal = ThermalLevel.HOT, link = LinkQuality.FAIR, profile = CaptureProfile(320, 240, 8), throttled = true))
    }
}
