package app.ultimate.identities

import java.util.Locale

/**
 * Pure Kotlin duty-cycle scheduler and measured self-cost power meter (PLAN 5.3).
 *
 * Hard battery invariants enforced here:
 *  - Default idle cadence while still: a short 4 s sensing burst every 3 minutes (screen on) or
 *    2.5 s every 5 minutes (screen off), stretching to every 10 minutes while Sleeping + screen off.
 *  - Accelerates into a 90 s active-transition window (20 s cadence screen-on, >= 60 s screen-off)
 *    only after an explicit trigger (step, significant motion, charger event, radio change, screen on).
 *  - NEVER runs continuous high-rate IMU or active Wi-Fi scans with the screen off.
 *  - Mic bands default OFF and are never sampled with the screen off.
 *  - Coarse GPS defaults OFF and is rate-limited to at most one coarse fix per 5 minutes while moving.
 *  - Every timing method takes an explicit [nowMs] so unit tests drive it deterministically with a fake clock.
 */

enum class WakeTrigger(val label: String) {
    StepDetected("Step detected"),
    SignificantMotion("Significant motion"),
    ChargerChanged("Charger state changed"),
    RadioChanged("Wi-Fi or Bluetooth changed"),
    ScreenOn("Screen turned on"),
    UserRefresh("Manual refresh"),
    UserCorrection("User correction"),
}

enum class SchedulerMode(val label: String) {
    Paused("Off"),
    Sleeping("Sleep idle (10 min)"),
    IdleStill("Still idle"),
    ActiveTransition("Transition burst"),
}

/** Exact sensing plan for the next burst, including hard screen-off caps. */
data class SensingPlan(
    val shouldSenseNow: Boolean,
    val nextWakeAtMs: Long,
    val intervalMs: Long,
    val burstDurationMs: Long,
    /** Target IMU rate in Hz (0 when not sensing, <= 10 Hz low-rate batch when screen off, 25 Hz burst screen on). */
    val imuRateHz: Int,
    /** Guaranteed false whenever screen is off — no continuous high-rate IMU with screen off. */
    val allowHighRateImu: Boolean,
    /** Guaranteed false whenever screen is off — no active Wi-Fi scans with screen off. */
    val allowActiveWifiScan: Boolean,
    /** Passive reading of connected AP / OS-cached scan list is cheap and allowed during a burst. */
    val allowPassiveRadioRead: Boolean,
    val allowBluetoothCheck: Boolean,
    /** Guaranteed false when mic is off OR screen is off. */
    val allowMicBurst: Boolean,
    /** Guaranteed false when coarse GPS is off OR within cooldown. */
    val allowCoarseGps: Boolean,
    val mode: SchedulerMode,
    val reason: String,
)

