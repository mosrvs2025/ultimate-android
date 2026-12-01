package app.ultimate.tune

import kotlin.math.roundToInt

/** How a Tune card acts, shown openly on every suggestion so nothing pretends to do more than an unrooted app can. */
enum class Provenance(val badge: String) {
    /** Coaching advice only; nothing is opened or changed automatically. */
    Suggestion("Suggestion"),
    /** Opens an Android system settings page where you review and confirm any change. */
    SystemSetting("Opens a system setting you confirm"),
    /** Acts only inside Ultimate itself (e.g. clearing Ultimate's own cache or stopping an active Ultimate sensor session). */
    OwnAppAction("Runs inside Ultimate only"),
}

enum class TuneCategory(val label: String) {
    Apps("Apps"),
    Display("Display"),
    Thermal("Thermal & charging"),
    Storage("Storage & cache"),
    Radios("Radios"),
    OwnBudget("Ultimate footprint"),
}

enum class TunePriority { High, Medium, Low }

/** Android PowerManager thermal status (API 29+), mapped cleanly so pure logic stays Android-free. */
enum class ThermalLevel(val label: String, val severity: Int) {
    None("Cool", 0),
    Light("Slightly warm", 1),
    Moderate("Warm", 2),
    Severe("Hot (throttling)", 3),
    Critical("Critical heat", 4),
    Emergency("Emergency heat", 5),
    Shutdown("Thermal shutdown", 6),
}

enum class PluggedType(val label: String) {
    Unplugged("On battery"),
    Ac("AC charger"),
    Usb("USB"),
    Wireless("Wireless"),
    Dock("Dock"),
}

/** Battery charging state mapped cleanly from BatteryManager.EXTRA_STATUS. */
enum class ChargingStatus(val label: String) {
    Unknown("Unknown"),
    Charging("Charging"),
    Discharging("Discharging"),
    NotCharging("Not charging"),
    Full("Full"),
}

/** Where a battery sample originated, tracked so throttle rules and audit logs stay transparent. */
enum class SampleSource(val code: String, val label: String) {
    TuneRefresh("tune_refresh", "Tune refresh"),
    LauncherResume("launcher_resume", "Launcher resume"),
    ChargeCallback("charge_callback", "Charger change"),
    RulesCallback("rules_callback", "Rules service"),
    HomeResume("home_resume", "Home dashboard"),
    Legacy("legacy", "Legacy sample"),
    ;

    companion object {
        fun fromCode(code: String?): SampleSource = entries.firstOrNull { it.code == code } ?: Legacy
    }
}

/** App standby bucket as defined by Android UsageStatsManager. */
enum class StandbyBucket(val label: String) {
    Exempted("Exempted"),
    Active("Active"),
    WorkingSet("Working set"),
    Frequent("Frequent"),
    Rare("Rare"),
    Restricted("Restricted"),
    Unknown("Not reported"),
}

/** One app's measured usage in the last 24 hours from UsageStatsManager. */
data class AppUsageSample(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val foregroundMs24h: Long,
    val backgroundServiceMs24h: Long,
    val visibleMs24h: Long = 0L,
    val openCount24h: Int = 0,
    val serviceWakeups24h: Int = 0,
    val lastUsedAt: Long = 0L,
    val hasBackgroundLocation: Boolean = false,
    /** Only filled if Android emitted a STANDBY_BUCKET_CHANGED event; Android hides getAppStandbyBucket(pkg) from third-party apps. */
    val observedStandbyBucket: StandbyBucket? = null,
)

/** Ranked likely battery/wakeup drainer with a transparent 0..100 score and plain-language evidence. */
data class AppDrainRank(
    val packageName: String,
    val label: String,
    val score: Int,
    val evidence: String,
    val foregroundMs24h: Long,
    val backgroundServiceMs24h: Long,
    val openCount24h: Int,
    val serviceWakeups24h: Int,
    val observedStandbyBucket: StandbyBucket?,
    val target: TuneTarget,
)

