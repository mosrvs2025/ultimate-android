package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The camera's whole life against simulated capture, network and power: what CI can prove without a phone. */
class CameraControllerTest {
    private fun SimPhone.armed(): SimPhone { controller.arm(); advance(10); return this }

    @Test fun cameraModeIsOffOnFirstLaunch_withSafeDefaults() {
        val p = SimPhone()
        assertEquals(CameraState.Stopped, p.controller.state)
        assertTrue(p.released); assertEquals(0, p.capture.opens); assertEquals(0, p.transport.startTimes.size); assertEquals(0, p.power.acquires)
        val c = p.controller.status.value.config
        assertFalse("audio is off by default", c.audio)
        assertEquals("local only is the default", NetworkPolicy.LOCAL_ONLY, c.policy)
        assertEquals(RestoreNotice.None, p.controller.status.value.restore)
        p.advance(3_600_000)   // an hour of nothing still opens nothing
        assertTrue(p.released); assertEquals(0, p.capture.opens)
    }

    @Test fun armingNeedsTheLocalCallAndOpensCameraWithoutMicrophoneByDefault() {
        val p = SimPhone().armed()
        assertTrue(p.controller.state is CameraState.Live)
        assertTrue(p.capture.isOpen); assertFalse("microphone stays closed while audio is off", p.capture.micOpen)
        assertTrue(p.transport.isRunning); assertTrue(p.power.held)
        assertTrue(p.store.loadMarker().armed)
    }

    @Test fun microphoneOpensOnlyWhenAudioWasTurnedOn() {
        val p = SimPhone()
        assertTrue(p.controller.updateConfig { it.copy(audio = true) })
        p.armed()
        assertTrue(p.capture.micOpen)
        p.controller.stop()
        assertFalse(p.capture.micOpen)
    }

    @Test fun stopReleasesCameraMicrophoneNetworkAndWakeLock() {
        val p = SimPhone(); p.controller.updateConfig { it.copy(audio = true) }; p.armed()
        p.transport.viewerJoins("Z Flip 6"); assertEquals(listOf("Z Flip 6"), p.controller.status.value.viewers)
        p.controller.stop()
        assertEquals(CameraState.Stopped, p.controller.state)
        assertTrue("everything released", p.released)
        assertEquals(1, p.capture.closes); assertEquals(ArmMarker(false, 0), p.store.loadMarker())
        assertEquals(emptyList<String>(), p.controller.status.value.viewers)
        p.advance(600_000)   // and nothing wakes up later
        assertTrue(p.released); assertEquals(1, p.capture.opens)
    }

    @Test fun stopWhileStillStartingOrReconnectingAlsoReleases() {
        for (setup in listOf<(SimPhone) -> Unit>({ }, { it.transport.failNext = 99; it.controller.arm(); it.advance(5_000) })) {
            val p = SimPhone(); setup(p); if (p.controller.state == CameraState.Stopped) p.controller.arm()
            p.controller.stop(); assertTrue(p.released)
        }
    }

    @Test fun deniedPermissionOrBusyCameraIsAnErrorNotACrash_andNothingStaysOpen() {
        val p = SimPhone()
        p.capture.failOpenWith = CaptureException("Camera permission is off", permission = true)
        p.controller.arm()
        val s = p.controller.state as CameraState.Error
        assertEquals(ErrorKind.PERMISSION, s.kind)
        assertTrue(p.released); assertEquals(ArmMarker(false, 0), p.store.loadMarker())
        assertEquals("Camera permission is off", p.controller.status.value.health.lastError)
        p.advance(120_000); assertEquals("no retry storm against a denied permission", 0, p.transport.startTimes.size)
        // The owner fixes it and arms again.
        p.capture.failOpenWith = null; p.controller.arm(); p.advance(10)
        assertTrue(p.controller.state is CameraState.Live)
    }

    @Test fun anUnexpectedCaptureFailureWhileRunningStopsEverything() {
        val p = SimPhone().armed()
        p.capture.fail("camera was taken by another app")
        assertTrue(p.controller.state is CameraState.Error); assertTrue(p.released)
    }

    @Test fun disconnectRecoversWithBoundedExponentialBackoff() {
        val p = SimPhone().armed()
        p.advance(4_990)                         // line up with the one-second ticks
        p.transport.failNext = 5
        val t0 = p.clock.now
        p.transport.dropLink()
        assertTrue(p.controller.state is CameraState.Reconnecting)
        p.advance(200_000)
        assertTrue("recovered: ${p.controller.state}", p.controller.state is CameraState.Live)
        val attempts = p.transport.startTimes.filter { it > t0 }
        assertEquals("5 failures then a success", 6, attempts.size)
        val gaps = attempts.zipWithNext { a, b -> b - a }
        // Waits are 2,4,8,16 s after the first (1 s) retry; each starts on a one-second tick, so allow one tick of slack, and none exceeds the cap.
        val expected = listOf(2_000L, 4_000, 8_000, 16_000, 30_000)
        gaps.forEachIndexed { i, g -> assertTrue("gap $i = $g", g >= expected[i] && g <= expected[i] + 1_000) }
        assertTrue("the first retry comes within a second or two", attempts.first() - t0 <= 2_000)
        assertTrue(gaps.all { it <= 31_000 })
    }

