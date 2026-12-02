package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class CameraUiLogicTest {
    @Test fun armingNeedsEveryPrecondition_andEachDenialIsNamed() {
        assertEquals(emptyList<ArmProblem>(), ArmPrecheck.check(true, false, false, true, true))
        assertEquals(listOf(ArmProblem.CAMERA_PERMISSION), ArmPrecheck.check(false, false, false, true, true))
        assertEquals("microphone only matters when sound is on", emptyList<ArmProblem>(), ArmPrecheck.check(true, false, false, true, true))
        assertEquals(listOf(ArmProblem.MIC_PERMISSION), ArmPrecheck.check(true, true, false, true, true))
        assertEquals(listOf(ArmProblem.NOTIFICATIONS_BLOCKED), ArmPrecheck.check(true, false, false, false, true))
        assertEquals(listOf(ArmProblem.NO_PAIRING_CODE), ArmPrecheck.check(true, false, false, true, false))
        assertEquals(4, ArmPrecheck.check(false, true, false, false, false).size)
        ArmProblem.entries.forEach { assertTrue(it.message.length > 20) }
    }

    @Test fun viewerActivityNamesWhoIsWatchingAndForgetsThemWhenTheyGoQuiet() {
        val t = AtomicLong(0); val a = ViewerActivity(ttlMs = 8_000, clock = t::get)
        assertEquals(emptyList<String>(), a.names())
        a.note("k1", "Z Flip 6"); t.set(3_000); a.note("k2", "Pixel 8"); a.note("k3", "Pixel 8")
        assertEquals(listOf("Z Flip 6", "Pixel 8"), a.names())
        t.set(9_000); assertEquals(listOf("Pixel 8"), a.names())
        a.drop("k2"); a.drop("k3"); assertEquals(emptyList<String>(), a.names())
        a.note("k1", ""); assertEquals(listOf("A device"), a.names()); a.clear(); assertTrue(a.names().isEmpty())
    }

    private fun status(state: CameraState, config: CameraConfig = CameraConfig(name = "Garage", audio = false)) = CameraStatus(state, config)

    @Test fun theNotificationAlwaysSaysTheCameraIsOnAndNamesWhoIsWatching() {
        assertEquals("Camera is on · nobody is watching", CameraNotificationText.title(status(CameraState.Live())))
        assertEquals("Z Flip 6 is watching this camera", CameraNotificationText.title(status(CameraState.Live(listOf("Z Flip 6")))))
        assertEquals("Z Flip 6 and Pixel 8 are watching this camera", CameraNotificationText.title(status(CameraState.Live(listOf("Z Flip 6", "Pixel 8")))))
        assertEquals("A, B and 1 more are watching this camera", CameraNotificationText.title(status(CameraState.Live(listOf("A", "B", "C")))))
        assertTrue(CameraNotificationText.title(status(CameraState.Reconnecting(3, 0, "x"))).contains("reconnecting (try 3)"))
        assertTrue(CameraNotificationText.title(status(CameraState.Offline(0))).contains("no Wi-Fi"))
        assertTrue(CameraNotificationText.title(status(CameraState.Starting)).contains("starting"))
        val body = CameraNotificationText.body(status(CameraState.Live()), pendingApprovals = 2)
        assertTrue(body, body.contains("Garage") && body.contains("sound off") && body.contains("local network only") && body.contains("2 device(s) waiting") && body.endsWith("Tap Stop to turn it off."))
        assertTrue(CameraNotificationText.body(status(CameraState.Live(), CameraConfig(audio = true))).contains("sound on"))
        assertEquals("fallback name", true, CameraNotificationText.body(status(CameraState.Live(), CameraConfig()), fallbackName = "Pixel 3").startsWith("Pixel 3"))
        assertFalse("never claims to be off while armed", CameraNotificationText.title(status(CameraState.Live())).contains("off"))
    }
}