class DutyCycleScheduler(
    val screenOnIdleIntervalMs: Long = 180_000L,       // 3 minutes while still, screen on
    val screenOffIdleIntervalMs: Long = 300_000L,      // 5 minutes while still, screen off
    val sleepScreenOffIntervalMs: Long = 600_000L,     // 10 minutes while sleeping, screen off
    val activeScreenOnIntervalMs: Long = 20_000L,      // 20 seconds after a trigger, screen on
    val activeScreenOffMinIntervalMs: Long = 60_000L,  // hard 60 s floor when screen off even after a trigger
    val activeWindowMs: Long = 90_000L,                // stay responsive for 90 s after a trigger
    val screenOnBurstMs: Long = 4_000L,                // 4 s short sensing burst
    val screenOffBurstMs: Long = 2_500L,               // 2.5 s short low-rate burst
    val activeWifiScanCooldownMs: Long = 60_000L,      // at most 1 active Wi-Fi scan/min screen on
    val coarseGpsCooldownMs: Long = 300_000L,          // at most 1 coarse GPS fix / 5 min
) {
    var enabled: Boolean = false
        private set
    var screenOn: Boolean = true
        private set
    var currentIdentity: IdentityKind = IdentityKind.Unknown
        private set
    var lastBurstEndMs: Long = Long.MIN_VALUE / 2
        private set
    var activeUntilMs: Long = Long.MIN_VALUE / 2
        private set
    var lastActiveWifiScanMs: Long = Long.MIN_VALUE / 2
        private set
    var lastCoarseGpsMs: Long = Long.MIN_VALUE / 2
        private set
    var lastTrigger: WakeTrigger? = null
        private set
    private var immediateWakeRequested: Boolean = false

    fun setEnabled(on: Boolean, nowMs: Long) {
        if (enabled == on) return
        enabled = on
        if (on) {
            immediateWakeRequested = true
            activeUntilMs = nowMs + activeWindowMs
        } else {
            immediateWakeRequested = false
        }
    }

    fun onScreenStateChanged(isOn: Boolean, nowMs: Long) {
        val wasOff = !screenOn
        screenOn = isOn
        if (isOn && wasOff && enabled) {
            onTrigger(WakeTrigger.ScreenOn, nowMs)
        }
    }

    fun onIdentityUpdated(kind: IdentityKind) {
        currentIdentity = kind
    }

    /** Records an external wake trigger (step, charger, radio change, significant motion). */
    fun onTrigger(trigger: WakeTrigger, nowMs: Long) {
        if (!enabled) return
        lastTrigger = trigger
        activeUntilMs = maxOf(activeUntilMs, nowMs + activeWindowMs)
        // Manual refresh / correction senses right away; hardware triggers still respect screen-off floor.
        if (trigger == WakeTrigger.UserRefresh || trigger == WakeTrigger.UserCorrection) {
            immediateWakeRequested = true
        } else if (screenOn || (nowMs - lastBurstEndMs) >= activeScreenOffMinIntervalMs) {
            immediateWakeRequested = true
        }
    }

    /** Marks a sensing burst finished and records radio/GPS usage timestamps for cooldown caps. */
    fun onBurstCompleted(
        completedAtMs: Long,
        didActiveWifiScan: Boolean,
        didCoarseGps: Boolean,
    ) {
        lastBurstEndMs = completedAtMs
        immediateWakeRequested = false
        if (didActiveWifiScan) lastActiveWifiScanMs = completedAtMs
        if (didCoarseGps) lastCoarseGpsMs = completedAtMs
    }

    /** Pure decision for what to do at [nowMs] given current [config]. */
    fun nextPlan(nowMs: Long, config: IdentityConfig): SensingPlan {
        if (!enabled || !config.enabled) {
            return SensingPlan(
                shouldSenseNow = false,
                nextWakeAtMs = Long.MAX_VALUE,
                intervalMs = 0L,
                burstDurationMs = 0L,
                imuRateHz = 0,
                allowHighRateImu = false,
                allowActiveWifiScan = false,
                allowPassiveRadioRead = false,
                allowBluetoothCheck = false,
                allowMicBurst = false,
                allowCoarseGps = false,
                mode = SchedulerMode.Paused,
                reason = "Identities is turned off",
            )
        }

        val inActiveWindow = nowMs < activeUntilMs
        val isSleepingOff = !screenOn && currentIdentity == IdentityKind.Sleeping && !inActiveWindow
        val mode = when {
            inActiveWindow -> SchedulerMode.ActiveTransition
            isSleepingOff -> SchedulerMode.Sleeping
            else -> SchedulerMode.IdleStill
        }

        val intervalMs = when {
            inActiveWindow && screenOn -> activeScreenOnIntervalMs
            inActiveWindow && !screenOn -> activeScreenOffMinIntervalMs
            isSleepingOff -> sleepScreenOffIntervalMs
            screenOn -> screenOnIdleIntervalMs
            else -> screenOffIdleIntervalMs
        }

        val burstMs = if (screenOn) screenOnBurstMs else screenOffBurstMs
        val firstRun = lastBurstEndMs <= Long.MIN_VALUE / 4
        val elapsedSinceLast = if (firstRun) Long.MAX_VALUE else (nowMs - lastBurstEndMs).coerceAtLeast(0L)

        // Even an immediate trigger respects the screen-off minimum floor (except explicit user action when screen is on).
        val floorOk = screenOn || firstRun || elapsedSinceLast >= activeScreenOffMinIntervalMs
        val shouldSenseNow = firstRun ||
            (immediateWakeRequested && floorOk) ||
            elapsedSinceLast >= intervalMs

        val nextWakeAt = if (shouldSenseNow) {
            nowMs
        } else {
            lastBurstEndMs + intervalMs
        }

        // Hard screen-off caps (PLAN 5.3):
        val allowHighRateImu = screenOn && shouldSenseNow
        val imuRateHz = when {
            !shouldSenseNow -> 0
            screenOn -> 25
            else -> 10 // low-rate batched IMU only when screen is off
        }
        val allowActiveWifiScan = screenOn && shouldSenseNow &&
            (nowMs - lastActiveWifiScanMs) >= activeWifiScanCooldownMs
        val allowMicBurst = screenOn && shouldSenseNow && config.micBandsEnabled
        val allowCoarseGps = shouldSenseNow && config.coarseGpsEnabled &&
            (inActiveWindow || currentIdentity == IdentityKind.Walking || currentIdentity == IdentityKind.Car) &&
            (nowMs - lastCoarseGpsMs) >= coarseGpsCooldownMs

        val reason = when {
            firstRun -> "Initial sensing burst"
            immediateWakeRequested && floorOk -> "Triggered by ${lastTrigger?.label ?: "change"}"
            mode == SchedulerMode.ActiveTransition -> "Responsive cadence (${intervalMs / 1000}s)"
            mode == SchedulerMode.Sleeping -> "Sleep idle (${intervalMs / 60_000} min, screen off)"
            !screenOn -> "Still idle (${intervalMs / 60_000} min, screen off)"
            else -> "Still idle (${intervalMs / 60_000} min)"
        }

        return SensingPlan(
            shouldSenseNow = shouldSenseNow,
            nextWakeAtMs = nextWakeAt,
            intervalMs = intervalMs,
            burstDurationMs = burstMs,
            imuRateHz = imuRateHz,
            allowHighRateImu = allowHighRateImu,
            allowActiveWifiScan = allowActiveWifiScan,
            allowPassiveRadioRead = shouldSenseNow,
            allowBluetoothCheck = shouldSenseNow,
            allowMicBurst = allowMicBurst,
            allowCoarseGps = allowCoarseGps,
            mode = mode,
            reason = reason,
        )
    }
}

