package app.ultimate.identities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fake-clock unit tests for [DutyCycleScheduler] and [IdentityPowerMeter]:
 *  - Idle still intervals (3 min screen on, 5 min screen off, 10 min sleeping)
 *  - Faster burst cadence after step / charger / radio / significant motion triggers
 *  - Hard screen-off caps (zero active Wi-Fi scans, no high-rate IMU, no mic bursts, >= 60 s floor)
 *  - Measured (not guessed) daily mAh and %/day self-cost estimation.
 */
class DutyCycleSchedulerTest {
    private val enabledConfig = IdentityConfig(enabled = true, micBandsEnabled = false, coarseGpsEnabled = false)

    @Test fun offByDefaultSchedulesNothing() {
        val sched = DutyCycleScheduler()
        val plan = sched.nextPlan(nowMs = 1_000L, config = IdentityConfig.DEFAULT)
        assertFalse(plan.shouldSenseNow)
        assertEquals(SchedulerMode.Paused, plan.mode)
        assertEquals(0, plan.imuRateHz)
        assertFalse(plan.allowActiveWifiScan)
        assertFalse(plan.allowHighRateImu)
    }

    @Test fun idleStillCadenceAndTriggerBurstAccelerationWithFakeClock() {
        val sched = DutyCycleScheduler()
        var clock = 1_000_000L
        sched.setEnabled(true, clock)

        // Initial enable senses immediately in transition burst mode.
        val first = sched.nextPlan(clock, enabledConfig)
        assertTrue(first.shouldSenseNow)
        assertEquals(SchedulerMode.ActiveTransition, first.mode)
        assertEquals(4_000L, first.burstDurationMs)
        assertTrue(first.allowHighRateImu)
        assertTrue(first.allowActiveWifiScan)
        assertFalse("Mic stays OFF when config.micBandsEnabled is false", first.allowMicBurst)
        assertFalse("GPS stays OFF when config.coarseGpsEnabled is false", first.allowCoarseGps)

        clock += 4_000L
        sched.onBurstCompleted(clock, didActiveWifiScan = true, didCoarseGps = false)

        // Still inside 90 s active window -> next burst in 20 s.
        val tooSoon = sched.nextPlan(clock + 10_000L, enabledConfig)
        assertFalse(tooSoon.shouldSenseNow)
        assertEquals(20_000L, tooSoon.intervalMs)

        val at20s = sched.nextPlan(clock + 20_000L, enabledConfig)
        assertTrue(at20s.shouldSenseNow)
        assertFalse("Active Wi-Fi scan respects 60 s cooldown", at20s.allowActiveWifiScan)

        // Advance past the 90 s active window -> settles into 3-minute idle cadence while still!
        clock += 100_000L
        sched.onBurstCompleted(clock, didActiveWifiScan = false, didCoarseGps = false)
        val idleCheck = sched.nextPlan(clock + 60_000L, enabledConfig)
        assertFalse(idleCheck.shouldSenseNow)
        assertEquals(SchedulerMode.IdleStill, idleCheck.mode)
        assertEquals(180_000L, idleCheck.intervalMs)

        // At 180 s, idle burst runs.
        assertTrue(sched.nextPlan(clock + 180_000L, enabledConfig).shouldSenseNow)

        // Trigger (e.g. charger or step or radio change) accelerates immediately into 20 s transition mode!
        clock += 30_000L
        sched.onTrigger(WakeTrigger.ChargerChanged, clock)
        val afterTrigger = sched.nextPlan(clock, enabledConfig)
        assertTrue(afterTrigger.shouldSenseNow)
        assertEquals(SchedulerMode.ActiveTransition, afterTrigger.mode)
        assertEquals(20_000L, afterTrigger.intervalMs)
    }

