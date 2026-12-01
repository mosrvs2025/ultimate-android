package app.ultimate.tune

import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Kotlin battery, thermal, display, storage, and app-drain coaching engine.
 *
 * Design principles:
 * - Zero Android framework dependencies so every calculation and copy path is unit-tested.
 * - Never fabricate missing numbers: unreadable metrics are reported as unavailable and are not penalised.
 * - Never promise root/kernel/governor/silent-kill features. Every action states its honest [Provenance].
 */
object TuneEngine {
    const val MIN_DRAIN_WINDOW_MS = TuneTimeline.MIN_DRAIN_WINDOW_MS
    const val MAX_DRAIN_WINDOW_MS = TuneTimeline.MAX_DRAIN_WINDOW_MS
    const val HIGH_REFRESH_HZ = 65f
    const val HIGH_TIMEOUT_MS = 60_000L
    const val VERY_HIGH_TIMEOUT_MS = 300_000L
    const val HIGH_BRIGHTNESS_PCT = 70
    const val LARGE_APP_CACHE_BYTES = 20L * 1024L * 1024L
    const val OWN_CACHE_SUGGEST_BYTES = 5L * 1024L * 1024L
    const val HEAVY_BG_APP_SCORE = 30

    /** Runs the full unrooted Tune analysis over [input]. */
    fun analyse(input: TuneInput): TuneReport {
        val tz = TimeZone.getTimeZone(input.timeZoneId)
        val drain = estimateDrainPctPerHour(input.batterySamples, input.chargeSessions)
        val rankedApps = if (input.usageAccess) rankAppDrainers(input.appUsage, input.ownPackages) else emptyList()
        val score = score(input, drain, rankedApps)
        val (thermalHeadline, thermalDetail) = thermalSummary(input.thermal)
        val suggestions = buildSuggestions(input, drain, rankedApps)
        val timeline24h = TuneTimeline.buildTimeline(
            samples = input.batterySamples,
            chargeSessions = input.chargeSessions,
            nowMs = input.measuredAtMs,
            range = TimelineRange.Last24h,
        )
        val timeline7d = TuneTimeline.buildTimeline(
            samples = input.batterySamples,
            chargeSessions = input.chargeSessions,
            nowMs = input.measuredAtMs,
            range = TimelineRange.Last7d,
        )
        val drainBreakdown = TuneTimeline.analyseDrainBreakdown(
            samples = input.batterySamples,
            chargeSessions = input.chargeSessions,
            screenEvents = input.screenEvents,
            usageAccess = input.usageAccess,
            nowMs = input.measuredAtMs,
            timeZone = tz,
        )
        val chargingHabits = TuneTimeline.analyseChargingHabits(
            chargeSessions = input.chargeSessions,
            samples = input.batterySamples,
            nowMs = input.measuredAtMs,
            batteryProtectionReviewed = TuneFixNow.ID_BATTERY_PROTECTION in input.fixNowMemory.reviewedIds,
            timeZone = tz,
        )
        val (fixNow, updatedFixMemory) = TuneFixNow.evaluate(
            input = input,
            drain = drain,
            rankedApps = rankedApps,
            habits = chargingHabits,
            memory = input.fixNowMemory,
        )
        val snapshot = TuneSnapshot(
            atMs = input.measuredAtMs,
            score = score.total,
            drainPctPerHour = drain?.pctPerHour,
            backgroundHeavyApps = if (input.usageAccess) rankedApps.count { it.score >= HEAVY_BG_APP_SCORE } else null,
            refreshRateHz = input.display.refreshRateHz?.roundToInt(),
            brightnessPercent = input.display.brightnessPercent,
            screenTimeoutMs = input.display.screenTimeoutMs,
            batteryTempC = input.thermal.batteryTempC,
            storageFreePct = input.storage.freePercent,
            ultimateCacheBytes = input.storage.ultimateCacheBytes,
            activeUltimateSessions = input.radios.activeUltimateSessions.size,
        )
        return TuneReport(
            measuredAtMs = input.measuredAtMs,
            input = input,
            score = score,
            drainEstimate = drain,
            rankedApps = rankedApps,
            suggestions = suggestions,
            thermalHeadline = thermalHeadline,
            thermalDetail = thermalDetail,
            snapshot = snapshot,
            timeline24h = timeline24h,
            timeline7d = timeline7d,
            drainBreakdown = drainBreakdown,
            fixNow = fixNow,
            updatedFixNowMemory = updatedFixMemory,
            chargingHabits = chargingHabits,
        )
    }

    /**
     * Estimates real unplugged drain (%/hr) from recorded [BatterySample]s.
     *
     * Delegates to [TuneTimeline.estimateDrainPctPerHour]: aggregates total loss / total eligible unplugged time
     * (never an average of rates), requires >= 30 min and >= 2 pp drop for a nonzero rate (0% drop over >= 30 min
     * returns a resolution-limited 0.0%/hr), and excludes charging intervals, reboots, and uncertain states.
     */
    fun estimateDrainPctPerHour(
        samples: List<BatterySample>,
        chargeSessions: List<ChargeSession> = emptyList(),
    ): DrainEstimate? = TuneTimeline.estimateDrainPctPerHour(samples, chargeSessions, MAX_DRAIN_WINDOW_MS)