/** Read-only display facts; null means the device did not report that field. */
data class DisplayFacts(
    val refreshRateHz: Float?,
    val supportedRefreshRatesHz: List<Float> = emptyList(),
    val screenTimeoutMs: Long?,
    val brightnessRaw: Int?,
    val adaptiveBrightness: Boolean?,
    val animatorScale: Float?,
    val transitionScale: Float?,
    val windowScale: Float?,
    val developerOptionsEnabled: Boolean?,
) {
    val brightnessPercent: Int?
        get() = brightnessRaw?.let { ((it.coerceIn(0, 255) * 100f) / 255f).roundToInt() }

    /** Lowest supported refresh rate below the current one, if the display offers a lower step (e.g. 60 Hz on a 120 Hz screen). */
    val lowerRefreshOptionHz: Int?
        get() {
            val cur = refreshRateHz ?: return null
            return supportedRefreshRatesHz
                .map { it.roundToInt() }
                .filter { it in 30 until (cur.roundToInt() - 10) }
                .minOrNull()
        }
}

/** Thermal and battery/charging readings; null fields mean Android or the hardware did not report them. */
data class ThermalChargingFacts(
    val thermalStatus: ThermalLevel?,
    /** PowerManager.getThermalHeadroom (API 30+); 0.0 = cool, 1.0 = throttling threshold, null if unsupported/NaN. */
    val thermalHeadroom: Float?,
    val batteryPercent: Int?,
    val batteryTempC: Float?,
    val batteryVoltageMv: Int?,
    /** Instantaneous current in microamperes (magnitude or signed depending on OEM); null if unavailable. */
    val currentNowUa: Int?,
    val charging: Boolean?,
    val plugged: PluggedType?,
    val batteryHealth: String?,
    val batteryCycles: Int?,
    val powerSaveMode: Boolean?,
    /** Battery charge counter in microampere-hours (BATTERY_PROPERTY_CHARGE_COUNTER); null when unsupported (never 0). */
    val chargeCounterUah: Long? = null,
) {
    /** Approximate power draw or charge rate in watts when both current and voltage are reported, else null. */
    val estimatedWatts: Float?
        get() {
            val ua = currentNowUa ?: return null
            val mv = batteryVoltageMv ?: return null
            if (ua == 0 || mv <= 0) return null
            val amps = kotlin.math.abs(ua.toLong()) / 1_000_000.0
            val volts = mv / 1_000.0
            val watts = (amps * volts).toFloat()
            return if (watts in 0.05f..250f) watts else null
        }
}

/** One app's measured storage footprint from StorageStatsManager. */
data class AppCacheEntry(
    val packageName: String,
    val label: String,
    val cacheBytes: Long,
    val dataBytes: Long,
    val appBytes: Long,
) {
    val totalBytes: Long get() = appBytes + dataBytes + cacheBytes
}

data class StorageFacts(
    val totalBytes: Long,
    val freeBytes: Long,
    val ultimateCacheBytes: Long,
    /** Null when usage access is not granted so the UI never pretends caches are 0. */
    val appCaches: List<AppCacheEntry>?,
) {
    val freePercent: Int?
        get() = if (totalBytes > 0L) ((freeBytes * 100.0) / totalBytes).roundToInt().coerceIn(0, 100) else null
}

/** One active live session owned by Ultimate itself (e.g. Echo, Spatial). */
data class ActiveSessionInfo(
    val id: String,
    val module: String,
    val label: String,
    val sensitive: Boolean,
    val startedAt: Long,
)

/** Measured self-cost summary from Ultimate's Identities engine, surfaced in Tune's Ultimate budget section. */
data class IdentitiesBudgetSnapshot(
    val enabled: Boolean,
    val measured: Boolean,
    val burstCount: Int,
    val activeDutyCyclePct: Double,
    val estimatedMahPerDay: Double?,
    val estimatedBatteryPctPerDay: Double?,
    val modeLabel: String,
    val capsSummary: String,
    val summaryLine: String,
)

