package app.ultimate.mesh

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.home.EasyCameras
import app.ultimate.send.CamRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** My cameras: one card per connected phone, one state each, and the buttons that state needs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h900dp-xxhdpi")
class DeviceCardUiTest {
    @get:Rule val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private val a = DeviceCardActions(onOpen = { done += "open" }, onAsk = { done += "ask" }, onFlip = { done += "flip" }, onSnapshot = { done += "snap" },
        onStop = { done += "stop" }, onWatch = { done += "watch" }, onRename = { done += "rename" })
    private fun view(card: EasyCameras.Card, asked: Boolean = false, note: String? = null) = DeviceCardView("p1", "Galaxy Z Flip6", "SM-F741U", card, note, asked)
    private val frame = CamRegistry.Cam("mesh-p1", "Galaxy Z Flip6 · live", ByteArray(0), System.currentTimeMillis(), 1)

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { MaterialTheme { content() } } }
        compose.mainClock.advanceTimeBy(500)
    }

    @Test fun cameraOffShowsTheTwoStepsAndAsks() {
        show { DeviceCard(view(EasyCameras.Card.OFF), null, a) }
        compose.onNodeWithText("Camera off").assertExists()
        compose.onNodeWithText("1. Connected").assertExists()
        compose.onNodeWithText("2. Waiting for camera").assertExists()
        compose.onNodeWithText(EasyCameras.offCue("Galaxy Z Flip6", false)).assertExists()
        compose.onNodeWithText("Ask to start camera").performClick()
        assertEquals(listOf("ask"), done)
    }

    @Test fun afterAskingItSaysWhatToDoOverThere() {
        show { DeviceCard(view(EasyCameras.Card.OFF, asked = true), null, a) }
        compose.onNodeWithText(EasyCameras.offCue("Galaxy Z Flip6", true)).assertExists()
        compose.onNodeWithText("Ask again").assertExists()
    }

    @Test fun cameraOffKeepsTheLastPictureDimmed() {
        show { DeviceCard(view(EasyCameras.Card.OFF), frame, a) }
        // Once as the card's status, once over the dimmed picture.
        compose.onAllNodesWithText("Camera off").assertCountEquals(2)
        compose.onNodeWithText("1. Connected").assertDoesNotExist()
    }

    @Test fun liveHasFullScreenFlipSnapshotAndStop() {
        show { DeviceCard(view(EasyCameras.Card.LIVE), frame, a) }
        compose.onNodeWithText("LIVE").assertExists()
        compose.onNodeWithContentDescription("Full screen").performClick()
        compose.onNodeWithContentDescription("Flip camera").performClick()
        compose.onNodeWithContentDescription("Snapshot").performClick()
        compose.onNodeWithContentDescription("Stop watching").performClick()
        assertEquals(listOf("open", "flip", "snap", "stop"), done)
        compose.onNodeWithText("Ask to start camera").assertDoesNotExist()
    }

    @Test fun stoppedOffersWatchAndNotesShowOnTheCard() {
        show { DeviceCard(view(EasyCameras.Card.STOPPED, note = "Lost contact; trying again."), null, a) }
        compose.onNodeWithText("Lost contact; trying again.").assertExists()
        compose.onNodeWithText("Watch").performClick()
        assertEquals(listOf("watch"), done)
    }

    @Test fun renameFromTheCardMenu() {
        show { DeviceCard(view(EasyCameras.Card.LIVE), frame, a) }
        compose.onNodeWithContentDescription("More for Galaxy Z Flip6").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Rename").performClick()
        assertEquals(listOf("rename"), done)
    }

    @Test fun addDeviceHoldsThePairingButtons() {
        var shown = 0; var scanned = 0
        show { AddDeviceButton({ shown++ }, { scanned++ }) }
        compose.onNodeWithText("Add device").performClick(); compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Show my code").performClick(); compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Add device").performClick(); compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Scan a code").performClick()
        assertEquals(1, shown); assertEquals(1, scanned)
    }

    @Test fun theAskOnTheCameraPhoneStartsOnlyOnYourTap() {
        var started = 0; var later = 0
        show { CameraAskDialog("Galaxy Z Fold6", onStart = { started++ }, onNotNow = { later++ }) }
        compose.onNodeWithText("Use this phone as a camera?").assertExists()
        assertEquals(0, started)
        compose.onNodeWithText("Not now").performClick()
        compose.onNodeWithText("Start camera").performClick()
        assertEquals(1, started); assertEquals(1, later)
    }

    @Test fun anAskFromAnotherPhoneIsOnlyShownWhileFresh() {
        CamAsks.ask("Galaxy Z Fold6", now = 1_000)
        assertEquals("Galaxy Z Fold6", CamAsks.current(now = 1_000 + CamAsks.FRESH_MS - 1))
        assertEquals(null, CamAsks.current(now = 1_000 + CamAsks.FRESH_MS))
        CamAsks.pending.value = null
    }
}
