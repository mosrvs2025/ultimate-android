package app.ultimate.mesh

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.home.ArmProblem
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import app.ultimate.mesh.home.ErrorKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The simple camera screens: the two big choices, and the camera phone before it is on (pairing first, then one Start button). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h900dp-xxhdpi")
class CamerasEasyUiTest {
    @get:Rule val compose = createComposeRule()

    private var started = 0; private var closed = 0
    private val actions = CameraPhoneActions(onStart = { started++ }, onStop = {}, onPaired = {}, onApprove = {}, onDeny = {}, onClose = { closed++ }, onSettings = {})

    @Test fun twoBigChoices() {
        var camera = 0; var watch = 0
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { MaterialTheme { CameraChoice(camOn = false, cameras = 2, onCamera = { camera++ }, onWatch = { watch++ }) } } }
        compose.onNodeWithText("2 cameras on").assertExists()
        compose.onNodeWithText("Use this phone as a camera").performClick()
        compose.onNodeWithText("Watch my cameras").performClick()
        assertEquals(1, camera); assertEquals(1, watch)
    }

    @Test fun notConnectedPhoneShowsHowToConnectAndStillOffersStart() {
        var shown = 0
        val a = CameraPhoneActions(onStart = { started++ }, onStop = {}, onPaired = {}, onApprove = {}, onDeny = {}, onClose = {}, onSettings = {}, onShowCode = { shown++ })
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { MaterialTheme { CameraPhoneScreen(CameraStatus(), emptyList(), emptyList(), LinkInfo(false, emptyList()), busy = null, a = a) } } }
        compose.onNodeWithText("Camera off").assertExists()
        compose.onNodeWithText(linkLine(LinkInfo(false, emptyList()))).assertExists()
        compose.onNodeWithText("Show my code").performClick()
        compose.onNodeWithText("Scan a code").assertExists()
        compose.onNodeWithText("Start camera").performClick()
        assertEquals(1, shown); assertEquals(1, started)
    }

    @Test fun connectedPhoneSaysWhoItIsConnectedTo() {
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { MaterialTheme { CameraPhoneScreen(CameraStatus(), emptyList(), emptyList(), LinkInfo(true, listOf("SM-F741U", "SM-F956U1")), busy = null, a = actions) } } }
        compose.onNodeWithText("Connected to SM-F741U, SM-F956U1").assertExists()
        compose.onNodeWithText("Start camera").assertExists()
    }

    @Test fun linkWords() {
        assertEquals("Waiting for your other phone: it needs this code (same Wi-Fi).", linkLine(LinkInfo(true, emptyList())))
        assertEquals("Connecting to Z Flip6…", linkLine(LinkInfo(true, listOf("A"), joining = "Connecting to Z Flip6…")))
    }

    @Test fun problemsAndFailuresAreShownInWords() {
        val st = CameraStatus(state = CameraState.Error("the camera was disconnected", ErrorKind.CAPTURE))
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { MaterialTheme { CameraPhoneScreen(st, emptyList(), listOf(ArmProblem.CAMERA_PERMISSION), LinkInfo(true, emptyList()), busy = "Joining your mesh…", a = actions) } } }
        compose.onNodeWithText("Camera stopped").assertExists()
        compose.onNodeWithText("It stopped: the camera was disconnected").assertExists()
        compose.onNodeWithText(ArmProblem.CAMERA_PERMISSION.message).assertExists()
        compose.onNodeWithText("Joining your mesh…").assertExists()
    }
}