    /**
     * Ranks third-party apps by likely battery/wakeup drain over the last 24 h using a transparent,
     * deterministic 0..100 heuristic based strictly on observable UsageStatsManager signals.
     */
    fun rankAppDrainers(
        apps: List<AppUsageSample>,
        ownPackages: Set<String> = emptySet(),
    ): List<AppDrainRank> {
        return apps
            .filter { !it.system && it.packageName !in ownPackages }
            .mapNotNull { app ->
                val score = appDrainScore(app)
                if (score <= 0) return@mapNotNull null
                AppDrainRank(
                    packageName = app.packageName,
                    label = app.label.ifBlank { app.packageName },
                    score = score,
                    evidence = buildAppEvidence(app),
                    foregroundMs24h = app.foregroundMs24h,
                    backgroundServiceMs24h = app.backgroundServiceMs24h,
                    openCount24h = app.openCount24h,
                    serviceWakeups24h = app.serviceWakeups24h,
                    observedStandbyBucket = app.observedStandbyBucket,
                    target = TuneTarget.AppBattery(app.packageName),
                )
            }
            .sortedWith(
                compareByDescending<AppDrainRank> { it.score }
                    .thenByDescending { it.backgroundServiceMs24h }
                    .thenByDescending { it.foregroundMs24h }
                    .thenBy { it.label.lowercase(Locale.US) },
            )
    }

    /**
     * Transparent 0..100 likelihood score for a single app:
     * - Background foreground-service runtime: up to 50 pts (linear up to 4 hours).
     * - Silent-background mismatch (ran >= 15 min in background while opened <= 3 times or < 5 min on screen): up to +25 pts.
     * - Service wakeups: up to +15 pts (1 pt per 2 wakeups).
     * - Heavy foreground screen time: up to +15 pts (only above 30 min, linear up to 4 hours).
     * - Always-on background location permission while active: +10 pts.
     */
    fun appDrainScore(app: AppUsageSample): Int {
        val bgMin = app.backgroundServiceMs24h.coerceAtLeast(0L) / 60_000.0
        val fgMin = app.foregroundMs24h.coerceAtLeast(0L) / 60_000.0
        val wakeups = app.serviceWakeups24h.coerceAtLeast(0)

        if (bgMin < 1.0 && fgMin < 15.0 && wakeups < 3) return 0

        val bgPts = ((bgMin / 240.0) * 50.0).coerceIn(0.0, 50.0)
        val silentBgBonus = when {
            bgMin >= 30.0 && (app.openCount24h <= 2 || fgMin < 5.0) -> 25.0
            bgMin >= 15.0 && (app.openCount24h <= 3 || fgMin < 5.0) -> 15.0
            bgMin >= 15.0 && bgMin > fgMin * 2.0 -> 10.0
            else -> 0.0
        }
        val wakeupPts = (wakeups / 2.0).coerceIn(0.0, 15.0)
        val fgPts = if (fgMin > 30.0) (((fgMin - 30.0) / 210.0) * 15.0).coerceIn(0.0, 15.0) else 0.0
        val bgLocPts = if (app.hasBackgroundLocation && (bgMin >= 5.0 || wakeups >= 2 || fgMin >= 15.0)) 10.0 else 0.0

        return (bgPts + silentBgBonus + wakeupPts + fgPts + bgLocPts).roundToInt().coerceIn(0, 100)
    }

    /** Plain-language evidence assembled exclusively from real measured fields. */
    fun buildAppEvidence(app: AppUsageSample): String {
        val parts = mutableListOf<String>()
        if (app.backgroundServiceMs24h >= 60_000L) {
            parts += "Ran ${formatDuration(app.backgroundServiceMs24h)} in background"
        }
        if (app.serviceWakeups24h >= 2) {
            parts += "${app.serviceWakeups24h} service wakeups"
        }
        if (app.foregroundMs24h >= 60_000L) {
            parts += "${formatDuration(app.foregroundMs24h)} on screen"
        }
        when {
            app.openCount24h == 0 && (app.backgroundServiceMs24h >= 60_000L || app.serviceWakeups24h >= 2) ->
                parts += "not opened today"
            app.openCount24h == 1 -> parts += "opened once"
            app.openCount24h == 2 -> parts += "opened twice"
            app.openCount24h > 2 -> parts += "opened ${app.openCount24h} times"
        }
        if (app.hasBackgroundLocation) {
            parts += "background location allowed"
        }
        app.observedStandbyBucket?.takeIf { it != StandbyBucket.Unknown }?.let { b ->
            parts += "bucket: ${b.label}"
        }
        return if (parts.isEmpty()) "Light activity in the last 24 h" else parts.joinToString(" · ")
    }

