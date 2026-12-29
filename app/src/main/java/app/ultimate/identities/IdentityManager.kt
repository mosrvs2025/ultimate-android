package app.ultimate.identities

import android.os.SystemClock
import app.ultimate.UltimateApp
import app.ultimate.world.WorldStore
import app.ultimate.orb.Fresh
import app.ultimate.tune.IdentitiesBudgetSnapshot
import app.ultimate.launcher.NowReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Complete observable UI state for the Identities HUD screen. */
data class IdentitiesUiState(
    val config: IdentityConfig = IdentityConfig.DEFAULT,
    val sensingNow: Boolean = false,
    val micSamplingActive: Boolean = false,
    val decision: IdentityDecision = IdentityDecision(
        identity = IdentityId.UNKNOWN,
        confidence = 0.0,
        explanation = "Identities is off — turn it on to sense your environment on-device",
        evidence = emptyList(),
        candidates = emptyList(),
        thinEvidence = true,
    ),
    val lastFrame: SignalFrame? = null,
    val signalStatuses: Map<SignalKind, SignalStatus> = emptyMap(),
    val places: List<LearnedPlace> = emptyList(),
    /** When you came and went, oldest first; null until you ask for it. */
    val stays: List<Stay>? = null,
    val exampleCount: Int = 0,
    val powerBudget: PowerBudgetReport = PowerBudgetReport(
        enabled = false,
        measured = false,
        burstCount = 0,
        observedWindowMs = 0L,
        totalActiveBurstMs = 0L,
        activeDutyCyclePct = 0.0,
        screenOffActiveWifiScans = 0,
        screenOffHighRateImuBursts = 0,
        measuredMahInWindow = 0.0,
        estimatedMahPerDay = null,
        batteryCapacityMah = null,
        estimatedBatteryPctPerDay = null,
        modeLabel = SchedulerMode.Paused.label,
        capsSummary = "Screen-off Wi-Fi scans: 0 · Mic: Off · GPS: Off",
        summaryLine = "Off — 0 mAh/day (no sensors running)",
    ),
    val storageBytes: Long = 0L,
    val exportedJson: String? = null,
    val bannerMessage: String? = null,
    /** What was heard at each place, by its id. */
    val details: Map<String, Blueprint> = emptyMap(),
)

/**
 * Coordinates the Identities engine lifecycle:
 *  - Loads versioned local storage from [IdentityStore] (off by default on fresh installs).
 *  - Drives [IdentityCollector] strictly on [DutyCycleScheduler]'s cadence and records real
 *    burst durations into [IdentityPowerMeter].
 *  - Stabilizes decisions with [IdentityTracker] and publishes `identity:*` / `identity:left_*`
 *    transitions onto `app.senses` so Rules can react and undo-when-it-ends works.
 *  - Registers a stoppable `Senses.Session` while enabled so Home ("Live now") and Tune can stop it.
 */
