package app.ultimate.mesh.home

/**
 * Simulated camera, network, clock and power for CI: no hardware, no sockets, no real time. A [SimulatedCaptureSource] counts how often it
 * was opened and closed and whether the "microphone" is open; a [SimulatedCameraTransport] is the camera's network link, which a test can
 * make fail, drop, or lose its network, and which records every attempt to start it.
 */
class SimClock(var now: Long = 1_000_000L)

class ManualScheduler(private val clock: SimClock) : Scheduler {
    private class Task(val at: Long, val run: () -> Unit) : Scheduler.Cancelable { var cancelled = false; override fun cancel() { cancelled = true } }
    private val tasks = ArrayList<Task>()
    val pending: Int get() = tasks.count { !it.cancelled }

    override fun schedule(delayMs: Long, task: () -> Unit): Scheduler.Cancelable = Task(clock.now + delayMs, task).also { tasks += it }

    /** Moves time forward, running every due task in order. */
    fun advance(ms: Long) {
        val end = clock.now + ms
        while (true) {
            val next = tasks.filter { !it.cancelled && it.at <= end }.minByOrNull { it.at } ?: break
            tasks.remove(next)
            clock.now = maxOf(clock.now, next.at)
            next.run()
        }
        clock.now = end
        tasks.removeAll { it.cancelled }
    }
}

class SimNetwork { @Volatile var up = true }

class SimulatedCaptureSource : CaptureSource {
    var opens = 0; private set
    var closes = 0; private set
    var micOpen = false; private set
    var profile: CaptureProfile? = null; private set
    val reconfigures = ArrayList<CaptureProfile>()
    var failOpenWith: CaptureException? = null
    private var onFail: (String, Boolean) -> Unit = { _, _ -> }
    /** Frames a test pumped through; a closed source ignores them, as a released camera would. */
    var framesDelivered = 0; private set
    override var isOpen = false; private set

    override fun open(profile: CaptureProfile, audio: Boolean, onFailure: (String, Boolean) -> Unit) {
        failOpenWith?.let { throw it }
        opens++; isOpen = true; micOpen = audio; this.profile = profile; onFail = onFailure
    }
    override fun reconfigure(profile: CaptureProfile) { if (isOpen) { this.profile = profile; reconfigures += profile } }
    override fun close() { if (isOpen) closes++; isOpen = false; micOpen = false; profile = null }
    fun pumpFrame() { if (isOpen) framesDelivered++ }
    /** The camera dies while running (another app took it, permission revoked in Settings). */
    fun fail(message: String, permission: Boolean = false) = onFail(message, permission)
}

class SimulatedCameraTransport(private val clock: SimClock, private val network: SimNetwork = SimNetwork()) : CameraTransport {
    override var isRunning = false; private set
    val startTimes = ArrayList<Long>()
    var stops = 0; private set
    /** Number of upcoming start attempts that will fail even with a network. */
    var failNext = 0
    private var listener: TransportListener? = null
    private val viewers = LinkedHashSet<String>()
    /** Open "sockets": 1 while the link is up, 0 otherwise. A released camera must show 0. */
    val openSockets: Int get() = if (isRunning) 1 else 0

    override fun start(config: CameraConfig, listener: TransportListener) {
        startTimes += clock.now
        this.listener = listener
        when {
            !network.up -> listener.onLinkDown("no network")
            failNext > 0 -> { failNext--; listener.onLinkDown("simulated link failure") }
            else -> { isRunning = true; listener.onLinkUp() }
        }
    }

    override fun stop() { if (isRunning) stops++; isRunning = false; viewers.clear() }

    fun dropLink(reason: String = "simulated drop") { isRunning = false; viewers.clear(); listener?.onLinkDown(reason) }
    fun viewerJoins(name: String) { if (isRunning) { viewers += name; listener?.onViewers(viewers.toList()) } }
    fun viewerLeaves(name: String) { if (isRunning) { viewers -= name; listener?.onViewers(viewers.toList()) } }
}

class FakePower : PowerLock {
    override var held = false; private set
    var acquires = 0; private set
    override fun acquire() { held = true; acquires++ }
    override fun release() { held = false }
}

class FakeHealth(var reading: HealthSource.Reading = HealthSource.Reading(80, true, 30.0, 0)) : HealthSource {
    override fun read() = reading
}

/** A whole simulated camera phone: build one, drive it, and build another over the same [store] to model a restarted process. */
class SimPhone(val store: CameraConfigStore = MemoryCameraConfigStore(), val clock: SimClock = SimClock(), jitterless: Boolean = true) {
    val network = SimNetwork()
    val scheduler = ManualScheduler(clock)
    val capture = SimulatedCaptureSource()
    val transport = SimulatedCameraTransport(clock, network)
    val power = FakePower()
    val health = FakeHealth()
    val controller = CameraController(
        store, capture, transport, power, scheduler, health, { clock.now },
        backoff = if (jitterless) Backoff(random = { 0.0 }) else Backoff(),
    )
    fun setNetwork(up: Boolean) { network.up = up; controller.onNetwork(up) }
    fun advance(ms: Long) = scheduler.advance(ms)
    /** Everything the hardware, the network and the power manager hold; all zero/false means the camera is fully released. */
    val released: Boolean get() = !capture.isOpen && !capture.micOpen && !transport.isRunning && transport.openSockets == 0 && !power.held && scheduler.pending == 0
}