data class RadioAndFootprint(
    val wifiOn: Boolean?,
    val bluetoothOn: Boolean?,
    val locationOn: Boolean?,
    val airplaneModeOn: Boolean?,
    val activeUltimateSessions: List<ActiveSessionInfo> = emptyList(),
    val identitiesBudget: IdentitiesBudgetSnapshot? = null,
)

/**
 * One timestamped battery sample stored in the shared opportunistic repository.
 * Uses [elapsedRealtimeMs] (with [bootCount]) for intra-boot durations and reboot detection,
 * and [wallTimeMs] for chart axis labels. Unsupported readings are null, never 0.
 */
data class BatterySample(
    val wallTimeMs: Long,
    val levelPercent: Int,
    val charging: Boolean,
    val elapsedRealtimeMs: Long? = null,
    val pluggedType: PluggedType? = null,
    val chargingStatus: ChargingStatus = if (charging) ChargingStatus.Charging else ChargingStatus.Discharging,
    val temperatureDeciC: Int? = null,
    val chargeCounterUah: Long? = null,
    val interactive: Boolean? = null,
    val powerSaveMode: Boolean? = null,
    val source: SampleSource = SampleSource.TuneRefresh,
    val bootCount: Int? = null,
) {
    /** Compatibility aliases for existing readers. */
    val atMs: Long get() = wallTimeMs
    val levelPct: Int get() = levelPercent

    /**
     * Definite charging state:
     * - `true` when charging, full, or plugged in (including paused AC/USB/wireless charge protection).
     * - `false` when clearly discharging / unplugged.
     * - `null` when uncertain (e.g. [ChargingStatus.Unknown], or [ChargingStatus.NotCharging] without confirming unplugged);
     *   uncertain intervals are excluded from discharge math.
     */
    val definiteChargingState: Boolean?
        get() = when {
            chargingStatus == ChargingStatus.Unknown -> null
            chargingStatus == ChargingStatus.Charging || chargingStatus == ChargingStatus.Full -> true
            pluggedType != null && pluggedType != PluggedType.Unplugged -> true
            charging -> true
            chargingStatus == ChargingStatus.NotCharging ->
                if (pluggedType == PluggedType.Unplugged) false else null
            chargingStatus == ChargingStatus.Discharging -> false
            else -> null
        }
}

/** Pure Android-free view of a ChargeLog charging session. */
data class ChargeSession(
    val startMs: Long,
    val endMs: Long,
    val fromPercent: Int? = null,
    val toPercent: Int? = null,
    val ongoing: Boolean = false,
)

/** Screen interactive / non-interactive transition from UsageStatsManager (API 28+). */
data class ScreenStateEvent(
    val wallTimeMs: Long,
    val interactive: Boolean,
)

/** Measured battery drain rate computed strictly from real eligible unplugged intervals; never fabricated. */
data class DrainEstimate(
    val pctPerHour: Float,
    val windowMinutes: Long,
    val startPct: Int,
    val endPct: Int,
    val totalDropPct: Int = (startPct - endPct).coerceAtLeast(0),
    val resolutionLimited: Boolean = false,
    val eligibleIntervals: Int = 1,
)

enum class TimelineRange(val label: String, val durationMs: Long, val gapThresholdMs: Long) {
    Last24h("24 h", 24L * 3_600_000L, 90L * 60_000L),
    Last7d("7 d", 7L * 24L * 3_600_000L, 6L * 3_600_000L),
}

enum class GapReason(val label: String) {
    MissingData("No samples"),
    Reboot("Reboot"),
}

data class TimelinePoint(
    val wallTimeMs: Long,
    val xFraction: Float,
    val levelPercent: Int,
    val charging: Boolean,
    val interactive: Boolean?,
    val source: SampleSource,
)

/** Continuous observed segment of the battery curve; never bridges across gaps or reboots. */
data class TimelineSegment(
    val points: List<TimelinePoint>,
    val charging: Boolean,
)

