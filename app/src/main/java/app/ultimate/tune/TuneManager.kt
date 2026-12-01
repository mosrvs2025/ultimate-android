package app.ultimate.tune

import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.pluck.model.Replacements
import app.ultimate.timeline.ChargeLog
import app.ultimate.timeline.ChargeReceiver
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
    val timelineRange: TimelineRange = TimelineRange.Last24h,
    val hasDismissedFixes: Boolean = false,
)

/**
 * Coordinates Tune measurements, shared opportunistic battery sample reads, Before/After snapshot tracking,
 * Fix Now re-measure verification, Ultimate's own cache cleanup, live sensor session stopping, and safe
 * system-settings deep links.
 */
class TuneManager(private val app: UltimateApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val collector = TuneCollector(app)
    private val store = TuneStore.shared(app)
    private val ownPackages: Set<String> = Replacements.ours + app.packageName

    private val _state = MutableStateFlow(
        TuneUiState(
            baseline = store.loadBaseline(),
            hasDismissedFixes = store.loadFixNowMemory().dismissedIds.isNotEmpty(),
        ),
    )
    val state: StateFlow<TuneUiState> = _state.asStateFlow()

    private val _lastScore = MutableStateFlow(store.loadLastScore())
    val lastScore: StateFlow<Pair<Int, Long>?> = _lastScore.asStateFlow()

    fun hasUsageAccess(): Boolean = collector.hasUsageAccess()

    fun refresh(message: String? = null) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ChargeReceiver.register(app)
                ChargeLog.reconcileWithSticky(app)
                val now = System.currentTimeMillis()
                val sample = collector.currentBatterySample(now)
                val samples = if (sample != null) store.recordSample(sample) else store.loadSamples()
                val chargeSessions = ChargeLog.tuneSessions(app, now)
                val fixMemory = store.loadFixNowMemory()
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
                    chargeSessions = chargeSessions,
                    fixNowMemory = fixMemory,
                )
                val report = TuneEngine.analyse(input)
                if (report.updatedFixNowMemory != fixMemory) {
                    store.saveFixNowMemory(report.updatedFixNowMemory)
                }
                store.saveLastScore(report.score.total, now)
                val baseline = store.loadBaseline()
                val comparison = baseline?.let { TuneEngine.compareSnapshots(it, report.snapshot) }
                Triple(report, baseline, comparison)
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
                    hasDismissedFixes = report.updatedFixNowMemory.dismissedIds.isNotEmpty(),
                )
            }
        }
    }

    fun selectTimelineRange(range: TimelineRange) {
        _state.update { it.copy(timelineRange = range) }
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
                    bannerMessage = "Before snapshot saved (${current.score}/100). Apply changes, then tap Re-measure.",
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

    /**
     * Launches a Fix Now item's action. Auto-saves a Before baseline and records that the item was
     * attempted, WITHOUT granting Verified on tap — Verified is only granted after a subsequent
     * re-measure observes the system setting/state actually changed.
     */
    fun actOnFixNow(item: FixNowItem) {
        ensureBaselineRecorded()
        scope.launch {
            withContext(Dispatchers.IO) {
                val updated = TuneFixNow.recordAttempt(store.loadFixNowMemory(), item.id)
                store.saveFixNowMemory(updated)
            }
            when {
                item.target != null -> {
                    val res = collector.openTarget(item.target)
                    _state.update { it.copy(bannerMessage = res.message) }
                }
                item.ownAction != null -> {
                    runOwnAction(item.ownAction)
                }
            }
        }
    }

    /** Marks a non-public-API Fix Now item as Reviewed (unverified) and re-analyses locally without faking Verified. */
    fun markFixReviewed(id: String) {
        updateFixMemory("Marked as reviewed (unverified by Android).") { TuneFixNow.markReviewed(it, id) }
    }

    fun dismissFix(id: String) {
        updateFixMemory(null) { TuneFixNow.dismiss(it, id) }
    }

    fun resetDismissedFixes() {
        updateFixMemory("Restored dismissed Fix Now items.") { TuneFixNow.resetDismissed(it) }
    }

    private fun updateFixMemory(banner: String?, transform: (FixNowMemory) -> FixNowMemory) {
        val currentReport = _state.value.report
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                val next = transform(store.loadFixNowMemory())
                store.saveFixNowMemory(next)
                next
            }
            if (currentReport != null) {
                val reAnalysed = TuneEngine.analyse(currentReport.input.copy(fixNowMemory = updated))
                _state.update {
                    it.copy(
                        report = reAnalysed,
                        bannerMessage = banner ?: it.bannerMessage,
                        hasDismissedFixes = reAnalysed.updatedFixNowMemory.dismissedIds.isNotEmpty(),
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        bannerMessage = banner ?: it.bannerMessage,
                        hasDismissedFixes = updated.dismissedIds.isNotEmpty(),
                    )
                }
            }
        }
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
                "Cleared ${TuneEngine.formatSize(freed)} from Ultimate's own cache (storage freed)."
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
