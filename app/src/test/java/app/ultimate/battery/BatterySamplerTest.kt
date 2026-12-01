package app.ultimate.battery

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import app.ultimate.timeline.ChargeLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The Android side: reading the sticky battery broadcast, the shared repository on disk, ChargeLog reconciliation, and the receiver audit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatterySamplerTest {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val t0 = 1_800_000_000_000L

    @Before fun clean() {
        BatteryRepository.resetForTests()
        File(c.filesDir, "battery_samples.json").delete()
        c.getSharedPreferences("charging", 0).edit().clear().commit()
        c.getSharedPreferences("tune", 0).edit().clear().commit()
    }

    @Suppress("DEPRECATION")
    private fun battery(level: Int, scale: Int = 100, plugged: Int = 0, status: Int = BatteryManager.BATTERY_STATUS_DISCHARGING) =
        c.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, level).putExtra(BatteryManager.EXTRA_SCALE, scale)
            .putExtra(BatteryManager.EXTRA_PLUGGED, plugged).putExtra(BatteryManager.EXTRA_STATUS, status))

    @Test fun readsTheStickyBroadcastAndNeverTurnsAMissingLevelIntoZero() {
        battery(level = 150, scale = 200, plugged = BatteryManager.BATTERY_PLUGGED_USB)
        val s = BatterySampler.read(c, t0, "test")!!
        assertEquals(75, s.levelPct)
        assertTrue(s.charging)
        assertNull(BatterySampler.fromBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED), t0, 1, "x"))
        assertNull(BatterySampler.fromBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 50).putExtra(BatteryManager.EXTRA_SCALE, 0), t0, 1, "x"))
    }

    @Test fun readingsCarryTheFullerFormatAndUnreportedValuesStayUnavailable() {
        battery(level = 64, plugged = BatteryManager.BATTERY_PLUGGED_AC, status = BatteryManager.BATTERY_STATUS_CHARGING)
        val s = BatterySampler.read(c, t0, "test", elapsedMs = 42_000L)!!
        assertEquals(42_000L, s.elapsedMs)
        assertEquals(BatteryManager.BATTERY_PLUGGED_AC, s.plugged)
        assertNull("no EXTRA_TEMPERATURE in the broadcast -> unavailable, not 0", s.tempDeciC)
        assertTrue("charge counter is either a real reading or unavailable, never 0", s.chargeCounterUah == null || s.chargeCounterUah!! > 0)
        val hot = BatterySampler.fromBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 50).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_TEMPERATURE, 371), t0, 1, "x", elapsedMs = 9L)!!
        assertEquals(371, hot.tempDeciC); assertEquals(9L, hot.elapsedMs); assertNull("EXTRA_PLUGGED missing -> unavailable", hot.plugged)
    }

    @Test fun samplingIsThrottledAndSharedThroughOneFile() {
        battery(80)
        assertEquals(BatteryLog.Decision.Accepted, BatterySampler.sampleNow(c, "home", t0))
        assertEquals(BatteryLog.Decision.Throttled, BatterySampler.sampleNow(c, "tune", t0 + 60_000))
        battery(78)
        assertEquals(BatteryLog.Decision.Accepted, BatterySampler.sampleNow(c, "timeline", t0 + 6 * 60_000))
        // Another reader (e.g. after the process restarts) sees the same log from disk.
        BatteryRepository.resetForTests()
        assertEquals(listOf("home", "timeline"), BatteryRepository.get(c).samples().map { it.source })
    }

    @Test fun tunesOldSamplesAreCarriedOver() {
        c.getSharedPreferences("tune", 0).edit().putString("samples", "[[${t0 - 3_600_000},90,false],[$t0,85,false]]").commit()
        assertEquals(listOf(90, 85), BatteryRepository.get(c).samples().map { it.levelPct })
    }

    @Test fun readingsFillInChargingSessionsMissedWhileUltimateWasClosed() {
        battery(40, plugged = BatteryManager.BATTERY_PLUGGED_AC, status = BatteryManager.BATTERY_STATUS_CHARGING)
        BatterySampler.sampleNow(c, "home", t0)
        val open = ChargeLog.current(c, t0 + 1)!!
        assertEquals(t0, open.start)
        assertTrue(open.inferred)
        battery(90)
        BatterySampler.sampleNow(c, "home", t0 + 2 * 3_600_000)
        val s = ChargeLog.sessions(c).single()
        assertEquals(Triple(t0, t0 + 2 * 3_600_000, 40), Triple(s.start, s.end, s.from))
        assertEquals(90, s.to)
        assertTrue(s.inferred)
    }

    @Test fun aStaleReadingRightAfterAnExactPlugEventDoesNotUndoIt() {
        ChargeLog.plugged(c, at = t0, from = 50)
        ChargeLog.reconcile(c, charging = false, levelPct = 50, at = t0 + 10_000)
        assertFalse(ChargeLog.current(c, t0 + 20_000)!!.inferred)
        ChargeLog.reconcile(c, charging = false, levelPct = 60, at = t0 + 3_600_000)
        assertEquals(1, ChargeLog.sessions(c).size)
    }

    @Test fun chargeReceiverIsNoLongerAManifestReceiver() {
        // Android 8+ never delivers POWER_CONNECTED to manifest receivers, so it is registered at runtime instead.
        val found = c.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_POWER_CONNECTED).setPackage(c.packageName), 0)
        assertTrue(found.isEmpty())
        app.ultimate.timeline.ChargeReceiver.register(c)
        app.ultimate.timeline.ChargeReceiver.register(c) // idempotent
    }
}
