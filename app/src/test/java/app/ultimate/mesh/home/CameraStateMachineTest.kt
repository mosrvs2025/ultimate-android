package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStateMachineTest {
    private fun machine(): CameraStateMachine = CameraStateMachine(Backoff(random = { 0.0 }))
    private fun CameraStateMachine.live(now: Long = 0): CameraStateMachine { handle(CameraEvent.Arm, now); handle(CameraEvent.CaptureOpened, now); handle(CameraEvent.LinkUp, now); return this }
    private val shutdownEffects = setOf(CameraEffect.StopLink, CameraEffect.CloseCapture, CameraEffect.ReleaseWakeLock, CameraEffect.PersistArmed(false))

    // ---- backoff ----

    @Test fun backoffDoublesAndIsCapped() {
        val b = Backoff(1_000, 30_000, 0.25) { 0.0 }
        assertEquals(listOf(1_000L, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000), (1..7).map(b::delayMs))
    }

    @Test fun backoffNeverExceedsTheCapEvenForHugeAttemptsAndWorstJitter() {
        for (r in listOf(0.0, 0.5, 1.0)) {
            val b = Backoff(1_000, 30_000, 0.25) { r }
            for (attempt in listOf(0, 1, 5, 6, 40, 63, 64, 1_000, Int.MAX_VALUE)) assertTrue("attempt $attempt r $r", b.delayMs(attempt) in 1..30_000)
        }
    }

    @Test fun jitterOnlyShortensAndStaysWithinItsBand() {
        val low = Backoff(1_000, 30_000, 0.25) { 1.0 }.delayMs(3)
        val none = Backoff(1_000, 30_000, 0.25) { 0.0 }.delayMs(3)
        assertEquals(4_000, none); assertEquals(3_000, low)
    }

    @Test fun backoffRejectsNonsense() {
        runCatching { Backoff(0, 10) }.let { assertTrue(it.isFailure) }
        runCatching { Backoff(100, 10) }.let { assertTrue(it.isFailure) }
        runCatching { Backoff(1, 10, 2.0) }.let { assertTrue(it.isFailure) }
    }

    // ---- arming ----

    @Test fun startsStopped_andArmIsTheOnlyWayOut() {
        val m = machine()
        assertEquals(CameraState.Stopped, m.state)
        for (e in listOf(CameraEvent.CaptureOpened, CameraEvent.LinkUp, CameraEvent.LinkDown("x"), CameraEvent.NetworkLost, CameraEvent.NetworkAvailable,
            CameraEvent.Viewers(listOf("Z Flip")), CameraEvent.Tick, CameraEvent.Stop)) {
            assertEquals("effects for $e", emptyList<CameraEffect>(), m.handle(e, 5))
            assertEquals("state after $e", CameraState.Stopped, m.state)
        }
        assertEquals(listOf(CameraEffect.AcquireWakeLock, CameraEffect.PersistArmed(true), CameraEffect.OpenCapture), m.handle(CameraEvent.Arm, 6))
        assertEquals(CameraState.Starting, m.state)
    }

    @Test fun armThenCaptureThenLinkIsLive_withViewers() {
        val m = machine()
        m.handle(CameraEvent.Arm, 0)
        assertEquals(listOf(CameraEffect.StartLink), m.handle(CameraEvent.CaptureOpened, 1))
        assertEquals(CameraState.Starting, m.state)
        m.handle(CameraEvent.LinkUp, 2)
        assertEquals(CameraState.Live(), m.state)
        m.handle(CameraEvent.Viewers(listOf("Z Flip 6")), 3)
        assertEquals(CameraState.Live(listOf("Z Flip 6")), m.state)
        m.handle(CameraEvent.Viewers(emptyList()), 4)
        assertEquals(CameraState.Live(), m.state)
    }

    @Test fun captureFailureIsAnErrorThatReleasesEverything() {
        val m = machine(); m.handle(CameraEvent.Arm, 0)
        val fx = m.handle(CameraEvent.CaptureFailed("Camera permission is off", permission = true), 1)
        assertEquals(CameraState.Error("Camera permission is off", ErrorKind.PERMISSION), m.state)
        assertEquals(shutdownEffects, fx.toSet())
        // An error is not armed, and only Arm leaves it.
        assertEquals(false, m.state.armed)
        assertEquals(emptyList<CameraEffect>(), m.handle(CameraEvent.LinkUp, 2))
        assertTrue(m.state is CameraState.Error)
        m.handle(CameraEvent.Arm, 3)
        assertEquals(CameraState.Starting, m.state)
    }

    @Test fun stopFromAnyArmedStateReleasesEverything() {
        val setups: List<CameraStateMachine.() -> Unit> = listOf(
            { handle(CameraEvent.Arm, 0) },
            { live() },
            { live(); handle(CameraEvent.LinkDown("x"), 1) },
            { live(); handle(CameraEvent.NetworkLost, 1) },
        )
        for ((i, setup) in setups.withIndex()) {
            val m = machine().also(setup)
            assertTrue("setup $i armed", m.state.armed)
            val fx = m.handle(CameraEvent.Stop, 100)
            assertEquals("state $i", CameraState.Stopped, m.state)
            assertEquals("effects $i", shutdownEffects, fx.toSet())
        }
    }

    // ---- recovery ----

    @Test fun linkDropMovesToReconnectingAndRetriesWithGrowingBoundedWaits() {
        val m = machine().live(now = 0)
        assertEquals(listOf(CameraEffect.StopLink), m.handle(CameraEvent.LinkDown("wifi glitch"), 1_000))
        assertEquals(CameraState.Reconnecting(1, 2_000, "wifi glitch"), m.state)
        assertEquals("not due yet", emptyList<CameraEffect>(), m.handle(CameraEvent.Tick, 1_500))
        assertEquals(listOf(CameraEffect.StartLink), m.handle(CameraEvent.Tick, 2_000))
        assertEquals("one attempt at a time", emptyList<CameraEffect>(), m.handle(CameraEvent.Tick, 2_500))
        m.handle(CameraEvent.LinkDown("still down"), 3_000)
        assertEquals(CameraState.Reconnecting(2, 5_000, "still down"), m.state)
        var now = 3_000L; var last = 0L
        repeat(10) { m.handle(CameraEvent.Tick, now + 40_000); m.handle(CameraEvent.LinkDown("again"), now + 40_000); now += 40_000
            last = (m.state as CameraState.Reconnecting).retryAtMs - now }
        assertEquals("the wait is capped", 30_000, last)
    }

    @Test fun recoveryResetsTheFailureCount() {
        val m = machine().live()
        m.handle(CameraEvent.LinkDown("a"), 10); m.handle(CameraEvent.Tick, 5_000); m.handle(CameraEvent.LinkDown("b"), 5_000)
        assertEquals(2, m.failures)
        m.handle(CameraEvent.Tick, 100_000); m.handle(CameraEvent.LinkUp, 100_000)
        assertEquals(CameraState.Live(), m.state); assertEquals(0, m.failures)
        m.handle(CameraEvent.LinkDown("c"), 200_000)
        assertEquals(1, (m.state as CameraState.Reconnecting).attempt)
    }

    @Test fun losingTheNetworkIsOfflineNotRetrying_andItsReturnRetriesAtOnce() {
        val m = machine().live()
        assertEquals(listOf(CameraEffect.StopLink), m.handle(CameraEvent.NetworkLost, 1_000))
        assertEquals(CameraState.Offline(1_000), m.state)
        // Capture stays open: no effect closes it, and ticks do nothing (no retry storm against a dead network).
        assertEquals(emptyList<CameraEffect>(), m.handle(CameraEvent.Tick, 20_000))
        assertEquals(listOf(CameraEffect.StartLink), m.handle(CameraEvent.NetworkAvailable, 31_000))
        assertTrue(m.state is CameraState.Reconnecting)
        m.handle(CameraEvent.LinkUp, 31_100)
        assertEquals(CameraState.Live(), m.state)
    }

    @Test fun networkReturningWhileARetryWaitsRetriesImmediately() {
        val m = machine().live()
        m.handle(CameraEvent.LinkDown("x"), 0); m.handle(CameraEvent.Tick, 1_000); m.handle(CameraEvent.LinkDown("y"), 1_000)
        assertEquals(listOf(CameraEffect.StartLink), m.handle(CameraEvent.NetworkAvailable, 1_100))
    }

    @Test fun armingWithoutANetworkIsOfflineAfterCaptureOpens() {
        val m = machine(); m.handle(CameraEvent.NetworkLost, 0); m.handle(CameraEvent.Arm, 1)
        assertEquals(emptyList<CameraEffect>(), m.handle(CameraEvent.CaptureOpened, 2))
        assertEquals(CameraState.Offline(2), m.state)
        assertEquals(listOf(CameraEffect.StartLink), m.handle(CameraEvent.NetworkAvailable, 9))
    }

    @Test fun viewersAreForgottenWhenTheLinkDrops() {
        val m = machine().live(); m.handle(CameraEvent.Viewers(listOf("Flip")), 1)
        m.handle(CameraEvent.LinkDown("x"), 2); m.handle(CameraEvent.Tick, 5_000); m.handle(CameraEvent.LinkUp, 5_001)
        assertEquals(CameraState.Live(emptyList()), m.state)
    }

    @Test fun stateLabelsMatchTheOwnersWords() {
        assertEquals(listOf("Stopped", "Starting", "Live", "Reconnecting", "Offline", "Error"), listOf(CameraState.Stopped, CameraState.Starting, CameraState.Live(),
            CameraState.Reconnecting(1, 0, ""), CameraState.Offline(0), CameraState.Error("", ErrorKind.OTHER)).map { it.label })
    }

    // ---- stale link reports ----

    @Test fun aLinkUpQueuedBeforeTheNetworkWasLostDoesNotMakeAStoppedLinkLive() {
        val m = machine(); m.handle(CameraEvent.Arm, 0); m.handle(CameraEvent.CaptureOpened, 0)   // an attempt is in flight
        m.handle(CameraEvent.NetworkLost, 10)                                                      // the link is stopped, state Offline
        assertTrue(m.state is CameraState.Offline)
        m.handle(CameraEvent.LinkUp, 11)                                                           // the stale callback from before
        assertTrue("still offline, not Live: ${m.state}", m.state is CameraState.Offline)
        val fx = m.handle(CameraEvent.NetworkAvailable, 20)                                        // so Wi-Fi coming back still retries
        assertTrue(m.state is CameraState.Reconnecting); assertEquals(listOf(CameraEffect.StartLink), fx)
        m.handle(CameraEvent.LinkUp, 21); assertTrue(m.state is CameraState.Live)
    }

    @Test fun aRepeatedLinkUpOrLinkDownIsIgnored() {
        val m = machine().live()
        assertEquals(emptyList<CameraEffect>(), m.handle(CameraEvent.LinkUp, 5)); assertTrue(m.state is CameraState.Live)
        m.handle(CameraEvent.LinkDown("lost"), 10); val s = m.state as CameraState.Reconnecting; val failures = m.failures
        assertEquals(emptyList<CameraEffect>(), m.handle(CameraEvent.LinkDown("lost again"), 11))
        assertEquals("backoff was not extended", s, m.state); assertEquals(failures, m.failures)
        assertEquals("a LinkUp with no attempt waiting is not trusted", emptyList<CameraEffect>(), m.handle(CameraEvent.LinkUp, 12)); assertTrue(m.state is CameraState.Reconnecting)
    }
}
