package app.ultimate.tune

import app.ultimate.battery.FixNow
import app.ultimate.battery.FixItem
import app.ultimate.battery.FixState
import app.ultimate.battery.FixFacts
import app.ultimate.battery.FixRecord
import app.ultimate.timeline.ChargeLog
import app.ultimate.battery.ChargeSpan
import app.ultimate.battery.DrainResult
import app.ultimate.battery.BatterySampler
import app.ultimate.battery.BatteryInsights
import app.ultimate.battery.BatteryTimeline
import app.ultimate.battery.BatteryRepository
import app.ultimate.battery.BatteryInsightsBuilder
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.pluck.model.Replacements
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** UI state held by [TuneManager]. */
data class TuneUiState(
    val loading: Boolean = false,
    val report: TuneReport? = null,
    val baseline: TuneSnapshot? = null,
    val comparison: TuneComparison? = null,
    val bannerMessage: String? = null,
    /** The shared battery log read for the 24 h timeline, screen-off and overnight drain, and charging habits. */
    val battery: BatteryInsights? = null,
    /** Usage Access state at the last measurement (screen-off drain needs it). */
    val screenAccess: Boolean = false,
    val fixNow: List<FixItem> = emptyList(),
)

/**
 * Coordinates Tune measurements, Before/After snapshot tracking, Ultimate's own cache cleanup,
 * live sensor session stopping, and safe system-settings deep links.
 */
