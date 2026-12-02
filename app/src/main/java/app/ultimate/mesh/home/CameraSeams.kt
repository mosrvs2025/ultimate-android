package app.ultimate.mesh.home

/**
 * Narrow interfaces between the camera's logic and the things that touch the world, so the same [CameraController] runs on a phone
 * (Camera2 + WebRTC + the mesh) and in JVM tests (simulated capture and transport).
 */

/** The camera (and microphone) hardware. [open] may fail asynchronously through [onFailure]; closing must always release everything. */
interface CaptureSource {
    val isOpen: Boolean
    /** Opens the camera at [profile]; the microphone only if [audio]. [onFailure] (message, permissionProblem) reports a later failure too. */
    fun open(profile: CaptureProfile, audio: Boolean, onFailure: (String, Boolean) -> Unit)
    /** Changes resolution / frame rate without closing (thermal throttling). */
    fun reconfigure(profile: CaptureProfile)
    fun close()
}

/** What the transport tells the controller. Called on any thread. */
interface TransportListener {
    fun onLinkUp()
    fun onLinkDown(reason: String)
    fun onViewers(names: List<String>)
}

/** The camera's network side: makes this phone reachable by its viewers while armed. [stop] must close every socket and call. */
interface CameraTransport {
    val isRunning: Boolean
    fun start(config: CameraConfig, listener: TransportListener)
    fun stop()
}

/** Keeps the CPU awake while the camera is armed (screen off). Held only between arming and stopping. */
interface PowerLock {
    val held: Boolean
    fun acquire()
    fun release()
}

/** Delayed work. Tests drive it by hand; Android uses a Handler. */
interface Scheduler {
    fun schedule(delayMs: Long, task: () -> Unit): Cancelable
    fun interface Cancelable { fun cancel() }
}

/** Reads the phone's state for the health display and the thermal governor. */
interface HealthSource {
    data class Reading(val batteryPct: Int?, val charging: Boolean?, val tempC: Double?, val thermalStatus: Int)
    fun read(): Reading
}

// ---- Seams for later phases: interfaces only, nothing implements them in 2.48.0 ----

/** Phase 3 (Octopus Hub): decides which device carries a camera's stream to a viewer (direct, or through one gateway). */
interface HubRouter {
    data class Route(val viaDeviceId: String?, val address: String)
    fun routeFor(cameraId: String, viewerId: String): Route?
}

/** Phase 4 (Sentinel): looks at frames and says when something happened. */
interface EventDetector {
    data class Event(val kind: String, val atMs: Long, val confidence: Double)
    fun onFrame(width: Int, height: Int, yPlane: ByteArray, atMs: Long): Event?
}

/** Phase 4: keeps short clips on the device. Nothing is recorded in 2.48.0. */
interface ClipRecorder {
    fun start(reason: String, atMs: Long)
    fun stop(atMs: Long)
}