    /**
     * Computes the 0..100 Battery Settings Score with a full factor breakdown.
     * Unmeasured inputs are kept visible with `measured = false` and contribute 0 deduction.
     */
    fun score(
        input: TuneInput,
        drain: DrainEstimate? = estimateDrainPctPerHour(input.batterySamples, input.chargeSessions),
        rankedApps: List<AppDrainRank> = if (input.usageAccess) rankAppDrainers(input.appUsage, input.ownPackages) else emptyList(),
    ): TuneScore {
        val factors = mutableListOf<ScoreFactor>()

        // 1. Measured drain rate (up to -20)
        if (drain != null) {
            val d = when {
                drain.pctPerHour > 10f -> 20
                drain.pctPerHour > 6f -> 12
                drain.pctPerHour > 3.5f -> 5
                else -> 0
            }
            val durText = formatDuration(drain.windowMinutes * 60_000L)
            val summary = if (drain.resolutionLimited) {
                "0.0%/hr over $durText (resolution-limited, <1% drop)"
            } else {
                "${formatDecimal(drain.pctPerHour)}%/hr over $durText" +
                    if (d == 0) " (steady)" else " (-$d)"
            }
            factors += ScoreFactor("drain", "Observed unplugged drain", 20, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor(
                "drain",
                "Observed unplugged drain",
                20,
                0,
                measured = false,
                summary = "Not enough unplugged history yet (needs 30+ min & ≥ 2% drop, or a clean flat window; not penalised)",
            )
        }

        // 2. Background-heavy apps (up to -20)
        if (input.usageAccess) {
            val heavy = rankedApps.filter { it.score >= HEAVY_BG_APP_SCORE }
            val d = when {
                heavy.size >= 4 -> 20
                heavy.size == 3 -> 15
                heavy.size == 2 -> 10
                heavy.size == 1 -> 5
                else -> 0
            }
            val summary = if (heavy.isEmpty()) {
                "No background-heavy apps in the last 24 h"
            } else {
                "${heavy.size} background-heavy app${plural(heavy.size)} (-$d)"
            }
            factors += ScoreFactor("apps", "Background-heavy apps", 20, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor(
                "apps",
                "Background-heavy apps",
                20,
                0,
                measured = false,
                summary = "Usage access is off (not measured; not penalised)",
            )
        }

        // 3. Display settings (up to -18)
        val disp = input.display
        val dispMeasured = disp.refreshRateHz != null || disp.screenTimeoutMs != null || disp.brightnessPercent != null
        if (dispMeasured) {
            var d = 0
            val notes = mutableListOf<String>()
            if (disp.refreshRateHz != null && disp.refreshRateHz > HIGH_REFRESH_HZ && disp.lowerRefreshOptionHz != null) {
                d += 6
                notes += "${disp.refreshRateHz.roundToInt()} Hz"
            }
            if (disp.screenTimeoutMs != null && disp.screenTimeoutMs >= VERY_HIGH_TIMEOUT_MS) {
                d += 6
                notes += "${formatDuration(disp.screenTimeoutMs)} timeout"
            } else if (disp.screenTimeoutMs != null && disp.screenTimeoutMs > HIGH_TIMEOUT_MS) {
                d += 4
                notes += "${formatDuration(disp.screenTimeoutMs)} timeout"
            }
            val bp = disp.brightnessPercent
            if (bp != null && bp > HIGH_BRIGHTNESS_PCT && disp.adaptiveBrightness == false) {
                d += 6
                notes += "$bp% manual brightness"
            } else if (bp != null && bp >= 85) {
                d += 3
                notes += "$bp% brightness"
            }
            d = d.coerceAtMost(18)
            val summary = if (notes.isEmpty()) "Display power settings look balanced" else "${notes.joinToString(", ")} (-$d)"
            factors += ScoreFactor("display", "Display", 18, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor("display", "Display", 18, 0, measured = false, summary = "Display settings not reported by this phone")
        }

        // 4. Thermal & charging (up to -18)
        val th = input.thermal
        val thermalMeasured = th.batteryTempC != null || th.thermalStatus != null || th.thermalHeadroom != null
        if (thermalMeasured) {
            val temp = th.batteryTempC
            val sev = th.thermalStatus?.severity ?: 0
            val headroom = th.thermalHeadroom
            val d = when {
                sev >= ThermalLevel.Severe.severity || (temp != null && temp >= 45f) || (headroom != null && headroom >= 0.95f) -> 18
                sev == ThermalLevel.Moderate.severity || (temp != null && temp >= 40f) || (headroom != null && headroom >= 0.8f) -> 10
                sev == ThermalLevel.Light.severity || (temp != null && temp >= 37f && th.charging == true) || (temp != null && temp >= 39f) -> 5
                else -> 0
            }
            val summary = when {
                d == 0 -> listOfNotNull(
                    temp?.let { "${formatDecimal(it)} °C" },
                    th.thermalStatus?.label,
                ).joinToString(" · ").ifBlank { "Cool" }
                else -> listOfNotNull(
                    temp?.let { "${formatDecimal(it)} °C" },
                    th.thermalStatus?.takeIf { it.severity > 0 }?.label,
                    if (th.charging == true) "while charging" else null,
                ).joinToString(" · ") + " (-$d)"
            }
            factors += ScoreFactor("thermal", "Thermal & charging", 18, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor("thermal", "Thermal & charging", 18, 0, measured = false, summary = "Thermal sensors did not report a value")
        }

        // 5. Radios & Ultimate's own live sensor footprint (up to -10)
        val r = input.radios
        val radiosMeasured = r.wifiOn != null || r.bluetoothOn != null || r.locationOn != null || r.activeUltimateSessions.isNotEmpty()
        if (radiosMeasured) {
            var d = 0
            val notes = mutableListOf<String>()
            val radiosOn = listOfNotNull(
                if (r.wifiOn == true) "Wi-Fi" else null,
                if (r.bluetoothOn == true) "Bluetooth" else null,
                if (r.locationOn == true) "Location" else null,
            )
            if (radiosOn.size >= 3 && r.airplaneModeOn != true) {
                d += 3
                notes += "${radiosOn.joinToString(" + ")} on"
            }
            val liveCount = r.activeUltimateSessions.size
            if (liveCount > 0) {
                val sessPenalty = (liveCount * 4).coerceAtMost(7)
                d += sessPenalty
                notes += "$liveCount active Ultimate sensor session${plural(liveCount)}"
            }
            d = d.coerceAtMost(10)
            val summary = if (notes.isEmpty()) "Radios and Ultimate sensors look calm" else "${notes.joinToString(" · ")} (-$d)"
            factors += ScoreFactor("radios", "Radios & Ultimate sensors", 10, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor("radios", "Radios & Ultimate sensors", 10, 0, measured = false, summary = "Radio state not reported")
        }

        // 6. Storage pressure & large caches (up to -10)
        val st = input.storage
        val storageMeasured = st.totalBytes > 0L
        if (storageMeasured) {
            val freePct = st.freePercent ?: 100
            val bigCacheBytes = st.appCaches?.sumOf { it.cacheBytes } ?: 0L
            val d = when {
                freePct < 10 -> 10
                freePct < 15 -> 5
                bigCacheBytes >= 1_500L * 1024L * 1024L -> 4
                else -> 0
            }
            val summary = when {
                freePct < 15 -> "$freePct% storage free (${formatSize(st.freeBytes)}) (-$d)"
                d > 0 -> "${formatSize(bigCacheBytes)} in app caches (-$d)"
                else -> "$freePct% free (${formatSize(st.freeBytes)})"
            }
            factors += ScoreFactor("storage", "Storage & cache", 10, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor("storage", "Storage & cache", 10, 0, measured = false, summary = "Storage capacity not reported")
        }

        // 7. Battery health & cycles (up to -4)
        val healthMeasured = th.batteryHealth != null || th.batteryCycles != null
        if (healthMeasured) {
            var d = 0
            val notes = mutableListOf<String>()
            if (th.batteryHealth != null && th.batteryHealth != "Good") {
                d += 4
                notes += "Health: ${th.batteryHealth}"
            } else if (th.batteryCycles != null && th.batteryCycles >= 800) {
                d += 2
                notes += "${th.batteryCycles} cycles"
            }
            d = d.coerceAtMost(4)
            val summary = if (notes.isEmpty()) {
                listOfNotNull(th.batteryHealth, th.batteryCycles?.let { "$it cycles" }).joinToString(" · ")
            } else {
                "${notes.joinToString(" · ")} (-$d)"
            }
            factors += ScoreFactor("health", "Battery health", 4, d, measured = true, summary = summary)
        } else {
            factors += ScoreFactor("health", "Battery health", 4, 0, measured = false, summary = "Battery health/cycles not reported")
        }

        val totalDeduction = factors.sumOf { it.deduction }
        val total = (100 - totalDeduction).coerceIn(0, 100)
        val measuredCount = factors.count { it.measured }
        return TuneScore(
            total = total,
            verdict = verdict(total, measuredCount),
            measuredCount = measuredCount,
            totalFactors = factors.size,
            breakdown = factors,
        )
    }

    fun verdict(score: Int, measuredCount: Int = 7): String = when {
        measuredCount <= 2 -> "Partial read — enable usage access for a fuller picture"
        score >= 90 -> "Running lean"
        score >= 75 -> "Solid, a few easy wins"
        score >= 55 -> "Room to tune"
        else -> "Heavy load — worth trimming"
    }

    /** Plain-language thermal & charging headline + advice. */
    fun thermalSummary(th: ThermalChargingFacts): Pair<String, String> {
        val temp = th.batteryTempC
        val status = th.thermalStatus
        val charging = th.charging == true
        val watts = th.estimatedWatts
        val fastCharging = charging && ((watts != null && watts >= 12f) || th.plugged == PluggedType.Ac)

        return when {
            status != null && status.severity >= ThermalLevel.Severe.severity -> {
                val t = temp?.let { " (${formatDecimal(it)} °C)" } ?: ""
                "Thermal throttling active$t" to
                    "Android is slowing the chip to protect the battery. Close heavy apps, unplug if charging, and let the phone cool."
            }
            temp != null && temp >= 45f -> {
                "Battery is hot (${formatDecimal(temp)} °C)" to
                    if (charging) "Unplug for a few minutes and take the case off — heat while charging wears cells fastest."
                    else "Let the phone rest out of direct sun and pause games, camera or video recording."
            }
            charging && th.plugged == PluggedType.Wireless && (temp != null && temp >= 37f || (status?.severity ?: 0) >= ThermalLevel.Light.severity) -> {
                val t = temp?.let { " (${formatDecimal(it)} °C)" } ?: ""
                "Warm on the wireless pad$t" to
                    "Wireless charging runs warmer than a cable. Take the case off or switch to a cable if it feels hot."
            }
            fastCharging && (temp != null && temp >= 38f || (status?.severity ?: 0) >= ThermalLevel.Light.severity) -> {
                val t = temp?.let { " (${formatDecimal(it)} °C)" } ?: ""
                "Warm while fast-charging$t" to
                    "Take the case off and avoid heavy apps until it cools — keeping charge sessions below ~40 °C extends battery lifespan."
            }
            temp != null && temp >= 40f || status == ThermalLevel.Moderate -> {
                val t = temp?.let { " (${formatDecimal(it)} °C)" } ?: ""
                "Running warm$t" to
                    "Check the Apps tab for background wakeups or high screen brightness, and give the phone a brief breather."
            }
            charging && th.batteryPercent != null && th.batteryPercent >= 95 -> {
                "Nearly full on the charger (${th.batteryPercent}%)" to
                    "Unplugging once charged (or using your phone's built-in 80–85% charge limit) protects lifetime battery health — it does not add runtime today."
            }
            temp == null && status == null -> {
                "Thermal data not reported" to
                    "This device did not expose battery temperature or thermal status to the app."
            }
            else -> {
                val parts = listOfNotNull(
                    temp?.let { "${formatDecimal(it)} °C" },
                    status?.label,
                    th.plugged?.label,
                    watts?.let { "${formatDecimal(it)} W" },
                )
                "Cool and steady" to
                    if (parts.isEmpty()) "No thermal pressure detected." else "${parts.joinToString(" · ")} — no thermal throttling."
            }
        }
    }

    /** Generates prioritised, provenance-labelled coaching suggestions from measured facts. */
    fun buildSuggestions(
        input: TuneInput,
        drain: DrainEstimate?,
        rankedApps: List<AppDrainRank>,
    ): List<TuneSuggestion> = buildList {
        // 1. Usage access prompt if missing
        if (!input.usageAccess) {
            add(
                TuneSuggestion(
                    id = "grant-usage-access",
                    category = TuneCategory.Apps,
                    priority = TunePriority.High,
                    title = "Allow usage access to spot draining apps",
                    detail = "Lets Tune read 24-hour foreground/background runtimes and real app cache sizes on this phone. Nothing leaves the device.",
                    evidence = "Usage access is currently off",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Open usage access",
                    target = TuneTarget.UsageAccess,
                ),
            )
        } else {
            // Top background-heavy app drainers (top 2 surfaced in overview suggestions)
            rankedApps.filter { it.score >= HEAVY_BG_APP_SCORE }.take(2).forEach { app ->
                add(
                    TuneSuggestion(
                        id = "app-drain-${app.packageName}",
                        category = TuneCategory.Apps,
                        priority = if (app.score >= 55) TunePriority.High else TunePriority.Medium,
                        title = "Review background battery for ${app.label}",
                        detail = "Restrict background activity in system Settings if you do not need it running in the background. Note: restricting apps can delay messaging, alarms, wearables, or VPNs.",
                        evidence = app.evidence,
                        provenance = Provenance.SystemSetting,
                        actionLabel = "Review background battery",
                        target = app.target,
                    ),
                )
            }
        }

        // 2. Thermal / charging advice
        val th = input.thermal
        val temp = th.batteryTempC
        val sev = th.thermalStatus?.severity ?: 0
        if (sev >= ThermalLevel.Moderate.severity || (temp != null && temp >= 40f)) {
            val (h, d) = thermalSummary(th)
            add(
                TuneSuggestion(
                    id = "thermal-hot",
                    category = TuneCategory.Thermal,
                    priority = TunePriority.High,
                    title = h,
                    detail = d,
                    evidence = listOfNotNull(
                        temp?.let { "${formatDecimal(it)} °C" },
                        th.thermalStatus?.label,
                        th.thermalHeadroom?.let { "headroom ${(it * 100).roundToInt()}%" },
                    ).joinToString(" · ").ifBlank { "Elevated thermal state" },
                    provenance = Provenance.Suggestion,
                ),
            )
        } else if (th.charging == true && (sev >= ThermalLevel.Light.severity || (temp != null && temp >= 37.5f))) {
            val (h, d) = thermalSummary(th)
            add(
                TuneSuggestion(
                    id = "thermal-warm-charging",
                    category = TuneCategory.Thermal,
                    priority = TunePriority.Medium,
                    title = h,
                    detail = d,
                    evidence = listOfNotNull(
                        temp?.let { "${formatDecimal(it)} °C" },
                        th.plugged?.label,
                        th.estimatedWatts?.let { "${formatDecimal(it)} W" },
                    ).joinToString(" · "),
                    provenance = Provenance.Suggestion,
                ),
            )
        }

        if (th.batteryHealth != null && th.batteryHealth != "Good") {
            add(
                TuneSuggestion(
                    id = "battery-health",
                    category = TuneCategory.Thermal,
                    priority = TunePriority.High,
                    title = "Battery reports ${th.batteryHealth.lowercase(Locale.US)}",
                    detail = "Check Android's battery page and avoid high heat or deep discharges; the cell may need service.",
                    evidence = listOfNotNull("Health: ${th.batteryHealth}", th.batteryCycles?.let { "$it cycles" }).joinToString(" · "),
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Battery settings",
                    target = TuneTarget.BatteryUsage,
                ),
            )
        } else if (th.batteryCycles != null && th.batteryCycles >= 800) {
            add(
                TuneSuggestion(
                    id = "battery-cycles",
                    category = TuneCategory.Thermal,
                    priority = TunePriority.Low,
                    title = "Battery has ${th.batteryCycles} charge cycles",
                    detail = "Typical phone batteries hold ~80% capacity after 500–800 cycles. Battery Saver stretches today's runtime; an 80–85% charge limit protects long-term cell lifespan.",
                    evidence = "${th.batteryCycles} cycles reported",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Battery saver",
                    target = TuneTarget.BatterySaver,
                ),
            )
        }

        // 3. High drain rate coaching
        if (drain != null && drain.pctPerHour > 6f && th.powerSaveMode != true) {
            add(
                TuneSuggestion(
                    id = "high-drain-saver",
                    category = TuneCategory.Apps,
                    priority = TunePriority.High,
                    title = "Measured drain is ${formatDecimal(drain.pctPerHour)}%/hr",
                    detail = "Turn on Battery Saver or Adaptive Battery while away from a charger, and check which apps used the most power in Android's own battery breakdown.",
                    evidence = TuneFixNow.formatDrainEvidence(drain),
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Open battery usage",
                    target = TuneTarget.BatteryUsage,
                ),
            )
        }

        // 4. Display suggestions
        val disp = input.display
        val lowerHz = disp.lowerRefreshOptionHz
        if (disp.refreshRateHz != null && disp.refreshRateHz > HIGH_REFRESH_HZ && lowerHz != null) {
            add(
                TuneSuggestion(
                    id = "display-refresh-rate",
                    category = TuneCategory.Display,
                    priority = TunePriority.Medium,
                    title = "Screen is running at ${disp.refreshRateHz.roundToInt()} Hz",
                    detail = "Switching to $lowerHz Hz or adaptive motion smoothness in Display settings can noticeably extend screen-on time.",
                    evidence = "Current: ${disp.refreshRateHz.roundToInt()} Hz · lower mode available: $lowerHz Hz",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Display settings",
                    target = TuneTarget.DisplaySettings,
                ),
            )
        }
        if (disp.screenTimeoutMs != null && disp.screenTimeoutMs > HIGH_TIMEOUT_MS) {
            add(
                TuneSuggestion(
                    id = "display-timeout",
                    category = TuneCategory.Display,
                    priority = if (disp.screenTimeoutMs >= VERY_HIGH_TIMEOUT_MS) TunePriority.Medium else TunePriority.Low,
                    title = "Screen stays awake for ${formatDuration(disp.screenTimeoutMs)}",
                    detail = "Lowering screen timeout to 30 s or 1 min avoids wasting screen power when you set the phone down.",
                    evidence = "Screen timeout: ${formatDuration(disp.screenTimeoutMs)}",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Display settings",
                    target = TuneTarget.DisplaySettings,
                ),
            )
        }
        val bp = disp.brightnessPercent
        if (bp != null && bp > HIGH_BRIGHTNESS_PCT) {
            val detail = if (disp.adaptiveBrightness == false) {
                "Manual brightness is set high and Adaptive Brightness is off. Turning on Adaptive Brightness lets the screen dim indoors."
            } else {
                "Brightness is high right now — dimming a notch outdoors or indoors saves display power immediately."
            }
            add(
                TuneSuggestion(
                    id = "display-brightness",
                    category = TuneCategory.Display,
                    priority = if (disp.adaptiveBrightness == false) TunePriority.Medium else TunePriority.Low,
                    title = "Display brightness is at $bp%",
                    detail = detail,
                    evidence = "Brightness $bp% · Adaptive brightness: ${yesNo(disp.adaptiveBrightness)}",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Display settings",
                    target = TuneTarget.DisplaySettings,
                ),
            )
        }
        val maxAnim = listOfNotNull(disp.animatorScale, disp.transitionScale, disp.windowScale).maxOrNull()
        if (maxAnim != null && maxAnim > 1.01f) {
            add(
                TuneSuggestion(
                    id = "display-animator-slow",
                    category = TuneCategory.Display,
                    priority = TunePriority.Medium,
                    title = "System animations are slowed (${formatDecimal(maxAnim)}x)",
                    detail = "Animator scales above 1.0x make every screen transition feel sluggish. Setting them to 0.5x or 1.0x in Developer options makes the phone feel snappier.",
                    evidence = animatorSummary(disp),
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Developer options",
                    target = TuneTarget.DeveloperOptions,
                ),
            )
        } else if (maxAnim != null && maxAnim >= 0.95f && disp.developerOptionsEnabled == true) {
            add(
                TuneSuggestion(
                    id = "display-animator-snappy",
                    category = TuneCategory.Display,
                    priority = TunePriority.Low,
                    title = "Make transitions feel twice as quick (0.5x)",
                    detail = "Developer options are already on. Lowering Window, Transition and Animator scales from 1.0x to 0.5x makes navigation feel faster without changing hardware speed.",
                    evidence = animatorSummary(disp),
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Developer options",
                    target = TuneTarget.DeveloperOptions,
                ),
            )
        }

        // 5. Storage & cache
        val st = input.storage
        if (st.ultimateCacheBytes >= OWN_CACHE_SUGGEST_BYTES) {
            add(
                TuneSuggestion(
                    id = "storage-own-cache",
                    category = TuneCategory.Storage,
                    priority = TunePriority.Medium,
                    title = "Clear Ultimate's own cache (${formatSize(st.ultimateCacheBytes)})",
                    detail = "Frees storage space (not a battery win) by deleting temporary files in Ultimate's cache folders only. Recordings, saved looks and settings stay untouched.",
                    evidence = "Measured in Ultimate's cache directories",
                    provenance = Provenance.OwnAppAction,
                    actionLabel = "Clear Ultimate cache",
                    ownAction = OwnAction.ClearUltimateCache,
                ),
            )
        }
        val freePct = st.freePercent
        if (freePct != null && freePct < 15) {
            add(
                TuneSuggestion(
                    id = "storage-low",
                    category = TuneCategory.Storage,
                    priority = if (freePct < 10) TunePriority.High else TunePriority.Medium,
                    title = "Storage is getting tight ($freePct% free)",
                    detail = "Flash storage slows down when nearly full and app updates can fail. Open Android's storage manager to clear space.",
                    evidence = "${formatSize(st.freeBytes)} free of ${formatSize(st.totalBytes)}",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Storage manager",
                    target = TuneTarget.StorageManager,
                ),
            )
        }
        val biggestCache = st.appCaches?.filter { it.cacheBytes >= LARGE_APP_CACHE_BYTES }?.maxByOrNull { it.cacheBytes }
        if (biggestCache != null) {
            add(
                TuneSuggestion(
                    id = "storage-app-cache-${biggestCache.packageName}",
                    category = TuneCategory.Storage,
                    priority = if (biggestCache.cacheBytes >= 250L * 1024L * 1024L) TunePriority.Medium else TunePriority.Low,
                    title = "${biggestCache.label} holds ${formatSize(biggestCache.cacheBytes)} of cache",
                    detail = "Android doesn't let one app wipe another app's cache automatically. Tap below to open App info → Storage & cache.",
                    evidence = "Cache ${formatSize(biggestCache.cacheBytes)} · total ${formatSize(biggestCache.totalBytes)}",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Open app storage",
                    target = TuneTarget.AppDetails(biggestCache.packageName),
                ),
            )
        }

        // 6. Ultimate's own live sensor/mesh sessions
        input.radios.activeUltimateSessions.forEach { session ->
            add(
                TuneSuggestion(
                    id = "own-session-${session.id}",
                    category = TuneCategory.OwnBudget,
                    priority = if (session.sensitive) TunePriority.High else TunePriority.Medium,
                    title = "Ultimate is running ${session.module}",
                    detail = "${session.label}. Stop it when you aren't using it so Ultimate's own sensors don't undo your battery savings.",
                    evidence = "Live session inside Ultimate",
                    provenance = Provenance.OwnAppAction,
                    actionLabel = "Stop ${session.module}",
                    ownAction = OwnAction.StopUltimateSession(session.id),
                ),
            )
        }

        // 7. Radios check when all three major radios are on simultaneously
        val r = input.radios
        if (r.wifiOn == true && r.bluetoothOn == true && r.locationOn == true && r.airplaneModeOn != true) {
            add(
                TuneSuggestion(
                    id = "radios-all-on",
                    category = TuneCategory.Radios,
                    priority = TunePriority.Low,
                    title = "Wi-Fi, Bluetooth and Location are all on",
                    detail = "Fine if you are using them, but switching off unused radios or enabling Adaptive Battery helps idle standby.",
                    evidence = "Wi-Fi on · Bluetooth on · Location on",
                    provenance = Provenance.SystemSetting,
                    actionLabel = "Adaptive battery",
                    target = TuneTarget.AdaptiveBattery,
                ),
            )
        }
    }.sortedBy { it.priority.ordinal }

    /** Compares a saved baseline [before] snapshot against a newer [after] snapshot. */
    fun compareSnapshots(before: TuneSnapshot, after: TuneSnapshot): TuneComparison {
        val scoreDelta = after.score - before.score
        val elapsedMin = ((after.atMs - before.atMs) / 60_000L).coerceAtLeast(0L)
        val changes = mutableListOf<SnapshotMetricDelta>()

        if (before.drainPctPerHour != null && after.drainPctPerHour != null && abs(after.drainPctPerHour - before.drainPctPerHour) >= 0.2f) {
            changes += SnapshotMetricDelta(
                label = "Drain rate",
                before = "${formatDecimal(before.drainPctPerHour)}%/hr",
                after = "${formatDecimal(after.drainPctPerHour)}%/hr",
                improved = after.drainPctPerHour < before.drainPctPerHour,
            )
        }
        if (before.backgroundHeavyApps != null && after.backgroundHeavyApps != null && before.backgroundHeavyApps != after.backgroundHeavyApps) {
            changes += SnapshotMetricDelta(
                label = "Background-heavy apps",
                before = "${before.backgroundHeavyApps}",
                after = "${after.backgroundHeavyApps}",
                improved = after.backgroundHeavyApps < before.backgroundHeavyApps,
            )
        }
        if (before.refreshRateHz != null && after.refreshRateHz != null && before.refreshRateHz != after.refreshRateHz) {
            changes += SnapshotMetricDelta(
                label = "Refresh rate",
                before = "${before.refreshRateHz} Hz",
                after = "${after.refreshRateHz} Hz",
                improved = after.refreshRateHz < before.refreshRateHz,
            )
        }
        if (before.brightnessPercent != null && after.brightnessPercent != null && abs(after.brightnessPercent - before.brightnessPercent) >= 5) {
            changes += SnapshotMetricDelta(
                label = "Brightness",
                before = "${before.brightnessPercent}%",
                after = "${after.brightnessPercent}%",
                improved = after.brightnessPercent < before.brightnessPercent,
            )
        }
        if (before.screenTimeoutMs != null && after.screenTimeoutMs != null && before.screenTimeoutMs != after.screenTimeoutMs) {
            changes += SnapshotMetricDelta(
                label = "Screen timeout",
                before = formatDuration(before.screenTimeoutMs),
                after = formatDuration(after.screenTimeoutMs),
                improved = after.screenTimeoutMs < before.screenTimeoutMs,
            )
        }
        if (before.batteryTempC != null && after.batteryTempC != null && abs(after.batteryTempC - before.batteryTempC) >= 1.0f) {
            changes += SnapshotMetricDelta(
                label = "Battery temperature",
                before = "${formatDecimal(before.batteryTempC)} °C",
                after = "${formatDecimal(after.batteryTempC)} °C",
                improved = after.batteryTempC < before.batteryTempC,
            )
        }
        if (abs(after.ultimateCacheBytes - before.ultimateCacheBytes) >= 512L * 1024L) {
            changes += SnapshotMetricDelta(
                label = "Ultimate cache",
                before = formatSize(before.ultimateCacheBytes),
                after = formatSize(after.ultimateCacheBytes),
                improved = after.ultimateCacheBytes < before.ultimateCacheBytes,
            )
        }
        if (before.activeUltimateSessions != after.activeUltimateSessions) {
            changes += SnapshotMetricDelta(
                label = "Ultimate live sensors",
                before = "${before.activeUltimateSessions}",
                after = "${after.activeUltimateSessions}",
                improved = after.activeUltimateSessions < before.activeUltimateSessions,
            )
        }

        val summary = when {
            scoreDelta > 0 -> "Score rose by +$scoreDelta (${before.score} → ${after.score})"
            scoreDelta < 0 -> "Score dipped by $scoreDelta (${before.score} → ${after.score})"
            changes.isNotEmpty() -> "Score steady at ${after.score} (${changes.size} metric${plural(changes.size)} shifted)"
            else -> "No measurable change yet since the baseline snapshot"
        }
        return TuneComparison(
            before = before,
            after = after,
            scoreDelta = scoreDelta,
            elapsedMinutes = elapsedMin,
            changes = changes,
            summary = summary,
        )
    }

    fun animatorSummary(disp: DisplayFacts): String {
        val parts = listOfNotNull(
            disp.windowScale?.let { "Window ${formatDecimal(it)}x" },
            disp.transitionScale?.let { "Transition ${formatDecimal(it)}x" },
            disp.animatorScale?.let { "Animator ${formatDecimal(it)}x" },
        )
        return if (parts.isEmpty()) "Not reported" else parts.joinToString(" · ")
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours} h ${mins} m"
            hours > 0L -> "${hours} h"
            mins > 0L -> "${mins} m"
            else -> "${secs} s"
        }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "${bytes shr 10} KB"
        else -> "$bytes B"
    }

    fun formatDecimal(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun yesNo(v: Boolean?) = when (v) {
        true -> "On"
        false -> "Off"
        null -> "Not reported"
    }

    private fun plural(n: Int) = if (n == 1) "" else "s"
}