class TuneManager(private val app: UltimateApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val collector = TuneCollector(app)
    private val store = TuneStore(app)
    private val ownPackages: Set<String> = Replacements.ours + app.packageName

    private val _state = MutableStateFlow(TuneUiState(baseline = store.loadBaseline()))
    val state: StateFlow<TuneUiState> = _state.asStateFlow()

    private val _lastScore = MutableStateFlow(store.loadLastScore())
    val lastScore: StateFlow<Pair<Int, Long>?> = _lastScore.asStateFlow()

    fun hasUsageAccess(): Boolean = collector.hasUsageAccess()

    fun refresh(message: String? = null) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                // Opening Tune is one of the opportunistic sampling moments; the shared log throttles it.
                runCatching { BatterySampler.sampleNow(app, "tune", now) }
                val samples = BatteryRepository.get(app).samples()
                val identitiesBudget = if (BuildConfig.HAS_SENSORS) {
                    runCatching { app.identitiesManager.budgetSnapshot() }.getOrNull()
                } else {
                    null
                }
                val input = collector.collect(
                    samples = samples,
                    sessions = app.senses.sessions.value,
                    ownPackages = ownPackages,
                    nowMs = now,
                    identitiesBudget = identitiesBudget,
                )
                val report = TuneEngine.analyse(input)
                store.saveLastScore(report.score.total, now)
                val baseline = store.loadBaseline()
                val comparison = baseline?.let { TuneEngine.compareSnapshots(it, report.snapshot) }
                val charges = (ChargeLog.sessions(app) + listOfNotNull(ChargeLog.current(app, now)))
                val spans = charges.map { ChargeSpan(it.start, it.end, it.inferred) }
                val screen = collector.readScreenEvents(now - BatteryTimeline.DAY_MS, now)
                val insights = BatteryInsightsBuilder.build(samples, spans, screen, now,
                    chargeLevels = ChargeLog.sessions(app).map { Triple(ChargeSpan(it.start, it.end, it.inferred), it.from, it.to) })
                val (fix, records) = FixNow.evaluate(fixFacts(report, insights), store.loadFixRecords(), now)
                store.saveFixRecords(records)
                Extra(report, baseline, comparison, insights, screen != null, fix)
            }
            val (report, baseline, comparison) = result
            _lastScore.value = report.score.total to report.measuredAtMs
            _state.update {
                it.copy(
                    loading = false,
                    report = report,
                    baseline = baseline,
                    comparison = comparison,
                    bannerMessage = message ?: it.bannerMessage,
                    battery = result.insights,
                    screenAccess = result.screenAccess,
                    fixNow = result.fix,
                )
            }
        }
    }

    private data class Extra(
        val report: TuneReport, val baseline: TuneSnapshot?, val comparison: TuneComparison?,
        val insights: BatteryInsights, val screenAccess: Boolean, val fix: List<FixItem>,
    )

    /** The facts Fix Now reads, all from this measurement (null where Android did not report them). */
    private fun fixFacts(report: TuneReport, insights: BatteryInsights): FixFacts {
        val i = report.input
        val heavy = report.rankedApps.firstOrNull { it.score >= TuneEngine.HEAVY_BG_APP_SCORE && it.backgroundServiceMs24h > 0L }
        return FixFacts(
            powerSaveMode = i.thermal.powerSaveMode,
            screenTimeoutMs = i.display.screenTimeoutMs,
            adaptiveBrightness = i.display.adaptiveBrightness,
            refreshRateHz = i.display.refreshRateHz,
            lowerRefreshHz = i.display.lowerRefreshOptionHz,
            batteryPct = i.thermal.batteryPercent,
            charging = i.thermal.charging,
            drainPctPerHour = (insights.latest as? DrainResult.Rate)?.pctPerHour,
            heavyBackgroundApp = heavy?.let { it.packageName to it.label },
        )
    }

    /** Marks a Fix Now item you checked yourself (only items Ultimate cannot read; see [FixNow.markReviewed]). */
    fun markReviewed(id: String) {
        scope.launch {
            val now = System.currentTimeMillis()
            withContext(Dispatchers.IO) { store.saveFixRecords(FixNow.markReviewed(store.loadFixRecords(), id, now)) }
            _state.update { s -> s.copy(fixNow = s.fixNow.map { if (it.id == id && it.canMarkReviewed) it.copy(state = FixState.Reviewed) else it }) }
        }
    }

    /** Hides a Fix Now item; remembered, so it stays hidden after re-measuring and restarts. */
    fun dismissFix(id: String) = updateFixRecords { r, now -> FixNow.dismiss(r, id, now) }

    /** Shows every dismissed Fix Now item again. */
    fun restoreDismissedFixes() = updateFixRecords { r, _ -> FixNow.restoreDismissed(r) }

    private fun updateFixRecords(change: (Map<String, FixRecord>, Long) -> Map<String, FixRecord>) {
        scope.launch {
            val records = withContext(Dispatchers.IO) { change(store.loadFixRecords(), System.currentTimeMillis()).also { store.saveFixRecords(it) } }
            _state.update { s -> s.copy(fixNow = s.fixNow.map { it.copy(dismissed = records[it.id]?.dismissed == true) }) }
        }
    }

    /** Records the current measurement as the "Before" baseline for Before vs After comparison. */
    fun saveBaseline() {
        val current = _state.value.report?.snapshot ?: return
        scope.launch {
            withContext(Dispatchers.IO) { store.saveBaseline(current) }
            _state.update {
                it.copy(
                    baseline = current,
                    comparison = TuneEngine.compareSnapshots(current, current),
                    bannerMessage = "Before snapshot saved (${current.score}/100). Apply suggestions, then tap Re-measure.",
                )
            }
        }
    }

    fun clearBaseline() {
        scope.launch {
            withContext(Dispatchers.IO) { store.clearBaseline() }
            _state.update { it.copy(baseline = null, comparison = null, bannerMessage = "Before snapshot cleared.") }
        }
    }

    /** Automatically saves a baseline before the user applies their first change, if none exists yet. */
    private fun ensureBaselineRecorded() {
        if (_state.value.baseline != null) return
        val current = _state.value.report?.snapshot ?: return
        scope.launch {
            withContext(Dispatchers.IO) { store.saveBaseline(current) }
            _state.update { it.copy(baseline = current) }
        }
    }

    fun openTarget(target: TuneTarget) {
        ensureBaselineRecorded()
        val res = collector.openTarget(target)
        _state.update { it.copy(bannerMessage = res.message) }
    }

    fun runOwnAction(action: OwnAction) {
        ensureBaselineRecorded()
        when (action) {
            OwnAction.ClearUltimateCache -> clearUltimateCache()
            is OwnAction.StopUltimateSession -> {
                app.senses.stop(action.sessionId)
                refresh("Stopped Ultimate sensor session.")
            }
        }
    }

    fun clearUltimateCache() {
        ensureBaselineRecorded()
        scope.launch {
            val freed = withContext(Dispatchers.IO) { collector.clearUltimateCache() }
            val msg = if (freed > 0L) {
                "Cleared ${TuneEngine.formatSize(freed)} from Ultimate's own cache."
            } else {
                "Ultimate's own cache is already clean."
            }
            refresh(msg)
        }
    }

    fun dismissBanner() {
        _state.update { it.copy(bannerMessage = null) }
    }
}