class IdentityManager(private val app: UltimateApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = IdentityStore(app)
    private val collector = IdentityCollector(app) { runCatching { app.spatial }.getOrNull() }
    private val scheduler = DutyCycleScheduler()
    private val tracker = IdentityTracker()
    private val powerMeter = IdentityPowerMeter(collector.readHardwarePowerProfile())

    private var data: IdentityStorageData = IdentityStorageData()
    private var loopJob: Job? = null
    private var accumulatedStillMs: Long = 0L

    private val _state = MutableStateFlow(IdentitiesUiState())
    val state: StateFlow<IdentitiesUiState> = _state.asStateFlow()

    // ── Scan: everything the phone can hear here, and the blueprints kept of places ──
    val scanner = RadioScanner(app) { store.hasher() }
    private val blueprintStore = BlueprintStore(app)
    private val blueprints = MutableStateFlow(blueprintStore.load())
    private val scanned = MutableStateFlow(ScanState())
    private var scanJob: Job? = null

    /** The place the phone is sure of, as the key its blueprint is kept under, and its name. */
    private fun here(d: IdentityDecision): Pair<String, String>? = d.identity.takeIf { it.kind.isPlaceBacked }?.let { (it.placeId ?: it.slug) to it.label }

    /** The key of the place the phone is at now, when Places is on and sure. */
    fun placeNow(): String? = _state.value.takeIf { it.config.enabled }?.let { here(it.decision)?.first }

    // ── Stays: when you came and went ──
    private val staysStore = StaysStore(app); @Volatile private var stays: List<Stay> = staysStore.load(); private var staysSaved = 0L
    @Synchronized private fun stay(all: List<Stay>, now: Long = System.currentTimeMillis()) {
        if (all === stays) return; val more = all.size != stays.size || all.lastOrNull()?.let { it.place != stays.last().place || it.open != stays.last().open } == true
        stays = Stays.prune(all, now); if (more || now - staysSaved !in 0 until 5 * 60_000L) { staysStore.save(stays); staysSaved = now; LeaveSoon.plan(app, if (staysStore.on) stays else emptyList(), now) }
        _state.update { it.copy(stays = if (staysStore.on) stays else null) }
    }
    /** What this look says about being somewhere. Asleep is still at the place; walking, the car and not knowing are not. */
    private fun noteStay(d: IdentityDecision, at: Long) {
        if (!staysStore.on) return; val k = d.identity.kind
        val place = if (k == IdentityKind.Sleeping) stays.lastOrNull()?.takeIf { it.open }?.place ?: return else if (k.isPlaceBacked) d.identity.placeId ?: return else null
        stay(Stays.note(stays, place, at, car = k == IdentityKind.Car), at)
    }
    fun keepStays(on: Boolean) {
        staysStore.on = on; if (on) noteStay(tracker.currentDecision, System.currentTimeMillis()) else stay(Stays.close(stays))
        staysStore.save(stays); LeaveSoon.plan(app, if (on) stays else emptyList()); _state.update { it.copy(stays = if (on) stays else null) }
    }
    fun tapToLeave(on: Boolean) = LeaveSoon.set(app, on, if (staysStore.on) stays else emptyList())
    val keptStays get() = stays.isNotEmpty()
    fun forgetStays() { stay(emptyList()); staysStore.save(emptyList()) }

    val scan: StateFlow<ScanState> by lazy {
        kotlinx.coroutines.flow.combine(scanned, blueprints, _state) { s, all, st -> val h = here(st.decision); s.copy(place = h?.first, label = h?.second.orEmpty(), blueprint = h?.let { all[it.first] }) }
            .stateIn(scope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), ScanState())
    }

    fun scanNow() {
        if (scanJob?.isActive == true) return
        Fresh.did(app, "scan")
        scanJob = scope.launch {
            scanned.value = ScanState(scanning = true, note = scanner.missing())
            try { val all = scanner.scan { h -> scanned.update { it.copy(heard = h) } }; scanned.update { it.copy(heard = all, at = System.currentTimeMillis()) } }
            finally { scanned.update { it.copy(scanning = false) } }
        }
    }

    /** Leaving the page stops the listening. */
    fun stopScan() { scanJob?.cancel() }

    fun saveBlueprint() {
        val heard = scanned.value.heard; val (place, label) = here(_state.value.decision) ?: return
        if (heard.isNotEmpty()) { Fresh.did(app, "blueprint"); keep(place, Blueprints.merge(blueprints.value[place], place, label, heard, System.currentTimeMillis(), scanner.spot())) }
    }
    fun forgetBlueprint() { here(_state.value.decision)?.let { keep(it.first, null) } }
    fun keepBlueprintFresh(on: Boolean) { here(_state.value.decision)?.first?.let { p -> blueprints.value[p]?.let { keep(p, it.copy(fresh = on)) } } }
    @Synchronized private fun keep(place: String, b: Blueprint?) {
        val known = data.places.mapTo(HashSet()) { it.id }
        // A place that was only noticed goes when newer ones need the room, and what was heard there goes with it.
        blueprints.update { all -> (if (b == null) all - place else all + (place to b)).filterKeys { !it.startsWith("cand_") || it in known } }
        _state.update { it.copy(details = blueprints.value) }
        runCatching { blueprintStore.save(blueprints.value) }.onFailure { e -> _state.update { it.copy(bannerMessage = "The blueprint couldn't be saved: ${e.message}") } }
    }

    /** Now and then, at a place whose blueprint is to be kept fresh, listens again for a few seconds. Never with the screen off. */
    private fun freshenBlueprint() {
        val d = _state.value.decision; val (place, label) = here(d) ?: return; val now = System.currentTimeMillis()
        if (scanJob?.isActive == true || !collector.isScreenOn() || !Blueprints.due(blueprints.value[place], d.confidence, now)) return
        scanJob = scope.launch {
            val heard = scanner.scan(seconds = 6)
            // It must really look like the place, or a wrong guess would mix two places up.
            val still = blueprints.value[place]
            if (still != null && Blueprints.sameSpot(still, heard) && here(_state.value.decision)?.first == place) keep(place, Blueprints.merge(still, place, label, heard, now, scanner.spot()))
        }
    }

    /** With the details on, looks a little closer at the place the phone is at, named or not. Never with the screen off. */
    private fun lookCloser(frame: SignalFrame) {
        if (!data.config.keepDetails || scanJob?.isActive == true || !collector.isScreenOn()) return
        val place = PlaceLearner.soundsLike(data, frame) ?: return; val now = System.currentTimeMillis()
        if (!Blueprints.wanted(blueprints.value[place.id], now)) return
        scanJob = scope.launch {
            val heard = scanner.scan(seconds = 6)
            // Only when what was just heard is still that place, or walking out of the door would mix two places up.
            val p = data.places.firstOrNull { it.id == place.id } ?: return@launch
            if (PlaceLearner.bestWifiSimilarity(heard.filter { it.kind == RadioKind.Wifi }.associate { it.key to it.dbm }, p) >= 0.4) keep(p.id, Blueprints.merge(blueprints.value[p.id], p.id, p.label, heard, now, scanner.spot()))
        }
    }

    fun setKeepDetails(on: Boolean) {
        if (on) Fresh.did(app, "details")
        data = data.copy(config = data.config.copy(keepDetails = on), updatedAtMs = System.currentTimeMillis()); store.save(data)
        publishUiState(banner = if (on) "I'll keep the names and the spot of each place, on this phone. Places fill in as you go to them." else "I won't add any more. What's already there stays until you forget it.")
        if (on) _state.value.lastFrame?.let(::lookCloser)
    }
    fun forgetDetails(placeId: String) = keep(placeId, null)

    fun joinPlaces(from: String, into: String) {
        val now = System.currentTimeMillis(); val b = data.places.firstOrNull { it.id == into } ?: return
        data = PlaceLearner.join(data, from, into, now); store.save(data); stay(Stays.join(stays, from, into))
        Blueprints.join(blueprints.value[from], blueprints.value[into], into, b.label)?.let { keep(into, it) }; keep(from, null)
        reScoreLatestFrame(now, forceCommitTarget = null)
        publishUiState(banner = "Those are one place now: ${b.label}.")
    }

    init {
        val decoded = store.load()
        data = decoded.data
        powerMeter.setBatteryCapacityMah(collector.measureBatteryCapacityMah())
        val banner = if (decoded.recoveredFromCorrupt) {
            "Recovered from a damaged identities file — started fresh."
        } else {
            null
        }
        val initialStatuses = collector.probeSignalStatuses(data.config)
        val initialBudget = powerMeter.report(System.currentTimeMillis(), data.config.enabled, data.config, SchedulerMode.Paused)
        _state.value = IdentitiesUiState(
            config = data.config,
            decision = if (data.config.enabled) {
                IdentityDecision(
                    identity = IdentityId.UNKNOWN,
                    confidence = 0.0,
                    explanation = "Starting first sensing burst…",
                    evidence = emptyList(),
                    candidates = emptyList(),
                    thinEvidence = true,
                )
            } else {
                IdentitiesUiState().decision
            },
            signalStatuses = initialStatuses,
            places = data.places,
            exampleCount = data.examples.size,
            powerBudget = initialBudget,
            storageBytes = store.storageBytes(),
            bannerMessage = banner,
            details = blueprints.value,
            stays = if (staysStore.on) stays else null,
        )

        scope.launch {
            collector.micSamplingActive.collect { active ->
                _state.update { it.copy(micSamplingActive = active) }
            }
        }

        if (data.config.enabled) {
            startEngine()
        }
    }

    fun optionalRuntimePermissions(): List<String> = collector.optionalRuntimePermissions()

    fun setEnabled(enabled: Boolean) {
        if (data.config.enabled == enabled) return
        val now = System.currentTimeMillis()
        data = data.copy(config = data.config.copy(enabled = enabled), updatedAtMs = now)
        store.save(data)
        if (enabled) {
            startEngine()
            publishUiState(banner = "On. Tell me where you are and I'll learn it.")
        } else {
            stopEngine()
            publishUiState(banner = "Off. Nothing is sensed any more.")
        }
    }

    fun setMicBandsEnabled(enabled: Boolean) {
        val now = System.currentTimeMillis()
        data = data.copy(config = data.config.copy(micBandsEnabled = enabled), updatedAtMs = now)
        store.save(data)
        publishUiState(
            banner = if (enabled) {
                "It now listens for how a place sounds, only with the screen on. The sound itself is never kept."
            } else {
                "It no longer listens for how a place sounds."
            },
        )
    }

    fun setCoarseGpsEnabled(enabled: Boolean) {
        val now = System.currentTimeMillis()
        data = data.copy(config = data.config.copy(coarseGpsEnabled = enabled), updatedAtMs = now)
        store.save(data)
        publishUiState(
            banner = if (enabled) {
                "It now uses roughly where you are, never the exact spot."
            } else {
                "It no longer uses roughly where you are."
            },
        )
    }

    /** Triggers an immediate bounded sensing burst (used after permission grants or user Refresh). */
    fun refreshNow() {
        val now = System.currentTimeMillis()
        if (!data.config.enabled) {
            _state.update {
                it.copy(
                    signalStatuses = collector.probeSignalStatuses(data.config),
                    powerBudget = powerMeter.report(now, false, data.config, SchedulerMode.Paused),
                )
            }
            return
        }
        scheduler.onTrigger(WakeTrigger.UserRefresh, now)
        scope.launch { runOneBurstIfDue(force = true) }
    }

    /** Confirms a learned place (or creates/confirms one from the current decision) using the latest frame. */
    fun confirmPlace(placeId: String) {
        val frame = _state.value.lastFrame ?: return
        val here = data.places.firstOrNull { it.id == placeId }?.let { PlaceLearner.fits(it, frame) } == true
        val now = System.currentTimeMillis()
        data = PlaceLearner.confirm(data, placeId, frame, now)
        store.save(data)
        reScoreLatestFrame(now, forceCommitTarget = if (here) data.places.firstOrNull { it.id == placeId }?.identityId else null)
        val label = data.places.firstOrNull { it.id == placeId }?.label ?: "place"
        publishUiState(banner = if (here) "Got it, this is $label. I know it a little better now." else "Got it, $label is a real place. I'll learn more when you're there.")
    }

    /** Confirms the current predicted identity if place-backed, or saves it as a learned place. */
    fun confirmCurrent() {
        val frame = _state.value.lastFrame ?: return
        val cur = _state.value.decision.identity
        val now = System.currentTimeMillis()
        val placeId = cur.placeId
        if (placeId != null) {
            confirmPlace(placeId)
        } else if (cur.kind.isPlaceBacked || cur.kind == IdentityKind.Car) {
            correctCurrent(cur.kind, cur.label)
        } else {
            publishUiState(banner = "Confirmed ${cur.label}.")
        }
    }

    /** Applies a user correction ("this is actually Gym" or custom place name) and immediately updates the model. */
    fun correctCurrent(targetKind: IdentityKind, targetLabel: String) {
        val frame = _state.value.lastFrame ?: SignalFrame(timestampMs = System.currentTimeMillis())
        val now = System.currentTimeMillis()
        val predictedPlaceId = _state.value.decision.identity.placeId
        data = PlaceLearner.correct(data, predictedPlaceId, targetKind, targetLabel, frame, now)
        store.save(data)

        val clean = IdentityId.sanitizeLabel(targetLabel).ifEmpty { targetKind.defaultLabel }
        val updatedPlace = data.places.firstOrNull {
            it.label.equals(clean, ignoreCase = true) || (targetKind != IdentityKind.Custom && it.identityKind == targetKind)
        }
        updatedPlace?.let { p -> stay(Stays.fix(stays, predictedPlaceId, p.id)) }
        reScoreLatestFrame(now, forceCommitTarget = updatedPlace?.identityId ?: IdentityId(targetKind, clean))
        noteStay(tracker.currentDecision, now)
        scheduler.onTrigger(WakeTrigger.UserCorrection, now)
        publishUiState(banner = "Got it: ${updatedPlace?.label ?: clean}. I'll know it next time.")
    }

    fun renamePlace(placeId: String, newName: String) {
        val now = System.currentTimeMillis()
        val clean = IdentityId.sanitizeLabel(newName)
        if (clean.isEmpty()) return
        // Giving it the name of a place that is already there means they are the same place.
        data.places.firstOrNull { it.id != placeId && it.confirmed && it.label.equals(clean, ignoreCase = true) }?.let { joinPlaces(placeId, it.id); return }
        data = PlaceLearner.rename(data, placeId, clean, now)
        store.save(data)
        reScoreLatestFrame(now, forceCommitTarget = null)
        publishUiState(banner = "This place is $clean now.")
        blueprints.value[placeId]?.let { keep(placeId, it.copy(label = clean)) }
    }

    fun forgetPlace(placeId: String) {
        val now = System.currentTimeMillis()
        val oldLabel = data.places.firstOrNull { it.id == placeId }?.label ?: "place"
        data = PlaceLearner.forget(data, placeId, now)
        if (placeId in blueprints.value) keep(placeId, null)
        stay(Stays.forget(stays, placeId))
        store.save(data)
        reScoreLatestFrame(now, forceCommitTarget = null)
        publishUiState(banner = "Forgot $oldLabel and everything I knew about it.")
    }

    fun exportData(): String {
        val json = store.exportJson(data)
        _state.update { it.copy(exportedJson = json, bannerMessage = "Exported privacy-safe JSON (hashed radio IDs only).") }
        return json
    }

    fun clearExportPreview() {
        _state.update { it.copy(exportedJson = null) }
    }

    fun deleteAllData() {
        stopEngine(); forgetStays(); staysStore.on = false
        store.deleteAll(rotateSalt = true); app.getSharedPreferences("carried", android.content.Context.MODE_PRIVATE).edit().clear().apply()
        scanJob?.cancel(); scanned.value = ScanState(); blueprints.value = emptyMap(); runCatching { blueprintStore.save(emptyMap()) }; runCatching { WorldStore(app).save(emptyList()) }
        data = IdentityStorageData(config = IdentityConfig.DEFAULT, updatedAtMs = System.currentTimeMillis())
        powerMeter.reset()
        tracker.reset()
        accumulatedStillMs = 0L
        _state.value = IdentitiesUiState(
            config = IdentityConfig.DEFAULT,
            signalStatuses = collector.probeSignalStatuses(IdentityConfig.DEFAULT),
            places = emptyList(),
            exampleCount = 0,
            powerBudget = powerMeter.report(System.currentTimeMillis(), false, IdentityConfig.DEFAULT, SchedulerMode.Paused),
            storageBytes = store.storageBytes(),
            details = emptyMap(),
            bannerMessage = "All learned places, examples and install salt deleted.",
        )
    }

    fun dismissBanner() {
        _state.update { it.copy(bannerMessage = null) }
    }

    /** Measured self-cost snapshot read by Tune's "Ultimate's own footprint" card. */
    fun budgetSnapshot(): IdentitiesBudgetSnapshot {
        val now = System.currentTimeMillis()
        val plan = scheduler.nextPlan(now, data.config)
        val report = powerMeter.report(now, data.config.enabled, data.config, plan.mode)
        return IdentitiesBudgetSnapshot(
            enabled = report.enabled,
            measured = report.measured,
            burstCount = report.burstCount,
            activeDutyCyclePct = report.activeDutyCyclePct,
            estimatedMahPerDay = report.estimatedMahPerDay,
            estimatedBatteryPctPerDay = report.estimatedBatteryPctPerDay,
            modeLabel = report.modeLabel,
            capsSummary = report.capsSummary,
            summaryLine = report.summaryLine,
        )
    }

    private fun startEngine() {
        val now = System.currentTimeMillis()
        scheduler.setEnabled(true, now)
        scheduler.onScreenStateChanged(collector.isScreenOn(), now)
        powerMeter.startTracking(now)
        powerMeter.setBatteryCapacityMah(collector.measureBatteryCapacityMah())

        collector.startPassiveTriggers(
            onTrigger = { trigger ->
                scheduler.onTrigger(trigger, System.currentTimeMillis())
            },
            onScreenChanged = { isOn ->
                scheduler.onScreenStateChanged(isOn, System.currentTimeMillis())
            },
        )

        app.senses.begin(
            id = SESSION_ID,
            module = "Identities",
            label = "Knows where you are",
            sensitive = false,
            stop = { setEnabled(false) },
        )

        loopJob?.cancel()
        loopJob = scope.launch {
            while (isActive && data.config.enabled) {
                val loopNow = System.currentTimeMillis()
                val plan = scheduler.nextPlan(loopNow, data.config)
                if (plan.shouldSenseNow) {
                    runOneBurstIfDue(force = false)
                } else {
                    val sleepMs = (plan.nextWakeAtMs - loopNow).coerceIn(2_000L, 15_000L)
                    delay(sleepMs)
                }
            }
        }
    }

    private fun stopEngine() {
        loopJob?.cancel()
        loopJob = null
        collector.stopPassiveTriggers()
        scheduler.setEnabled(false, System.currentTimeMillis())
        app.senses.end(SESSION_ID)
        stay(Stays.close(stays))
        tracker.reset()
        accumulatedStillMs = 0L
    }

    private suspend fun runOneBurstIfDue(force: Boolean) {
        if (!data.config.enabled) return
        val now = System.currentTimeMillis()
        val plan = scheduler.nextPlan(now, data.config)
        if (!force && !plan.shouldSenseNow) return

        _state.update { it.copy(sensingNow = true) }
        try {
            val hasher = store.hasher()
            val collected = collector.collectBurst(
                plan = plan,
                config = data.config,
                hasher = hasher,
                priorStillDurationMs = accumulatedStillMs,
                nowMs = now,
            )

            // Track accumulated stillness across consecutive still bursts.
            accumulatedStillMs = if (collected.frame.motion.regime == MotionRegime.Still) {
                if (scheduler.lastBurstEndMs > Long.MIN_VALUE / 4) {
                    accumulatedStillMs + (collected.frame.timestampMs - scheduler.lastBurstEndMs).coerceIn(0L, 15 * 60_000L)
                } else {
                    collected.frame.motion.stillDurationMs
                }
            } else {
                0L
            }
            // Whatever stays connected while you walk is something you carry. Three times is enough to be sure.
            val foot = NowReader.moving(app) != null; val onFoot = foot || collected.frame.motion.regime == MotionRegime.Walking
            val prefs = app.getSharedPreferences("carried", android.content.Context.MODE_PRIVATE)
            if (onFoot && (collected.frame.coarseGps?.speedMps ?: 0.0) < 4.0) prefs.edit().apply { collected.frame.radio.connectedBluetoothHashes.forEach { h -> val n = prefs.getInt(h, 0); if (n < 3) putInt(h, n + 1) } }.apply()
            val carried = collected.frame.radio.connectedBluetoothHashes.filterTo(HashSet()) { prefs.getInt(it, 0) >= 3 }
            val enrichedFrame = collected.frame.copy(
                onFoot = foot, radio = collected.frame.radio.copy(personalBluetoothHashes = carried),
                motion = collected.frame.motion.copy(stillDurationMs = accumulatedStillMs),
            )

            val evalStart = SystemClock.elapsedRealtime()
            val rawDecision = IdentityScorer.score(enrichedFrame, data.places, data.examples)
            val transition = tracker.update(rawDecision, enrichedFrame.timestampMs)
            val evalElapsedMs = (SystemClock.elapsedRealtime() - evalStart).coerceAtLeast(1L)

            val fullTelemetry = collected.telemetry.copy(cpuEvalMs = evalElapsedMs)
            powerMeter.recordBurst(fullTelemetry)
            scheduler.onBurstCompleted(
                completedAtMs = enrichedFrame.timestampMs,
                didActiveWifiScan = collected.didActiveWifiScan,
                didCoarseGps = collected.didCoarseGps,
            )
            scheduler.onIdentityUpdated(tracker.current.kind)
            noteStay(tracker.currentDecision, enrichedFrame.timestampMs)

            if (transition != null) {
                IdentityBusPublisher.publish(app.senses, transition)
            }

            // Quietly update running stats for confirmed high-confidence places or candidate clusters.
            val nextData = PlaceLearner.observe(data, tracker.currentDecision, enrichedFrame, enrichedFrame.timestampMs)
            if (nextData !== data) {
                data = nextData
                store.save(data)
            }

            val updatedPlan = scheduler.nextPlan(enrichedFrame.timestampMs, data.config)
            val budget = powerMeter.report(enrichedFrame.timestampMs, data.config.enabled, data.config, updatedPlan.mode)
            _state.update {
                it.copy(
                    config = data.config,
                    sensingNow = false,
                    decision = tracker.currentDecision,
                    lastFrame = enrichedFrame,
                    signalStatuses = enrichedFrame.statuses,
                    places = data.places,
                    exampleCount = data.examples.size,
                    powerBudget = budget,
                    storageBytes = store.storageBytes(),
                )
            }
            freshenBlueprint(); lookCloser(enrichedFrame)
        } finally {
            _state.update { it.copy(sensingNow = false) }
        }
    }

    private fun reScoreLatestFrame(nowMs: Long, forceCommitTarget: IdentityId?) {
        val frame = _state.value.lastFrame ?: return
        val raw = IdentityScorer.score(frame, data.places, data.examples)
        val transition = if (forceCommitTarget != null) {
            tracker.forceCommit(forceCommitTarget, raw, nowMs)
        } else {
            tracker.update(raw, nowMs)
        }
        scheduler.onIdentityUpdated(tracker.current.kind)
        if (transition != null) {
            IdentityBusPublisher.publish(app.senses, transition)
        }
    }

    private fun publishUiState(banner: String? = null) {
        val now = System.currentTimeMillis()
        val plan = scheduler.nextPlan(now, data.config)
        val budget = powerMeter.report(now, data.config.enabled, data.config, plan.mode)
        _state.update {
            it.copy(
                config = data.config,
                decision = if (data.config.enabled) tracker.currentDecision else IdentitiesUiState().decision,
                signalStatuses = if (data.config.enabled && it.signalStatuses.isNotEmpty()) it.signalStatuses else collector.probeSignalStatuses(data.config),
                places = data.places,
                exampleCount = data.examples.size,
                powerBudget = budget,
                storageBytes = store.storageBytes(),
                bannerMessage = banner ?: it.bannerMessage,
            )
        }
    }

    companion object {
        const val SESSION_ID = "identities"
    }
}