/** Shaded band marking missing observations (Doze, process killed, or device reboot). */
data class TimelineGap(
    val startMs: Long,
    val endMs: Long,
    val startX: Float,
    val endX: Float,
    val reason: GapReason,
)

/** Shaded band marking an observed charging period. */
data class ChargingBand(
    val startMs: Long,
    val endMs: Long,
    val startX: Float,
    val endX: Float,
    val startLevel: Int?,
    val endLevel: Int?,
)

/** Pure drawable model for the 24 h / 7 d battery timeline, unit-tested without Compose. */
data class BatteryTimeline(
    val range: TimelineRange,
    val windowStartMs: Long,
    val windowEndMs: Long,
    val points: List<TimelinePoint>,
    val segments: List<TimelineSegment>,
    val chargingBands: List<ChargingBand>,
    val gaps: List<TimelineGap>,
    val observedCoverageFraction: Float,
    val drainEstimate: DrainEstimate?,
    val minLevel: Int?,
    val maxLevel: Int?,
    val sampleCount: Int,
) {
    val hasChartableHistory: Boolean get() = points.size >= 2
    val isEmpty: Boolean get() = points.size < 2 && chargingBands.isEmpty()
}

enum class DataCoverage(val label: String) {
    Good("Good coverage"),
    Partial("Partial coverage"),
    Insufficient("Insufficient data"),
}

/** Honest overnight unplugged drain analysis; never guesses when evidence is incomplete. */
sealed interface OvernightResult {
    data class Measured(
        val dropPct: Int,
        val durationMs: Long,
        val pctPerHour: Float,
        val startPct: Int,
        val endPct: Int,
        val startWallMs: Long,
        val endWallMs: Long,
        val resolutionLimited: Boolean,
    ) : OvernightResult

    data class ChargedOvernight(val summary: String) : OvernightResult

    data class Unavailable(val reason: String) : OvernightResult
}

/** Split of unplugged drain into screen-on, screen-off (idle), and overnight loss when UsageStats evidence is confident. */
data class DrainBreakdown(
    val screenOn: DrainEstimate?,
    val screenOff: DrainEstimate?,
    val overnight: OvernightResult,
    val unclassifiedMinutes: Long,
    val coverage: DataCoverage,
    val note: String,
)

/** 7-day ChargeLog-based charging habits summary; kept clearly separate as long-term battery health (not today's runtime). */
data class ChargingHabitsSummary(
    val sessionCount7d: Int,
    val overnightFullCount7d: Int,
    val longSitAtFullCount7d: Int,
    val chargedToFullCount7d: Int,
    val averagePlugInPct: Int?,
    val headline: String,
    val detail: String,
    val longevityNote: String,
    val batteryProtectionReviewed: Boolean,
)

/** How Tune determines whether a Fix Now item is complete. */
enum class FixVerificationKind {
    /** Public Android API exposes the exact state; marked Verified only after re-measure sees it change. */
    PublicApiVerifiable,
    /** Actionable with user trade-offs or partial visibility; never granted Verified on faith. */
    TradeOffSuggested,
    /** System does not expose the toggle (e.g. OEM Battery Protection); user can only mark Reviewed. */
    UserReviewedOnly,
}

enum class FixStatus(val badge: String) {
    Suggested("Suggested"),
    Verified("Verified setting"),
    Reviewed("Reviewed (unverified)"),
}

/** One item in the curated Overview Fix Now list. */
data class FixNowItem(
    val id: String,
    val title: String,
    val detail: String,
    val evidence: String,
    val tradeOffNote: String? = null,
    val provenance: Provenance,
    val verificationKind: FixVerificationKind,
    val status: FixStatus,
    val priority: TunePriority,
    val actionLabel: String? = null,
    val target: TuneTarget? = null,
    val ownAction: OwnAction? = null,
) {
    val canMarkReviewed: Boolean get() = verificationKind != FixVerificationKind.PublicApiVerifiable && status != FixStatus.Reviewed
}