    @Test fun screenOffHardCapsBlockHighRateImuActiveWifiScansAndMic() {
        val sched = DutyCycleScheduler()
        val allOptInConfig = IdentityConfig(enabled = true, micBandsEnabled = true, coarseGpsEnabled = true)
        var clock = 10_000_000L
        sched.setEnabled(true, clock)
        sched.onBurstCompleted(clock, didActiveWifiScan = false, didCoarseGps = false)

        // Turn screen OFF.
        clock += 5_000L
        sched.onScreenStateChanged(isOn = false, nowMs = clock)

        // Fire a significant motion trigger 10 seconds after last burst -> MUST respect 60 s screen-off floor!
        clock += 5_000L
        sched.onTrigger(WakeTrigger.SignificantMotion, clock)
        val blockedEarly = sched.nextPlan(clock, allOptInConfig)
        assertFalse("Screen-off floor must prevent sensing < 60 s after previous burst", blockedEarly.shouldSenseNow)

        // Advance past 60 s floor while screen is still OFF.
        clock += 60_000L
        val screenOffBurst = sched.nextPlan(clock, allOptInConfig)
        assertTrue(screenOffBurst.shouldSenseNow)
        assertFalse("NEVER high-rate IMU with screen off", screenOffBurst.allowHighRateImu)
        assertTrue("IMU rate capped <= 10 Hz with screen off", screenOffBurst.imuRateHz in 1..10)
        assertFalse("NEVER active Wi-Fi scan with screen off", screenOffBurst.allowActiveWifiScan)
        assertFalse("NEVER mic burst with screen off", screenOffBurst.allowMicBurst)
        assertEquals(2_500L, screenOffBurst.burstDurationMs)

        // Once active window ends and Sleeping identity is active with screen off -> 10 min sleep cadence!
        sched.onBurstCompleted(clock, didActiveWifiScan = false, didCoarseGps = false)
        sched.onIdentityUpdated(IdentityKind.Sleeping)
        clock += 120_000L // past 90 s active window
        val sleepPlan = sched.nextPlan(clock, allOptInConfig)
        assertEquals(SchedulerMode.Sleeping, sleepPlan.mode)
        assertEquals(600_000L, sleepPlan.intervalMs)
    }

    @Test fun powerMeterMeasuresFromRealBurstDurationsAndRefusesToGuessEarly() {
        val meter = IdentityPowerMeter(
            profile = HardwarePowerProfile(
                imuMa = 1.0,
                lightProxBaroMa = 0.2,
                wifiActiveScanMa = 90.0,
                wifiPassiveReadMa = 2.0,
                bluetoothCheckMa = 10.0,
                micBurstMa = 18.0,
                coarseGpsMa = 35.0,
                cpuEvalMa = 40.0,
                hardwareSensorPowerReported = true,
            ),
            minBurstsToExtrapolate = 2,
            minWindowMs = 5 * 60_000L,
        )
        meter.setBatteryCapacityMah(5_000.0)
        val t0 = 50_000_000L
        meter.startTracking(t0)

        // Before 2 bursts / 5 min -> honest "Measuring…", null mAh/day (never guessed!).
        meter.recordBurst(
            BurstTelemetry(
                startedAtMs = t0,
                completedAtMs = t0 + 4_000L,
                imuActiveMs = 4_000L,
                envActiveMs = 4_000L,
                wifiActiveScanMs = 300L,
                wifiPassiveMs = 0L,
                btActiveMs = 20L,
                micActiveMs = 0L,
                gpsActiveMs = 0L,
                cpuEvalMs = 10L,
                screenOn = true,
            ),
        )
        val early = meter.report(t0 + 60_000L, enabled = true, config = enabledConfig, mode = SchedulerMode.IdleStill)
        assertFalse(early.measured)
        assertNull(early.estimatedMahPerDay)
        assertTrue(early.summaryLine.startsWith("Measuring"))

        // Record a second burst 6 minutes later (total window = 6 min = 360 s, 2 bursts of 4 s = 8 s -> 2.22% duty).
        val t1 = t0 + 6 * 60_000L
        meter.recordBurst(
            BurstTelemetry(
                startedAtMs = t1 - 4_000L,
                completedAtMs = t1,
                imuActiveMs = 4_000L,
                envActiveMs = 4_000L,
                wifiActiveScanMs = 0L,
                wifiPassiveMs = 20L,
                btActiveMs = 20L,
                micActiveMs = 0L,
                gpsActiveMs = 0L,
                cpuEvalMs = 10L,
                screenOn = false,
            ),
        )
        val measured = meter.report(t1, enabled = true, config = enabledConfig, mode = SchedulerMode.IdleStill)
        assertTrue(measured.measured)
        assertEquals(2, measured.burstCount)
        assertEquals(0, measured.screenOffActiveWifiScans)
        assertEquals(8_000L * 100.0 / (6 * 60_000.0), measured.activeDutyCyclePct, 0.05)
        assertNotNull(measured.estimatedMahPerDay)
        assertNotNull(measured.estimatedBatteryPctPerDay)
        assertTrue("Duty-cycled daily draw should be modest (< 25 mAh/day), got ${measured.estimatedMahPerDay}", measured.estimatedMahPerDay!! in 0.5..25.0)

        // When battery capacity is unavailable, mAh/day is reported but %/day stays honestly null.
        meter.setBatteryCapacityMah(null)
        val noCap = meter.report(t1, enabled = true, config = enabledConfig, mode = SchedulerMode.IdleStill)
        assertNotNull(noCap.estimatedMahPerDay)
        assertNull(noCap.estimatedBatteryPctPerDay)
    }
}
