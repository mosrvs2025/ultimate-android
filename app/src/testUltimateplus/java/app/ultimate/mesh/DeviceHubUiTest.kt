package app.ultimate.mesh

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.home.CameraQuality
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One device, everything in one place: camera, controls, talk, sensors; each button shows what is on over there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h900dp-xxhdpi")
class DeviceHubUiTest {
    @get:Rule val compose = createComposeRule()

    private fun peer(camOn: Boolean) = MeshNode.Peer("p1", "SM-F741U", "192.168.1.20", 7000, 1.0, 0.0, 0.75, 0L, 40.0, 0,
        DeviceProfile("SM-F741U", Kind.entries.first(), setOf(Cap.Camera, Cap.Motion), lends = true, camOn = camOn))
    private fun view(camOn: Boolean, watching: Boolean = false, recording: Boolean = false, torch: Boolean = false) = HubView("Galaxy Z Flip6", "Connected via this Wi-Fi · 40 ms", true,
        camOn, watching, false, null, CameraQuality.STANDARD, false, false, null, torch, false, recording, 75, "Bluetooth: in the same room", null, "Phone · Camera, Motion")
    private val done = mutableListOf<String>()
    private val a = HubActions(onClose = { done += "close" }, onRename = { done += "rename" }, onWatch = { done += "watch:$it" }, onAskCamera = { done += "ask" },
        onStopCamera = { done += "stopcam" }, onQuality = { done += "q:$it" }, onMute = { done += "mute:$it" }, onFlip = { done += "flip" }, onSnapshot = { done += "snap" },
        onTorch = { done += "torch:$it" }, onRing = { done += "ring:$it" }, onSay = {}, onClip = {}, onRange = { done += "range" }, onRecord = { done += "rec:$it" })

    private fun show(p: MeshNode.Peer, v: HubView) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { MaterialTheme { DeviceHub(p, v, a) } } }
        compose.mainClock.advanceTimeBy(500)
    }

    @Test fun cameraOffAsksAndExplainsWhyThereIsNoRemoteStart() {
        show(peer(false), view(false))
        compose.onNodeWithText("Ask to start camera").performClick()
        compose.onNodeWithText("Only someone at Galaxy Z Flip6 can start its camera", substring = true).assertExists()
        assertEquals(listOf("ask"), done)
    }

    @Test fun watchingShowsQualityAndPlayerControlsAndCanStopTheOtherCamera() {
        show(peer(true), view(true, watching = true))
        compose.onNodeWithText("High").performClick()
        compose.onNodeWithContentDescription("Mute sound").performClick()
        compose.onNodeWithContentDescription("Flip camera").performClick()
        compose.onNodeWithText("Stop its camera").performClick()
        assertEquals(listOf("q:HIGH", "mute:true", "flip", "stopcam"), done)
    }

    @Test fun controlsShowWhatIsOnAndToggleIt() {
        show(peer(true), view(true, torch = true))
        compose.onNodeWithText("Flashlight on").performScrollTo().performClick()
        compose.onNodeWithText("Ring it").performScrollTo().performClick()
        assertEquals(listOf("torch:false", "ring:true"), done)
    }

    @Test fun aRecordingInProgressShowsOnItsButtonAndStops() {
        show(peer(true), view(true, recording = true))
        compose.onNodeWithText("Recording… Stop").performScrollTo().performClick()
        compose.onNodeWithText("Battery 75%").performScrollTo().assertExists()
        assertEquals(listOf("rec:false"), done)
    }
}