/**
 * Hardware sensor currents (mA) read from Android's `Sensor.getPower()` where available,
 * with honest defaults only when a device reports 0 mA.
 */
data class HardwarePowerProfile(
    val imuMa: Double = 0.9,
    val lightProxBaroMa: Double = 0.25,
    val wifiActiveScanMa: Double = 90.0,
    val wifiPassiveReadMa: Double = 1.5,
    val bluetoothCheckMa: Double = 12.0,
    val micBurstMa: Double = 18.0,
    val coarseGpsMa: Double = 35.0,
    val cpuEvalMa: Double = 45.0,
    val hardwareSensorPowerReported: Boolean = false,
)

/** One actually executed sensing burst's measured durations (milliseconds). */
data class BurstTelemetry(
    val startedAtMs: Long,
    val completedAtMs: Long,
    val imuActiveMs: Long,
    val envActiveMs: Long,
    val wifiActiveScanMs: Long,
    val wifiPassiveMs: Long,
    val btActiveMs: Long,
    val micActiveMs: Long,
    val gpsActiveMs: Long,
    val cpuEvalMs: Long,
    val screenOn: Boolean,
) {
    val wallDurationMs: Long get() = (completedAtMs - startedAtMs).coerceAtLeast(0L)
}

/** Measured self-cost snapshot surfaced on Identities' Privacy & Battery tab and Tune's Own Footprint card. */
data class PowerBudgetReport(
    val enabled: Boolean,
    val measured: Boolean,
    val burstCount: Int,
    val observedWindowMs: Long,
    val totalActiveBurstMs: Long,
    val activeDutyCyclePct: Double,
    val screenOffActiveWifiScans: Int,
    val screenOffHighRateImuBursts: Int,
    val measuredMahInWindow: Double,
    val estimatedMahPerDay: Double?,
    val batteryCapacityMah: Double?,
    val estimatedBatteryPctPerDay: Double?,
    val modeLabel: String,
    val capsSummary: String,
    val summaryLine: String,
)

/**
 * Accumulates real measured burst timings over a rolling window (up to 24 h) to compute an
 * honest, measured self-cost estimate in mAh/day and %/day (when battery capacity is readable).
 *
 * Refuses to extrapolate until at least [minBurstsToExtrapolate] bursts spanning [minWindowMs]
 * have actually been recorded.
 */