    @Test fun aThirtySecondNetworkOutageRecoversWithinFifteenSeconds() {
        val p = SimPhone().armed()
        p.advance(5_000)
        p.setNetwork(false)
        assertTrue(p.controller.state is CameraState.Offline)
        assertTrue("the camera keeps capturing while offline", p.capture.isOpen)
        assertFalse(p.transport.isRunning)
        p.advance(30_000)
        assertTrue("still offline, no retry storm", p.controller.state is CameraState.Offline)
        val startsBefore = p.transport.startTimes.size
        assertEquals("no link attempts while the network is gone", 0, p.transport.startTimes.count { it > p.clock.now - 29_000 })
        p.setNetwork(true)
        val back = p.clock.now
        p.advance(15_000)
        assertTrue("live within 15 s of the network returning", p.controller.state is CameraState.Live)
        assertTrue(p.transport.startTimes.last() - back <= 1_000)
        assertTrue(p.transport.startTimes.size == startsBefore + 1)
    }

    @Test fun networkEventsAndLinkEventsNeverArmAStoppedCamera() {
        val p = SimPhone()
        p.controller.onNetwork(true); p.controller.onNetwork(false); p.controller.onNetwork(true)
        p.controller.onLinkUp(); p.controller.onViewers(listOf("Z Flip 6")); p.controller.onLinkDown("x")
        p.advance(600_000)
        assertEquals(CameraState.Stopped, p.controller.state)
        assertEquals(0, p.capture.opens); assertEquals(0, p.transport.startTimes.size); assertTrue(p.released)
    }

    @Test fun processDeathDoesNotReArm_butTheScreenSaysSo() {
        val store = MemoryCameraConfigStore()
        val first = SimPhone(store); first.controller.updateConfig { it.copy(name = "Garage", audio = true) }; first.armed()
        assertTrue(first.controller.state is CameraState.Live)
        // The process is killed or the phone reboots: no Stop, nothing released by us, the store is all that is left.
        val second = SimPhone(store, SimClock(first.clock.now + 3_600_000))
        assertEquals(CameraState.Stopped, second.controller.state)
        second.advance(7_200_000)
        assertEquals(0, second.capture.opens); assertEquals(0, second.transport.startTimes.size); assertTrue(second.released)
        val restore = second.controller.status.value.restore
        assertTrue("shows 'Camera was stopped' with a re-arm", restore is RestoreNotice.Interrupted)
        // The configuration survived; being armed did not.
        assertEquals("Garage", second.controller.status.value.config.name); assertTrue(second.controller.status.value.config.audio)
        // Only the owner's tap brings it back.
        second.controller.arm(); second.advance(10)
        assertTrue(second.controller.state is CameraState.Live)
        assertEquals(RestoreNotice.None, second.controller.status.value.restore)
    }

    @Test fun aCleanStopLeavesNothingToRestore() {
        val p = SimPhone().armed(); p.controller.stop()
        assertEquals(RestoreNotice.None, SimPhone(p.store).controller.status.value.restore)
    }

    @Test fun settingsCannotChangeUnderARunningCamera() {
        val p = SimPhone().armed()
        assertFalse(p.controller.updateConfig { it.copy(audio = true) })
        assertFalse(p.capture.micOpen)
        p.controller.stop()
        assertTrue(p.controller.updateConfig { it.copy(audio = true, name = "x".repeat(200)) })
        assertEquals(CameraConfig.MAX_NAME, p.controller.status.value.config.name.length)
        assertTrue(SimPhone(p.store).controller.status.value.config.audio)
    }

    @Test fun viewerIdentitiesReachTheStatusForTheNotification() {
        val p = SimPhone().armed()
        p.transport.viewerJoins("Z Flip 6"); p.transport.viewerJoins("Pixel 8")
        assertEquals(listOf("Z Flip 6", "Pixel 8"), p.controller.status.value.viewers)
        p.transport.viewerLeaves("Z Flip 6")
        assertEquals(listOf("Pixel 8"), p.controller.status.value.viewers)
    }

    @Test fun hotPhoneLowersTheCaptureAndRecoversOnlyAfterCoolingAndWaiting() {
        val p = SimPhone().armed()
        val chosen = CaptureProfile.of(CameraQuality.STANDARD)
        assertEquals(chosen, p.capture.profile)
        p.health.reading = HealthSource.Reading(60, false, 44.0, 3)
        p.advance(2_000)
        assertEquals(CaptureProfile(320, 240, 8), p.capture.profile)
        assertTrue(p.controller.status.value.health.throttled)
        assertEquals(ThermalLevel.HOT, p.controller.status.value.health.thermal)
        p.health.reading = HealthSource.Reading(60, false, 33.0, 0)
        p.advance(30_000); assertEquals("not yet: held for a minute", CaptureProfile(320, 240, 8), p.capture.profile)
        p.advance(60_000); assertEquals(chosen, p.capture.profile)
        assertFalse(p.controller.status.value.health.throttled)
    }

