package app.ultimate.mesh.home

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Thrown by [CaptureSource.open] when the camera cannot be opened; [permission] says the cause is a missing permission. */
class CaptureException(message: String, val permission: Boolean = false) : Exception(message)

/** Everything the camera screen and the notification show, in one value. */
data class CameraStatus(
    val state: CameraState = CameraState.Stopped,
    val config: CameraConfig = CameraConfig(),
    val health: CameraHealth = CameraHealth(),
    val restore: RestoreNotice = RestoreNotice.None,
    /** Which Arm this state belongs to (see [CameraController.arm]): lets a service tell a leftover state from an earlier run from the current one. */
    val session: Int = 0,
) {
    val viewers: List<String> get() = (state as? CameraState.Live)?.viewers.orEmpty()
}

/**
 * Runs one camera: owns the [CameraStateMachine] and carries out what it asks, against whatever [CaptureSource] and [CameraTransport]
 * it was given (real or simulated). It is the only place that arms or stops the camera, and the only ways in are [arm] and [stop],
 * which a screen or a notification button calls; the transport can only report link and viewer facts, never ask for the camera.
 *
 * Nothing here starts by itself: constructing a controller leaves the camera [CameraState.Stopped] whatever the stored [ArmMarker] says
 * (the marker is only turned into a [RestoreNotice]), so a new process or a restarted phone never reopens a camera.
 *
 * Events are queued and handled one at a time, so a transport that calls back from inside `start` cannot re-enter.
 */