/** Persisted Fix Now state: dismissed, user-reviewed, attempted (awaiting re-measure), and re-measure-verified ids. */
data class FixNowMemory(
    val dismissedIds: Set<String> = emptySet(),
    val reviewedIds: Set<String> = emptySet(),
    val attemptedIds: Set<String> = emptySet(),
    val verifiedIds: Set<String> = emptySet(),
)

/** Pure action that acts only inside Ultimate itself. */
sealed interface OwnAction {
    data object ClearUltimateCache : OwnAction
    data class StopUltimateSession(val sessionId: String) : OwnAction
}

/** One coaching item shown on the Tune screen, always carrying its provenance. */
data class TuneSuggestion(
    val id: String,
    val category: TuneCategory,
    val priority: TunePriority,
    val title: String,
    val detail: String,
    val evidence: String,
    val provenance: Provenance,
    val actionLabel: String? = null,
    val target: TuneTarget? = null,
    val ownAction: OwnAction? = null,
)

/** One factor in the 0..100 Battery Settings Score breakdown. */
data class ScoreFactor(
    val id: String,
    val label: String,
    val maxDeduction: Int,
    val deduction: Int,
    val measured: Boolean,
    val summary: String,
)

data class TuneScore(
    val total: Int,
    val verdict: String,
    val measuredCount: Int,
    val totalFactors: Int,
    val breakdown: List<ScoreFactor>,
)

/** Complete measured input snapshot handed into [TuneEngine]. */
data class TuneInput(
    val measuredAtMs: Long,
    val usageAccess: Boolean,
    /** Ultimate's own standby bucket from UsageStatsManager.getAppStandbyBucket(); null if unavailable. */
    val selfStandbyBucket: StandbyBucket?,
    val appUsage: List<AppUsageSample>,
    val display: DisplayFacts,
    val thermal: ThermalChargingFacts,
    val storage: StorageFacts,
    val radios: RadioAndFootprint,
    val batterySamples: List<BatterySample>,
    val ownPackages: Set<String> = emptySet(),
    val chargeSessions: List<ChargeSession> = emptyList(),
    val screenEvents: List<ScreenStateEvent> = emptyList(),
    val fixNowMemory: FixNowMemory = FixNowMemory(),
    val timeZoneId: String = java.util.TimeZone.getDefault().id,
)

/** Compact saved measurement used for Before vs After comparison. */
data class TuneSnapshot(
    val atMs: Long,
    val score: Int,
    val drainPctPerHour: Float?,
    val backgroundHeavyApps: Int?,
    val refreshRateHz: Int?,
    val brightnessPercent: Int?,
    val screenTimeoutMs: Long?,
    val batteryTempC: Float?,
    val storageFreePct: Int?,
    val ultimateCacheBytes: Long,
    val activeUltimateSessions: Int,
)

data class SnapshotMetricDelta(
    val label: String,
    val before: String,
    val after: String,
    val improved: Boolean?,
)

data class TuneComparison(
    val before: TuneSnapshot,
    val after: TuneSnapshot,
    val scoreDelta: Int,
    val elapsedMinutes: Long,
    val changes: List<SnapshotMetricDelta>,
    val summary: String,
)

/** Full analysed report rendered by the Tune UI. */
data class TuneReport(
    val measuredAtMs: Long,
    val input: TuneInput,
    val score: TuneScore,
    val drainEstimate: DrainEstimate?,
    val rankedApps: List<AppDrainRank>,
    val suggestions: List<TuneSuggestion>,
    val thermalHeadline: String,
    val thermalDetail: String,
    val snapshot: TuneSnapshot,
    val timeline24h: BatteryTimeline,
    val timeline7d: BatteryTimeline,
    val drainBreakdown: DrainBreakdown,
    val fixNow: List<FixNowItem>,
    val updatedFixNowMemory: FixNowMemory,
    val chargingHabits: ChargingHabitsSummary,
)
