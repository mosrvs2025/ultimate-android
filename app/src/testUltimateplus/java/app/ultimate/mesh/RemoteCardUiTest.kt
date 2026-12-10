package app.ultimate.mesh

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The device remote: buttons that reflect what is on over there, and toggle it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h900dp-xxhdpi")
class RemoteCardUiTest {
    @get:Rule val compose = createComposeRule()

    private fun peer(lends: Boolean = true, camOn: Boolean = false) = MeshNode.Peer("p1", "SM-F741U", "192.168.1.20", 7000, 1.0, 0.0, 0.8, 0L, 259.0, 0,
        DeviceProfile("SM-F741U", Kind.entries.first(), setOf(Cap.Camera, Cap.Motion), lends = lends, camOn = camOn))
    private val torches = mutableListOf<Boolean>(); private val rings = mutableListOf<Boolean>(); private var asked = 0; private var watched = 0
    private val a = RemoteActions(onWatch = { watched++ }, onAskCamera = { asked++ }, onTorch = { torches += it }, onRing = { rings += it }, onSay = {}, onClip = {}, onRange = {}, onRecord = {})

    private fun show(p: MeshNode.Peer, v: RemoteView) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { MaterialTheme { RemoteCard(p, v, "connected via this Wi-Fi · 259 ms", null, a) } } }
        compose.mainClock.advanceTimeBy(500)
    }

    @Test fun flashlightShowsItIsOnAndTurnsOffWithTheSameButton() {
        show(peer(), RemoteView(alive = true, watching = false, torchLit = true, ringing = false, picture = null))
        compose.onNodeWithText("Flashlight on").performClick()
        assertEquals(listOf(false), torches)
    }

    @Test fun flashlightOffTurnsOn() {
        show(peer(), RemoteView(true, false, false, false, null))
        compose.onNodeWithText("Flashlight").performClick()
        compose.onNodeWithText("Ring it").performClick()
        assertEquals(listOf(true), torches); assertEquals(listOf(true), rings)
    }

    @Test fun cameraOffOffersToAskAndOnOffersToView() {
        show(peer(camOn = false), RemoteView(true, false, false, false, null))
        compose.onNodeWithText("Ask to start camera").performClick()
        assertEquals(1, asked)
    }

    @Test fun cameraOnIsViewedInTheCard() {
        show(peer(camOn = true), RemoteView(true, true, false, false, null))
        compose.onNodeWithText("Hide camera").assertExists()
        compose.onNodeWithText("Connecting to its camera…").assertExists()
    }

    @Test fun aPhoneThatDoesNotLendSaysHowAndDisablesItsControls() {
        show(peer(lends = false), RemoteView(true, false, false, false, null))
        compose.onNodeWithText("Flashlight").assertIsNotEnabled()
        compose.onNodeWithText("Ring it").assertIsNotEnabled()
        compose.onNodeWithText("Lend this phone", substring = true).assertExists()
        compose.onNodeWithText("Send clipboard").assertExists()
    }
}
