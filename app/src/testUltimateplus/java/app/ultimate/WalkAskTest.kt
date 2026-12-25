package app.ultimate

import android.Manifest
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.ultimate.launcher.NowReader
import app.ultimate.movement.MovementRecorder
import app.ultimate.movement.MovementService
import app.ultimate.orb.WalkAsk
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** Recording a walk from home or the helper: it starts, or it says why not. */
@RunWith(AndroidJUnit4::class)
class WalkAskTest {
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private val hour = 3_600_000L

    /** One recorder lives as long as the app does; each test has a new app, so it needs a new one. */
    @Before fun newRecorder() { MovementRecorder::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) }

    @Test fun `asks at most every two hours, and not for six after no`() {
        val now = 100 * hour
        assertTrue(WalkAsk.may(now, 0, 0)); assertFalse(WalkAsk.may(now, now - hour, 0)); assertTrue(WalkAsk.may(now, now - 2 * hour, 0))
        assertFalse(WalkAsk.may(now, now - 5 * hour, now - 5 * hour)); assertTrue(WalkAsk.may(now, now - 6 * hour, now - 6 * hour))
    }

    @Test fun `says why when it cannot start`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        Robolectric.buildService(MovementService::class.java, Intent(app, MovementService::class.java).setAction(MovementService.ACTION_START)).create().startCommand(0, 1)
        val s = app.senses.recent.value.first { it.key == "movement:failed" }
        assertTrue(s.label, "Location" in s.label); assertFalse(NowReader.recording(app)); assertTrue("Location" in WalkAsk.failed(s.label).text)
    }

    @Test fun `the tap starts it, home can see it at once, and stopping says what became of it`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        assertTrue(NowReader.canRecord(app)); assertFalse(NowReader.recording(app))
        // What the tap asks Android for is the service that starts a recording.
        NowReader.act(app, "movement.record"); val i = shadowOf(app).nextStartedService
        assertEquals(MovementService::class.java.name, i.component!!.className); assertEquals(MovementService.ACTION_START, i.action)
        Robolectric.buildService(MovementService::class.java, i).create().startCommand(0, 1)
        val live = MovementRecorder.get(app).live.value; assertTrue("${live.error}", live.recording); assertTrue("home sees it", NowReader.recording(app))
        NowReader.stopRecording(app); assertFalse(NowReader.recording(app)); assertTrue(app.senses.recent.value.any { it.key == "movement:short" })
    }
}
