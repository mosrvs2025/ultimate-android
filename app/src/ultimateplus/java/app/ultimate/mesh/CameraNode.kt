package app.ultimate.mesh

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.ultimate.mesh.home.CameraConfigStore
import app.ultimate.mesh.home.CameraController
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import app.ultimate.mesh.home.ViewerActivity
import app.ultimate.mesh.home.ViewerGate
import app.ultimate.mesh.home.ViewerGrants
import app.ultimate.mesh.home.NetworkPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * This phone as a camera (Octopus Home). One per process: it owns the [CameraController] and the list of viewers the owner approved.
 *
 * Arming happens only through [arm]: after the owner tapped Arm here, or when one of the owner's own phones that they allowed here
 * ("Can start this camera", [mayStart]) sends [Cmd.CAM_START]. It starts [CameraNodeService], which keeps the notification up and then asks
 * the controller to open the camera. Never boot, never a restart of the process, never an unapproved device (a test checks the host and the manifest). Anything a viewer sends goes through [gate].
 */
class CameraNode private constructor(private val app: Context) {
    /** The newest picture, for viewers that cannot do live video (see [CamFrames]). */
    val latest = CamFrames.Latest()
    val activity = ViewerActivity()
    val store: CameraConfigStore = PrefsCameraStore(app)
    val grants = ViewerGrants(PrefsCameraStore.grantsText(app), persist = { PrefsCameraStore.saveGrants(app, it) })

    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "camera-node").apply { isDaemon = true } }
    val controller: CameraController = CameraController(
        store, WebRtcCaptureSource(app, latest, ::watched), MeshCameraTransport(app, this), AndroidPowerLock(app), HandlerScheduler(), AndroidHealthSource(app),
        System::currentTimeMillis, executor = exec,
    )

    /** The whole state of the camera for the screen. */
    val status: StateFlow<CameraStatus> = controller.status
    private val _armed = MutableStateFlow(false)
    /** Whether the camera is on (armed and not failed). */
    val armed: StateFlow<Boolean> = _armed.asStateFlow()

    private val _pending = MutableStateFlow(0)
    private val _grants = MutableStateFlow(grants.all())
    /** Viewers, pending / approved / revoked, as the owner manages them on the camera screen. */
    val grantList: StateFlow<List<ViewerGrants.Grant>> = _grants.asStateFlow()
    val pendingCount: StateFlow<Int> = _pending.asStateFlow()

    private val _starters = MutableStateFlow(PrefsCameraStore.starters(app))
    /** Approved viewers the owner allowed to start this camera from their phone ("Can start this camera"). Set only by a tap on this phone. */
    val starters: StateFlow<Set<String>> = _starters.asStateFlow()

    /** Whether viewer [fingerprint] may start this camera: it must still be approved and the owner must have allowed it here. */
    fun mayStart(fingerprint: String): Boolean = fingerprint in _starters.value && grants.get(fingerprint)?.state == ViewerGrants.State.APPROVED

    /** The owner's switch on this phone. Removing a viewer also takes this away. */
    fun setMayStart(fingerprint: String, on: Boolean) {
        val next = if (on) _starters.value + fingerprint else _starters.value - fingerprint
        _starters.value = next; PrefsCameraStore.saveStarters(app, next)
    }

    /** The one door for viewer requests. [selfId] is this phone's mesh id (it is part of what a viewer signs). */
    fun gate(selfId: () -> String) = ViewerGate(grants, { controller.state.armed }, { controller.status.value.config.policy }, selfId, serving = { controller.state is CameraState.Live })

    init {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            var wasArmed = false
            controller.status.collect {
                _armed.value = it.state.armed
                // The mesh service's notification (and what it declares, e.g. the microphone) follows whether the camera is on, so tell it when that changes.
                if (it.state.armed != wasArmed) { wasArmed = it.state.armed; MeshManager.get(app).refreshNotification() }
            }
        }
        grants.addListener { _grants.value = grants.all(); _pending.value = grants.all().count { it.state == ViewerGrants.State.PENDING } }
        _pending.value = grants.all().count { it.state == ViewerGrants.State.PENDING }
        // Revoking a viewer ends its live call at once.
        grants.onRevoked = { fp -> CameraRtc.closeViewer(fp); activity.drop(fp); setMayStart(fp, false); _grants.value = grants.all() }
    }

    /** Someone asked for a picture just now. */
    fun noteViewer(key: String, name: String) = activity.note(key, name)

    /** Whether anyone has asked for a picture lately, so the camera can work hard only while it is being watched. */
    fun watched(): Boolean = activity.names().isNotEmpty()

    /** Names of everyone watching now (stills and live calls). */
    fun viewerNames(): List<String> = (activity.names() + CameraRtc.viewerNames()).distinct()

    /** Starts camera mode. Must be called while this app is on screen, after the owner tapped Arm. Returns false if Android refused to start the service. */
    fun arm(): Boolean {
        // Without the camera permission the service could not declare its type, and a service that was asked to run in the foreground and cannot kills the app. Never start it then.
        if (app.checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED || !CameraNodeService.notificationsUsable(app)) return false
        return runCatching { ContextCompat.startForegroundService(app, Intent(app, CameraNodeService::class.java).setAction(CameraNodeService.ACTION_START)) }.isSuccess
    }

    /** Stops camera mode: releases the camera, microphone, network and wake lock. */
    fun disarm() { controller.stop(); runCatching { app.startService(Intent(app, CameraNodeService::class.java).setAction(CameraNodeService.ACTION_STOP)) } }

    /** The owner stopped the mesh itself: the camera has no network to serve on, so it stops too (it does not quietly restart the mesh). */
    fun onMeshStoppedByOwner() { if (controller.state.armed) controller.stop() }

    companion object {
        @Volatile private var instance: CameraNode? = null
        fun get(context: Context): CameraNode = instance ?: synchronized(this) { instance ?: CameraNode(context.applicationContext).also { instance = it } }
        /** For tests that must start from a clean process. */
        internal fun reset() { instance = null }
    }
}
