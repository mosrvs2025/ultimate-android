package app.ultimate.mesh.home

import kotlin.math.min
import kotlin.math.pow

/**
 * Exponential backoff with jitter, bounded: the delay for attempt 1 is about [baseMs], doubles each time, and never exceeds [capMs].
 * Jitter only ever shortens a delay (to between `1 - jitter` and 1 times the plain value), so the cap is a hard bound and a camera
 * that lost Wi-Fi never waits longer than [capMs] to try again. [random] is injected so tests are exact.
 */
class Backoff(val baseMs: Long = 1_000, val capMs: Long = 30_000, val jitter: Double = 0.25, private val random: () -> Double = Math::random) {
    init { require(baseMs > 0 && capMs >= baseMs && jitter in 0.0..1.0) }

    /** The wait before retry number [attempt] (1 is the first retry). */
    fun delayMs(attempt: Int): Long {
        val n = (attempt.coerceAtLeast(1) - 1).coerceAtMost(40)
        val plain = min(capMs.toDouble(), baseMs * 2.0.pow(n))
        return (plain * (1.0 - jitter * random().coerceIn(0.0, 1.0))).toLong().coerceIn(1, capMs)
    }
}

/**
 * What a camera is doing, as the owner sees it. Exactly one of these is true at any moment:
 *  - [Stopped]: not capturing, nothing open, nothing listening for it. The only state a restart or a crash leaves it in.
 *  - [Starting]: the owner armed it; the camera (and microphone, if wanted) and the link are being opened.
 *  - [Live]: armed, capturing and reachable on the network ([viewers] names who is watching right now).
 *  - [Reconnecting]: armed and capturing, but the link failed while the network is there; trying again with backoff.
 *  - [Offline]: armed and capturing, but the phone has no network at all; waits for it to come back (no point retrying).
 *  - [Error]: could not capture (permission taken away, camera busy or broken). Everything is released; the owner must re-arm.
 */
sealed interface CameraState {
    data object Stopped : CameraState
    data object Starting : CameraState
    data class Live(val viewers: List<String> = emptyList()) : CameraState
    data class Reconnecting(val attempt: Int, val retryAtMs: Long, val reason: String) : CameraState
    data class Offline(val sinceMs: Long) : CameraState
    data class Error(val message: String, val kind: ErrorKind) : CameraState

    /** Whether the camera is (or is about to be) open: what the notification and the wake lock follow. */
    val armed: Boolean get() = this !is Stopped && this !is Error
    val label: String get() = when (this) {
        Stopped -> "Stopped"; Starting -> "Starting"; is Live -> "Live"; is Reconnecting -> "Reconnecting"; is Offline -> "Offline"; is Error -> "Error"
    }
}

enum class ErrorKind { PERMISSION, CAPTURE, OTHER }

/** Things that can happen to a camera. Only [Arm] and [Stop] come from the owner touching this phone's screen or notification; nothing a viewer sends maps to either. */
sealed interface CameraEvent {
    /** The owner tapped Arm on this phone. */
    data object Arm : CameraEvent
    /** The owner tapped Stop (screen or notification), or the app is shutting the camera down for good. */
    data object Stop : CameraEvent
    data object CaptureOpened : CameraEvent
    data class CaptureFailed(val message: String, val permission: Boolean = false) : CameraEvent
    data object LinkUp : CameraEvent
    data class LinkDown(val reason: String) : CameraEvent
    data object NetworkLost : CameraEvent
    data object NetworkAvailable : CameraEvent
    data class Viewers(val names: List<String>) : CameraEvent
    /** Time passing; makes a due retry happen. */
    data object Tick : CameraEvent
}

/** What the machine asks its owner to do. The machine itself touches nothing. */
sealed interface CameraEffect {
    data object OpenCapture : CameraEffect
    data object CloseCapture : CameraEffect
    data object StartLink : CameraEffect
    data object StopLink : CameraEffect
    data object AcquireWakeLock : CameraEffect
    data object ReleaseWakeLock : CameraEffect
    data class PersistArmed(val armed: Boolean) : CameraEffect
}

/**
 * The camera's life as a pure reducer: `handle(event, now)` returns the effects to carry out and updates [state]. No clock, no
 * threads, no Android, so every path (arming, losing Wi-Fi, backing off, giving up on a broken camera, stopping) is unit-tested.
 *
 * Rules that the tests pin down:
 *  - [CameraEvent.Arm] is the only way out of [CameraState.Stopped] or [CameraState.Error]; link, network and viewer events never start a camera.
 *  - Every way out of an armed state other than staying armed ([CameraEvent.Stop], a capture failure) closes the camera, closes the link,
 *    releases the wake lock and records that the camera is not armed.
 *  - Link failures retry forever while armed, each wait bounded by [Backoff]; losing the network entirely waits for it instead of retrying,
 *    and its return retries at once (so a 30-second outage is over as soon as Wi-Fi is back).
 */