    @Test fun healthReportsUptimeLastErrorAndQuality() {
        val p = SimPhone().armed()
        p.advance(125_000)
        var h = p.controller.status.value.health
        assertEquals(LinkQuality.GOOD, h.link); assertTrue(h.uptimeMs in 120_000..130_000); assertNull(h.lastError); assertEquals(80, h.batteryPct); assertEquals(true, h.charging)
        p.transport.dropLink("router rebooted"); p.advance(3_000)
        h = p.controller.status.value.health
        assertEquals("router rebooted".take(80), h.lastError); assertNotNull(h.link)
        assertTrue("recovered but flagged fair", p.controller.status.value.health.link == LinkQuality.FAIR)
    }

    // ---- re-arming after an error, and the one-second tick ----

    @Test fun aNewArmHasItsSessionAtOnce_beforeTheCameraThreadGetsToIt() {
        val p = SimPhone()
        val queued = ArrayList<Runnable>()
        fun runQueue() { while (queued.isNotEmpty()) queued.removeAt(0).run() }
        p.capture.failOpenWith = CaptureException("camera busy")
        val c = CameraController(p.store, p.capture, p.transport, p.power, p.scheduler, p.health, { p.clock.now }, executor = { queued += it })
        val first = c.arm(); runQueue()
        assertTrue(c.state is CameraState.Error); assertEquals(first, c.status.value.session)
        p.capture.failOpenWith = null
        val again = c.arm()          // "Arm camera again"
        assertTrue(again > first)
        assertTrue("until the camera thread runs, the status is still the old run's error", c.status.value.state is CameraState.Error && c.status.value.session < again)
        runQueue()
        assertTrue(c.state is CameraState.Live); assertEquals(again, c.status.value.session)
    }

    @Test fun theServiceIgnoresLeftoverStatesAndActsOnTheCurrentRun() {
        val stale = CameraStatus(state = CameraState.Error("camera busy", ErrorKind.CAPTURE), session = 1)
        assertEquals(CameraServiceLogic.Reaction.IGNORE, CameraServiceLogic.react(stale, session = 2))
        assertEquals(CameraServiceLogic.Reaction.IGNORE, CameraServiceLogic.react(CameraStatus(state = CameraState.Stopped, session = 1), 2))
        assertEquals(CameraServiceLogic.Reaction.ALERT_AND_FINISH, CameraServiceLogic.react(stale.copy(session = 2), 2))
        assertEquals(CameraServiceLogic.Reaction.FINISH, CameraServiceLogic.react(CameraStatus(state = CameraState.Stopped, session = 2), 2))
        assertEquals(CameraServiceLogic.Reaction.SHOW, CameraServiceLogic.react(CameraStatus(state = CameraState.Live(), session = 2), 2))
        assertEquals("a first, fast failure is caught even if 'Starting' was never seen", CameraServiceLogic.Reaction.ALERT_AND_FINISH,
            CameraServiceLogic.react(CameraStatus(state = CameraState.Error("x", ErrorKind.OTHER), session = 3), 2))
    }

    @Test fun armAgainAfterAnErrorWorks() {
        val p = SimPhone()
        p.capture.failOpenWith = CaptureException("camera busy"); p.controller.arm(); p.advance(10)
        assertTrue(p.controller.state is CameraState.Error); assertTrue(p.released)
        p.capture.failOpenWith = null
        val s = p.controller.arm(); p.advance(10)
        assertTrue(p.controller.state is CameraState.Live); assertEquals(s, p.controller.status.value.session)
    }

    @Test fun theSchedulersThreadOnlyQueuesTheTick_theWorkRunsOnTheCameraThread() {
        val p = SimPhone()
        val queued = ArrayList<Runnable>()
        fun runQueue() { while (queued.isNotEmpty()) queued.removeAt(0).run() }
        var reads = 0
        val health = object : HealthSource { override fun read(): HealthSource.Reading { reads++; return HealthSource.Reading(80, true, 30.0, 0) } }
        val c = CameraController(p.store, p.capture, p.transport, p.power, p.scheduler, health, { p.clock.now }, executor = { queued += it })
        c.arm(); runQueue()
        assertTrue(c.state is CameraState.Live)
        val readsBefore = reads
        p.advance(1_000)                                    // the scheduler fires the tick, on its own thread
        assertEquals("it only queued the tick", 1, queued.size); assertEquals("and read nothing", readsBefore, reads); assertEquals("and scheduled nothing", 0, p.scheduler.pending)
        runQueue()                                          // the camera thread does the work
        assertTrue(reads > readsBefore); assertEquals("the next tick is scheduled, once", 1, p.scheduler.pending)
        c.stop(); runQueue()
        assertTrue(p.released)
    }

    @Test fun aStaleTickAfterStopDoesNotStartTheTickerAgain() {
        val p = SimPhone().armed()
        p.controller.stop()
        p.advance(10_000)
        assertEquals(0, p.scheduler.pending); assertTrue(p.released)
    }
}