class CameraController(
    private val store: CameraConfigStore,
    private val capture: CaptureSource,
    private val transport: CameraTransport,
    private val power: PowerLock,
    private val scheduler: Scheduler,
    private val healthSource: HealthSource,
    private val clock: () -> Long,
    backoff: Backoff = Backoff(),
    private val governor: ThermalGovernor = ThermalGovernor(),
    private val tickMs: Long = 1_000,
    /** Where events are processed. Tests run them inline; the app uses one background thread so opening the camera never blocks the screen. */
    private val executor: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() },
) : TransportListener {
    private val machine = CameraStateMachine(backoff)
    private val quality = LinkQualityTracker()
    private val lock = Any()
    private val queue = ArrayDeque<CameraEvent>()
    private var draining = false
    private var ticker: Scheduler.Cancelable? = null
    private var armedAt = 0L
    private var lastError: String? = null
    @Volatile private var currentProfile: CaptureProfile? = null
    @Volatile private var config = store.load()
    private var requestedSessions = 0
    private var stateSession = 0

    private val _status = MutableStateFlow(snapshot())
    val status: StateFlow<CameraStatus> = _status

    val state: CameraState get() = machine.state

    // ---- the owner's two actions ----

    /**
     * The owner tapped Arm on this phone. Ignored while already armed. Returns this request's session number, taken at once (before the camera
     * thread gets to it): every [CameraStatus] published for this run has `session >=` it, so older statuses (such as an Error from the run before) can be told apart.
     */
    fun arm(): Int { val n = synchronized(lock) { ++requestedSessions }; post(CameraEvent.Arm); return n }

    /** The owner tapped Stop. Releases the camera, the microphone, the network and the wake lock before it returns (unless called from inside a transport callback). */
    fun stop() = post(CameraEvent.Stop)

    /** Stops and waits (up to [timeoutMs]) until everything has been released. For a service being destroyed. Never call from the controller's own executor. */
    fun stopAndWait(timeoutMs: Long): Boolean {
        post(CameraEvent.Stop)
        val done = java.util.concurrent.CountDownLatch(1)
        executor.execute { done.countDown() }
        return done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    // ---- facts from the phone and the transport ----

    fun onNetwork(up: Boolean) = post(if (up) CameraEvent.NetworkAvailable else CameraEvent.NetworkLost)
    override fun onLinkUp() = post(CameraEvent.LinkUp)
    override fun onLinkDown(reason: String) = post(CameraEvent.LinkDown(reason))
    override fun onViewers(names: List<String>) = post(CameraEvent.Viewers(names))

    /** Saves new settings. Refused (false) while the camera is armed: stop first, so the microphone and quality never change under a viewer. */
    fun updateConfig(update: (CameraConfig) -> CameraConfig): Boolean {
        synchronized(lock) {
            if (machine.state.armed) return false
            config = update(config).let { CameraConfig.decode(it.encode()) }   // sanitised the same way a stored one is
            store.save(config)
        }
        publish()
        return true
    }

    /**
     * Changes only the picture quality, also while the camera runs (a viewer fixing a blurry picture). Unlike [updateConfig] this is
     * allowed while armed: quality changes what is already shared, never whether sound or the camera is on.
     */
    fun setQuality(q: CameraQuality) {
        synchronized(lock) { config = config.copy(quality = q); store.save(config) }
        executor.execute {
            if (capture.isOpen) { val p = synchronized(lock) { governor.profile(q) }; runCatching { capture.reconfigure(p) }; synchronized(lock) { currentProfile = p } }
            publish()
        }
    }

    // ---- internals ----

    private fun post(e: CameraEvent) {
        synchronized(lock) { queue.addLast(e) }
        executor.execute(::drain)
    }

    private fun drain() {
        synchronized(lock) { if (draining) return; draining = true }
        while (true) {
            val ev = synchronized(lock) { queue.removeFirstOrNull().also { if (it == null) draining = false } } ?: return
            try { process(ev) } catch (t: Throwable) { lastError = (t.message ?: t.javaClass.simpleName).take(CameraHealth.MAX_ERROR) }
        }
    }

    private fun process(ev: CameraEvent) {
        val now = clock()
        val before = machine.state
        val effects = synchronized(lock) { machine.handle(ev, now) }
        val after = machine.state
        if (after is CameraState.Error) lastError = after.message
        if (after is CameraState.Reconnecting && before !is CameraState.Reconnecting) { lastError = (after.reason).take(CameraHealth.MAX_ERROR); quality.noteDrop(now) }
        if (ev is CameraEvent.Arm && before !is CameraState.Starting && after is CameraState.Starting) { armedAt = now; lastError = null; quality.reset(); synchronized(lock) { stateSession = requestedSessions } }
        // Say "Starting" before the (slow, blocking) camera open, so nobody sees the old state while it happens.
        if (effects.contains(CameraEffect.OpenCapture)) publish()
        for (fx in effects) run(fx, now)
        if (ev is CameraEvent.Tick) onTick()
        publish()
    }

    private fun run(fx: CameraEffect, now: Long) {
        when (fx) {
            CameraEffect.AcquireWakeLock -> { power.acquire(); startTicker() }
            CameraEffect.ReleaseWakeLock -> { stopTicker(); power.release() }
            is CameraEffect.PersistArmed -> store.saveMarker(ArmMarker(fx.armed, if (fx.armed) now else 0))
            CameraEffect.OpenCapture -> {
                val profile = governor.profile(config.quality)
                try { capture.open(profile, config.audio) { msg, perm -> post(CameraEvent.CaptureFailed(msg, perm)) }; synchronized(lock) { currentProfile = profile }; post(CameraEvent.CaptureOpened) }
                catch (e: CaptureException) { runCatching { capture.close() }; post(CameraEvent.CaptureFailed(e.message ?: "the camera would not open", e.permission)) }
                catch (e: Exception) { runCatching { capture.close() }; post(CameraEvent.CaptureFailed(e.message ?: "the camera would not open")) }
            }
            CameraEffect.CloseCapture -> { runCatching { capture.close() }; synchronized(lock) { currentProfile = null } }
            CameraEffect.StartLink -> try { transport.start(config, this) } catch (e: Exception) { post(CameraEvent.LinkDown(e.message ?: "could not start the link")) }
            CameraEffect.StopLink -> runCatching { transport.stop() }
        }
    }

    private fun startTicker() { stopTicker(); ticker = scheduler.schedule(tickMs, ::tick) }
    private fun stopTicker() { ticker?.cancel(); ticker = null }

    /** Called by the scheduler, on whatever thread it uses (the main thread in the app): it only queues. Everything else happens on [executor]. */
    private fun tick() = post(CameraEvent.Tick)

    /** One second of an armed camera, on the executor: schedule the next, and follow the phone's temperature. */
    private fun onTick() {
        if (!machine.state.armed) return
        stopTicker(); ticker = scheduler.schedule(tickMs, ::tick)
        // Thermal throttling: change the capture only when the level changes.
        val r = runCatching { healthSource.read() }.getOrNull()
        if (r != null) {
            val before = governor.level
            synchronized(lock) { governor.update(r.thermalStatus, r.tempC, clock()) }
            if (governor.level != before && capture.isOpen) { val p = governor.profile(config.quality); runCatching { capture.reconfigure(p) }; synchronized(lock) { currentProfile = p } }
        }
    }

    private fun snapshot(): CameraStatus {
        val now = clock()
        val st = machine.state
        val r = if (st.armed) runCatching { healthSource.read() }.getOrNull() else null
        val health = CameraHealth(
            batteryPct = r?.batteryPct, charging = r?.charging, tempC = r?.tempC,
            thermal = ThermalLevel.ofStatus(r?.thermalStatus ?: 0).let { if (governor.level >= 2) ThermalLevel.CRITICAL else if (governor.level == 1 && it < ThermalLevel.HOT) ThermalLevel.HOT else it },
            link = quality.quality(st, now), uptimeMs = if (st.armed) now - armedAt else 0, lastError = lastError,
            profile = if (st.armed) currentProfile else null, throttled = st.armed && governor.level > 0,
        )
        return CameraStatus(st, config, health, CameraRestore.notice(store.loadMarker(), st.armed), stateSession)
    }

    /** Whoever calls (the camera thread, the screen), statuses go out whole and in order. */
    private fun publish() { synchronized(lock) { _status.value = snapshot() } }

    /** For the screen on opening: refreshes the restore notice and health. */
    fun refresh() = publish()
}