class CameraStateMachine(private val backoff: Backoff = Backoff()) {
    @Volatile var state: CameraState = CameraState.Stopped; private set
    /** Consecutive failed link attempts since the link was last up. */
    var failures = 0; private set
    private var networkUp = true
    private var captureOpen = false
    private var attemptInFlight = false
    private var viewers: List<String> = emptyList()

    private fun shutdown(): List<CameraEffect> {
        captureOpen = false; attemptInFlight = false; failures = 0; viewers = emptyList()
        return listOf(CameraEffect.StopLink, CameraEffect.CloseCapture, CameraEffect.ReleaseWakeLock, CameraEffect.PersistArmed(false))
    }

    private fun startAttempt(): List<CameraEffect> { attemptInFlight = true; return listOf(CameraEffect.StartLink) }

    fun handle(event: CameraEvent, now: Long): List<CameraEffect> {
        // Facts about the network are tracked in every state, so arming later starts from the truth.
        if (event is CameraEvent.NetworkLost) networkUp = false
        if (event is CameraEvent.NetworkAvailable) networkUp = true
        val s = state
        return when (s) {
            CameraState.Stopped, is CameraState.Error -> when (event) {
                CameraEvent.Arm -> { state = CameraState.Starting; failures = 0; listOf(CameraEffect.AcquireWakeLock, CameraEffect.PersistArmed(true), CameraEffect.OpenCapture) }
                CameraEvent.Stop -> { state = CameraState.Stopped; emptyList() }
                else -> emptyList()   // a link, network or viewer event never starts anything
            }
            else -> armed(s, event, now)
        }
    }

    private fun armed(s: CameraState, event: CameraEvent, now: Long): List<CameraEffect> = when (event) {
        CameraEvent.Arm -> emptyList()
        CameraEvent.Stop -> { state = CameraState.Stopped; shutdown() }
        is CameraEvent.CaptureFailed -> {
            state = CameraState.Error(event.message, if (event.permission) ErrorKind.PERMISSION else ErrorKind.CAPTURE); shutdown()
        }
        CameraEvent.CaptureOpened -> {
            captureOpen = true
            when {
                s !is CameraState.Starting -> emptyList()
                !networkUp -> { state = CameraState.Offline(now); emptyList() }
                else -> startAttempt()
            }
        }
        CameraEvent.LinkUp -> {
            // Only the answer to an attempt that is still being waited for counts. A LinkUp that was queued before the network was lost (or a repeat) is stale:
            // acting on it would call a stopped link "Live" and leave the camera deaf.
            if (captureOpen && attemptInFlight && (s is CameraState.Starting || s is CameraState.Reconnecting)) { attemptInFlight = false; failures = 0; state = CameraState.Live(viewers) }
            emptyList()
        }
        is CameraEvent.LinkDown -> when {
            s is CameraState.Offline || !captureOpen && s is CameraState.Starting -> emptyList()
            s is CameraState.Reconnecting && !attemptInFlight -> emptyList()   // already backing off: a late report of the failure we already know about
            else -> {
                attemptInFlight = false; failures++; viewers = emptyList()
                state = CameraState.Reconnecting(failures, now + backoff.delayMs(failures), event.reason)
                listOf(CameraEffect.StopLink)
            }
        }
        CameraEvent.NetworkLost -> when {
            s is CameraState.Starting && !captureOpen -> emptyList()
            s is CameraState.Offline -> emptyList()
            else -> { attemptInFlight = false; viewers = emptyList(); state = CameraState.Offline(now); listOf(CameraEffect.StopLink) }
        }
        CameraEvent.NetworkAvailable -> when (s) {
            is CameraState.Offline -> { failures = 0; state = CameraState.Reconnecting(1, now, "network is back"); startAttempt() }
            // Wi-Fi came back while a retry was waiting: no reason to wait out the rest of the delay.
            is CameraState.Reconnecting -> if (attemptInFlight) emptyList() else { state = s.copy(retryAtMs = now); startAttempt() }
            else -> emptyList()
        }
        is CameraEvent.Viewers -> { viewers = event.names; if (s is CameraState.Live) state = CameraState.Live(viewers); emptyList() }
        CameraEvent.Tick -> if (s is CameraState.Reconnecting && !attemptInFlight && now >= s.retryAtMs) startAttempt() else emptyList()
    }
}