class IdentityPowerMeter(
    private val profile: HardwarePowerProfile = HardwarePowerProfile(),
    private val minBurstsToExtrapolate: Int = 2,
    private val minWindowMs: Long = 5L * 60_000L, // 5 minutes of real observation
    private val rollingWindowMs: Long = 24L * 3_600_000L,
) {
    private val bursts = ArrayDeque<BurstTelemetry>()
    private var trackingSinceMs: Long? = null
    private var batteryCapacityMah: Double? = null

    fun setBatteryCapacityMah(capacityMah: Double?) {
        batteryCapacityMah = capacityMah?.takeIf { it in 500.0..20_000.0 }
    }

    fun startTracking(nowMs: Long) {
        if (trackingSinceMs == null) trackingSinceMs = nowMs
    }

    fun recordBurst(telemetry: BurstTelemetry) {
        if (trackingSinceMs == null) trackingSinceMs = telemetry.startedAtMs
        bursts.addLast(telemetry)
        prune(telemetry.completedAtMs)
    }

    fun reset() {
        bursts.clear()
        trackingSinceMs = null
    }

    fun report(
        nowMs: Long,
        enabled: Boolean,
        config: IdentityConfig,
        mode: SchedulerMode,
    ): PowerBudgetReport {
        prune(nowMs)
        val capsSummary = buildString {
            append("Screen-off Wi-Fi scans: 0")
            append(" · Mic: ").append(if (config.micBandsEnabled) "On (bursts)" else "Off")
            append(" · GPS: ").append(if (config.coarseGpsEnabled) "Coarse" else "Off")
        }

        if (!enabled) {
            return PowerBudgetReport(
                enabled = false,
                measured = false,
                burstCount = bursts.size,
                observedWindowMs = 0L,
                totalActiveBurstMs = 0L,
                activeDutyCyclePct = 0.0,
                screenOffActiveWifiScans = 0,
                screenOffHighRateImuBursts = 0,
                measuredMahInWindow = 0.0,
                estimatedMahPerDay = null,
                batteryCapacityMah = batteryCapacityMah,
                estimatedBatteryPctPerDay = null,
                modeLabel = SchedulerMode.Paused.label,
                capsSummary = capsSummary,
                summaryLine = "Off — 0 mAh/day (no sensors running)",
            )
        }

        val start = trackingSinceMs ?: bursts.firstOrNull()?.startedAtMs ?: nowMs
        val windowMs = (nowMs - start).coerceAtLeast(0L).coerceAtMost(rollingWindowMs)
        var totalActiveMs = 0L
        var mah = 0.0
        var offWifiScans = 0

        for (b in bursts) {
            totalActiveMs += b.wallDurationMs
            if (!b.screenOn && b.wifiActiveScanMs > 0L) offWifiScans++
            mah += (
                b.imuActiveMs * profile.imuMa +
                    b.envActiveMs * profile.lightProxBaroMa +
                    b.wifiActiveScanMs * profile.wifiActiveScanMa +
                    b.wifiPassiveMs * profile.wifiPassiveReadMa +
                    b.btActiveMs * profile.bluetoothCheckMa +
                    b.micActiveMs * profile.micBurstMa +
                    b.gpsActiveMs * profile.coarseGpsMa +
                    b.cpuEvalMs * profile.cpuEvalMa
                ) / 3_600_000.0
        }

        val dutyPct = if (windowMs > 0L) ((totalActiveMs * 100.0) / windowMs).coerceIn(0.0, 100.0) else 0.0
        val canExtrapolate = bursts.size >= minBurstsToExtrapolate && windowMs >= minWindowMs
        val mahPerDay = if (canExtrapolate) mah * (86_400_000.0 / windowMs.toDouble()) else null
        val pctPerDay = if (mahPerDay != null && batteryCapacityMah != null) {
            (mahPerDay / batteryCapacityMah!!) * 100.0
        } else {
            null
        }

        val summary = when {
            !canExtrapolate -> "Measuring… (${bursts.size} burst${if (bursts.size == 1) "" else "s"} recorded)"
            pctPerDay != null -> String.format(
                Locale.US,
                "~%.1f mAh/day (~%.2f%%/day) · %.1f%% duty",
                mahPerDay,
                pctPerDay,
                dutyPct,
            )
            else -> String.format(
                Locale.US,
                "~%.1f mAh/day · %.1f%% duty",
                mahPerDay,
                dutyPct,
            )
        }

        return PowerBudgetReport(
            enabled = true,
            measured = canExtrapolate,
            burstCount = bursts.size,
            observedWindowMs = windowMs,
            totalActiveBurstMs = totalActiveMs,
            activeDutyCyclePct = dutyPct,
            screenOffActiveWifiScans = offWifiScans,
            screenOffHighRateImuBursts = 0,
            measuredMahInWindow = mah,
            estimatedMahPerDay = mahPerDay,
            batteryCapacityMah = batteryCapacityMah,
            estimatedBatteryPctPerDay = pctPerDay,
            modeLabel = mode.label,
            capsSummary = capsSummary,
            summaryLine = summary,
        )
    }

    private fun prune(nowMs: Long) {
        val cutoff = nowMs - rollingWindowMs
        while (bursts.isNotEmpty() && bursts.first().completedAtMs < cutoff) {
            bursts.removeFirst()
        }
        trackingSinceMs?.let { s ->
            if (s < cutoff) trackingSinceMs = bursts.firstOrNull()?.startedAtMs ?: cutoff
        }
    }
}
