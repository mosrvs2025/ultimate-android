package app.ultimate.shots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.CameraChoice
import app.ultimate.mesh.CameraPhoneActions
import app.ultimate.mesh.CameraPhoneScreen
import app.ultimate.mesh.home.CameraStatus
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

/** The simple camera screens, rendered in a simulated phone (no real camera). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h900dp-night-xxhdpi")
class EasyCamerasShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val a = CameraPhoneActions({}, {}, {}, {}, {}, {}, {})

    private fun shoot(file: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        assumeTrue(dir != null)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize()) { content() } } }
        compose.mainClock.advanceTimeBy(1_000)
        val out = dir!!.apply { mkdirs() }.resolve(file)
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    @Test fun choice() = shoot("cameras-choice.png") { Column { CameraChoice(camOn = false, cameras = 2, onCamera = {}, onWatch = {}) } }
    @Test fun unpaired() = shoot("cameras-unpaired.png") { CameraPhoneScreen(CameraStatus(), emptyList(), emptyList(), app.ultimate.mesh.LinkInfo(false, emptyList()), busy = null, a = a) }
    @Test fun ready() = shoot("cameras-ready.png") { CameraPhoneScreen(CameraStatus(), emptyList(), emptyList(), app.ultimate.mesh.LinkInfo(true, listOf("SM-F741U")), busy = null, a = a) }

    @Test fun remote() = shoot("mesh-remote.png") {
        val p = app.ultimate.mesh.MeshNode.Peer("p1", "SM-F741U", "192.168.1.20", 7000, 1.0, 0.0, 0.8, 0L, 259.0, 0,
            app.ultimate.mesh.DeviceProfile("SM-F741U", app.ultimate.mesh.Kind.entries.first(), setOf(app.ultimate.mesh.Cap.Camera, app.ultimate.mesh.Cap.Motion), lends = true, camOn = false))
        androidx.compose.foundation.layout.Column { app.ultimate.mesh.RemoteCard(p, app.ultimate.mesh.RemoteView(true, false, true, false, null), "connected via this Wi-Fi · 259 ms", "Bluetooth: in the same room",
            app.ultimate.mesh.RemoteActions({}, {}, {}, {}, {}, {}, {}, {})) }
    }

    private fun card(card: app.ultimate.mesh.home.EasyCameras.Card, asked: Boolean = false) = app.ultimate.mesh.DeviceCardView("p1", "Galaxy Z Flip6", "SM-F741U", card, null, asked)
    private val cardActions = app.ultimate.mesh.DeviceCardActions({}, {}, {}, {}, {}, {}, {})

    @Test fun myCameras() = shoot("my-cameras.png") {
        Column {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Text("My cameras", Modifier.weight(1f), style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                app.ultimate.mesh.AddDeviceButton({}, {})
            }
            app.ultimate.mesh.DeviceCard(card(app.ultimate.mesh.home.EasyCameras.Card.OFF), null, cardActions)
        }
    }

    @Test fun hub() = shoot("device-hub.png") {
        val p = app.ultimate.mesh.MeshNode.Peer("p1", "SM-F741U", "192.168.1.20", 7000, 1.0, 0.0, 0.75, 0L, 40.0, 0,
            app.ultimate.mesh.DeviceProfile("SM-F741U", app.ultimate.mesh.Kind.entries.first(), setOf(app.ultimate.mesh.Cap.Camera, app.ultimate.mesh.Cap.Motion), lends = true, camOn = false))
        app.ultimate.mesh.DeviceHub(p, app.ultimate.mesh.HubView("Galaxy Z Flip6", "Connected via this Wi-Fi · 40 ms", true, false, false, false, null, null, false, false, null,
            true, false, false, 75, "Bluetooth: in the same room", null, "Phone · Camera, Motion"),
            app.ultimate.mesh.HubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}))
    }

    @Test fun overviewRows() = shoot("mesh-overview.png") {
        Column {
            app.ultimate.mesh.DeviceRow("Galaxy Z Flip6", "Live · 75% · in the same room", alive = true, live = true) {}
            app.ultimate.mesh.DeviceRow("Desk cam", "Camera on · 52%", alive = true, live = false) {}
            app.ultimate.mesh.Accordion("More tools", "Add any screen · Map my devices · Away from home", open = false) {}
            app.ultimate.mesh.Accordion("Advanced", "Developer tools: share-work tests, add by address, log", open = true) {}
        }
    }
}
