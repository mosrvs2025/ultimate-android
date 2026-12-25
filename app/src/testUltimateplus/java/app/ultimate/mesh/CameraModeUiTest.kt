package app.ultimate.mesh

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.home.ArmMarker
import app.ultimate.mesh.home.ArmProblem
import app.ultimate.mesh.home.CameraConfig
import app.ultimate.mesh.home.CameraHealth
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import app.ultimate.mesh.home.CaptureProfile
import app.ultimate.mesh.home.ErrorKind
import app.ultimate.mesh.home.LinkQuality
import app.ultimate.mesh.home.NetworkPolicy
import app.ultimate.mesh.home.RestoreNotice
import app.ultimate.mesh.home.ThermalLevel
import app.ultimate.mesh.home.ViewerGrants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The camera screen's arming UI (first launch, denial, re-arm notice, armed, approvals) and the service's shape, in a simulated Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h1500dp-xxhdpi")
class CameraModeUiTest {
    @get:Rule val compose = createComposeRule()

    private fun show(status: CameraStatus, grants: List<ViewerGrants.Grant> = emptyList(), problems: List<ArmProblem> = emptyList(), actions: CameraModeActions = CameraModeActions()) {
        compose.setContent {
            UltimateTheme { MaterialTheme { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) { CameraModeCard(status, grants, problems, "A1B2-C3D4", actions) } } }
        }
    }

    @Test fun firstLaunchIsStoppedWithSoundOffAndOffersOnlyArm() {
        var armed = 0
        show(CameraStatus(), actions = CameraModeActions(onArm = { armed++ }))
        compose.onNodeWithText("Stopped").assertExists()
        compose.onNodeWithText("Arm camera").assertExists()
        compose.onNodeWithText("Stop camera").assertDoesNotExist()
        compose.onNodeWithText("Off (default): the microphone is never opened.").assertExists()
        compose.onNodeWithText("Nobody is watching right now.").assertDoesNotExist()
        assertEquals("nothing arms until the tap", 0, armed)
        compose.onNodeWithText("Arm camera").performClick()
        assertEquals(1, armed)
    }

    @Test fun awayFromHomeIsOffUntilTheOwnerSwitchesItOnHere() {
        val asked = mutableListOf<Boolean>(); show(CameraStatus(), actions = CameraModeActions(onAway = { asked += it }))
        compose.onNodeWithText("Off (default): only devices on this Wi-Fi can watch.", substring = true).assertExists()
        compose.onNodeWithContentDescription("Away from home too").performClick(); assertEquals(listOf(true), asked)
    }

    @Test fun awayFromHomeCannotChangeWhileTheCameraIsOn() {
        show(CameraStatus(CameraState.Live(), CameraConfig(policy = NetworkPolicy.PRIVATE_NETWORK)))
        compose.onNodeWithText("can also watch over your Tailscale", substring = true).assertExists(); compose.onNodeWithContentDescription("Away from home too").assertIsNotEnabled()
    }

    @Test fun deniedPermissionsAreExplainedAndNothingLooksArmed() {
        show(CameraStatus(), problems = listOf(ArmProblem.CAMERA_PERMISSION, ArmProblem.NOTIFICATIONS_BLOCKED))
        compose.onNodeWithText(ArmProblem.CAMERA_PERMISSION.message).assertExists()
        compose.onNodeWithText(ArmProblem.NOTIFICATIONS_BLOCKED.message).assertExists()
        compose.onNodeWithText("Stopped").assertExists(); compose.onNodeWithText("Stop camera").assertDoesNotExist()
    }

    @Test fun afterACrashOrRebootTheScreenSaysTheCameraWasStoppedAndOffersReArm() {
        var armed = 0
        show(CameraStatus(restore = RestoreNotice.Interrupted(5)), actions = CameraModeActions(onArm = { armed++ }))
        compose.onNodeWithText("Camera was stopped", substring = true).assertExists()
        compose.onNodeWithText("Re-arm").performClick()
        assertEquals(1, armed)
    }

    @Test fun anErrorIsShownAndTheOwnerCanArmAgain() {
        show(CameraStatus(CameraState.Error("Camera permission is off", ErrorKind.PERMISSION)))
        compose.onNodeWithText("Camera stopped: Camera permission is off").assertExists()
        compose.onNodeWithText("Arm camera again").assertExists()
    }

    @Test fun armedShowsStopHealthAndViewers_andSettingsAreLocked() {
        var stopped = 0
        val health = CameraHealth(81, true, 36.5, ThermalLevel.WARM, LinkQuality.GOOD, 3_725_000, "router rebooted", CaptureProfile(640, 480, 20))
        show(CameraStatus(CameraState.Live(listOf("Z Flip 6")), CameraConfig("Garage"), health), actions = CameraModeActions(onStop = { stopped++ }))
        compose.onNodeWithText("Live").assertExists()
        compose.onNodeWithText("Z Flip 6 is watching.").assertExists()
        compose.onNodeWithText("81% · charging").assertExists(); compose.onNodeWithText("36.5 °C · warm").assertExists(); compose.onNodeWithText("1 h 2 min").assertExists()
        compose.onNodeWithText("router rebooted").assertExists(); compose.onNodeWithText("640×480 at 20 fps").assertExists()
        compose.onNodeWithText("Arm camera").assertDoesNotExist()
        compose.onNodeWithText("Standard").assertIsNotEnabled()
        compose.onNodeWithText("Stop camera").performClick()
        assertEquals(1, stopped)
    }

    @Test fun throttlingIsSaidOutLoud() {
        show(CameraStatus(CameraState.Live(), health = CameraHealth(thermal = ThermalLevel.HOT, profile = CaptureProfile(320, 240, 8), throttled = true)))
        compose.onNodeWithText("320×240 at 8 fps (lowered: the phone is warm)").assertExists()
    }

    @Test fun reconnectingAndOfflineAreDistinct() {
        show(CameraStatus(CameraState.Reconnecting(2, 0, "wifi glitch")))
        compose.onNodeWithText("Reconnecting").assertExists(); compose.onNodeWithText("Lost the link (wifi glitch). Trying again, try 2.").assertExists()
    }

    @Test fun offlineSaysItIsWaitingForTheNetwork() {
        show(CameraStatus(CameraState.Offline(0)))
        compose.onNodeWithText("Offline").assertExists(); compose.onNodeWithText("No Wi-Fi.", substring = true).assertExists()
    }

    @Test fun onlyTheOwnerApprovesAndRemovesViewers() {
        val approved = mutableListOf<String>(); val removed = mutableListOf<String>()
        val g = listOf(
            ViewerGrants.Grant("AAAA-1111", "Z Flip 6", "k", ViewerGrants.State.PENDING, 1, 2),
            ViewerGrants.Grant("BBBB-2222", "Pixel 8", "k", ViewerGrants.State.APPROVED, 1, 2),
        )
        show(CameraStatus(), g, actions = CameraModeActions(onApprove = { approved += it }, onRevoke = { removed += it }))
        compose.onNodeWithText("AAAA-1111 · waiting for your approval").assertExists()
        compose.onNodeWithText("Approve").performClick(); compose.onNodeWithText("Remove").performClick()
        assertEquals(listOf("AAAA-1111"), approved); assertEquals(listOf("BBBB-2222"), removed)
        compose.onNodeWithText("This phone's viewer code: A1B2-C3D4").assertExists()
    }

    @Test fun healthLineForViewers() {
        assertEquals("battery 81% (charging) · 36 °C · warm · link good · up 1 h 2 min · last problem: x",
            cameraHealthLine(CameraHealth(81, true, 36.4, ThermalLevel.WARM, LinkQuality.GOOD, 3_725_000, "x")))
        assertEquals(null, cameraHealthLine(null))
    }

    // ---- the service and the process ----

    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun serviceDeclaresCameraAndIsNotExportedAndNothingAtBootStartsIt() {
        val info = app.packageManager.getServiceInfo(ComponentName(app, CameraNodeService::class.java), 0)
        assertFalse(info.exported)
        assertFalse("only this app can open the start screen", app.packageManager.getActivityInfo(ComponentName(app, CameraArmActivity::class.java), 0).exported)
        assertTrue(info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA != 0)
        val boot = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0).map { it.activityInfo.name }
        assertTrue(boot.toString(), boot.none { it.contains("Camera", ignoreCase = true) })
    }

    @Test fun microphoneTypeIsDeclaredOnlyWhileSoundIsOn() {
        val camera = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA; val mic = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        assertEquals(camera, CameraNodeService.foregroundTypes(false))
        assertEquals(camera or mic, CameraNodeService.foregroundTypes(true))
    }

    @Test fun cameraModeIsOffOnFirstLaunchAndTheStoredMarkerNeverArmsIt() {
        CameraNode.reset()
        val prefs = app.getSharedPreferences("octopus_home", android.content.Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("armed", true).putLong("armedSince", 123).commit()   // the app died while armed
        val node = CameraNode.get(app)
        assertEquals(CameraState.Stopped, node.controller.state)
        assertFalse(node.armed.value)
        assertEquals(RestoreNotice.Interrupted(123), node.status.value.restore)
        assertFalse(node.controller.status.value.config.audio)
        assertEquals(ArmMarker(true, 123), node.store.loadMarker())   // only a notice; it is still just a note
    }

    @Test fun aSystemRestartOfTheServiceWithNoIntentDoesNotArm() {
        CameraNode.reset()
        val c = Robolectric.buildService(CameraNodeService::class.java).create()
        val result = c.get().onStartCommand(null, 0, 1)
        assertEquals(android.app.Service.START_NOT_STICKY, result)
        assertEquals(CameraState.Stopped, CameraNode.get(app).controller.state)
    }

    @Test fun startingTheServiceWithoutCameraPermissionDoesNotArmOrOpenAnything() {
        CameraNode.reset()
        val c = Robolectric.buildService(CameraNodeService::class.java).create()
        c.get().onStartCommand(Intent(CameraNodeService.ACTION_START), 0, 1)
        assertEquals(CameraState.Stopped, CameraNode.get(app).controller.state)
        assertFalse(CameraNode.get(app).armed.value)
    }

    // ---- what the services really declare when they start ----

    private fun grant(vararg p: String) = org.robolectric.Shadows.shadowOf(app).grantPermissions(*p)

    private fun startCameraService(audio: Boolean): CameraNodeService {
        CameraNode.reset()
        CameraNode.get(app).controller.updateConfig { it.copy(audio = audio) }
        val service = Robolectric.buildService(CameraNodeService::class.java).create().get()
        service.onStartCommand(Intent(CameraNodeService.ACTION_START), 0, 1)
        return service
    }

    private fun startMeshService(): MeshService {
        val service = Robolectric.buildService(MeshService::class.java).create().get()
        service.onStartCommand(Intent(), 0, 1)
        return service
    }

    /** The foreground-service type the service passed to startForeground (Robolectric records it but exposes it only through its private field). */
    private fun typeOf(service: android.app.Service): Int =
        org.robolectric.shadows.ShadowService::class.java.getDeclaredField("foregroundServiceType").apply { isAccessible = true }.getInt(org.robolectric.Shadows.shadowOf(service))
    private val mic = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
    private val cam = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA

    @Test fun theCameraServiceStartsInTheForegroundWithoutTheMicrophoneTypeWhileSoundIsOff() {
        grant(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)   // the microphone was allowed for some other tool: that must not matter
        val service = startCameraService(audio = false)
        assertEquals(cam, typeOf(service) and (cam or mic)); assertTrue(org.robolectric.Shadows.shadowOf(service).lastForegroundNotification != null)
        service.onDestroy()
    }

    @Test fun theCameraServiceDeclaresTheMicrophoneOnlyWhenSoundIsOn() {
        grant(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
        val service = startCameraService(audio = true)
        assertEquals(cam or mic, typeOf(service) and (cam or mic))
        service.onDestroy()
    }

    @Test fun theMeshServiceStartedForAnArmedCameraWithSoundOffNeverDeclaresTheMicrophone() {
        grant(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
        val camera = startCameraService(audio = false)
        val deadline = System.currentTimeMillis() + 5_000   // the controller handles Arm on its own thread
        while (!CameraNode.get(app).controller.state.armed && System.currentTimeMillis() < deadline) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertTrue("the camera is on (state ${CameraNode.get(app).controller.state})", CameraNode.get(app).controller.state.armed)
        val mesh = startMeshService()
        assertEquals("camera mode is on with sound off: no microphone type, though the permission is granted", 0, typeOf(mesh) and mic)
        assertTrue(typeOf(mesh) and ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE != 0)
        mesh.onDestroy(); camera.onDestroy()
    }

    @Test fun theMeshServiceKeepsItsMicrophoneTypeForTheOwnersOtherToolsAndForCameraSound() {
        grant(android.Manifest.permission.RECORD_AUDIO)
        CameraNode.reset()
        val idle = startMeshService()
        assertEquals("no camera on: the mesh's own ranging keeps working as before", mic, typeOf(idle) and mic)
        idle.onDestroy()
        grant(android.Manifest.permission.CAMERA)
        val camera = startCameraService(audio = true)
        val mesh = startMeshService()
        assertEquals("camera on with sound on", mic, typeOf(mesh) and mic)
        mesh.onDestroy(); camera.onDestroy()
    }

    @Test fun meshServiceForegroundTypeRules() {
        val cd = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        assertEquals(cd or mic, MeshService.foregroundType(34, micGranted = true, cameraArmed = false, cameraSoundOn = false))
        assertEquals(cd, MeshService.foregroundType(34, micGranted = true, cameraArmed = true, cameraSoundOn = false))
        assertEquals(cd or mic, MeshService.foregroundType(34, micGranted = true, cameraArmed = true, cameraSoundOn = true))
        assertEquals(cd, MeshService.foregroundType(34, micGranted = false, cameraArmed = true, cameraSoundOn = true))
        assertEquals(cd, MeshService.foregroundType(34, micGranted = false, cameraArmed = false, cameraSoundOn = false))
    }

    @Test fun armingWithoutTheCameraPermissionNeverStartsTheService() {
        CameraNode.reset()
        assertFalse(CameraNode.get(app).arm())
        assertEquals("no service was started, so none can be left waiting for its notification", null, org.robolectric.Shadows.shadowOf(app).nextStartedService)
        grant(android.Manifest.permission.CAMERA)
        assertTrue(CameraNode.get(app).arm())
        assertEquals(CameraNodeService::class.java.name, org.robolectric.Shadows.shadowOf(app).nextStartedService.component!!.className)
    }

    @Test fun cameraModeCannotRunWhereItsNotificationIsSwitchedOff() {
        CameraNode.reset()
        grant(android.Manifest.permission.CAMERA)
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("camera-node", "Camera mode", android.app.NotificationManager.IMPORTANCE_NONE))
        assertFalse(CameraNodeService.notificationsUsable(app))
        assertFalse("not even offered the Arm", CameraNode.get(app).arm())
        val service = Robolectric.buildService(CameraNodeService::class.java).create().get()
        service.onStartCommand(Intent(CameraNodeService.ACTION_START), 0, 1)
        assertEquals("the camera never opened", CameraState.Stopped, CameraNode.get(app).controller.state)
        assertEquals(0, CameraNode.get(app).controller.status.value.session)
    }
}
