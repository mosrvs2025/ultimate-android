package app.ultimate.tune

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Outcome of attempting to append a [BatterySample] into the shared repository. */
data class SampleAppendResult(
    val samples: List<BatterySample>,
    val accepted: Boolean,
    val reason: String,
)

/**
 * Pure JSON codec and retention/dedup/throttle engine for [TuneSnapshot], [BatterySample],
 * and [FixNowMemory]. Zero Android framework dependency so all rules are unit-tested on the JVM.
 */
object TuneCodec {
    /** 7-day retention policy (replaces 2.43.0's 72 h cap). */
    const val MAX_SAMPLE_AGE_MS = 7L * 24L * 3_600_000L

    /** 3,000-sample retention cap (replaces 2.43.0's 200-sample cap). */
    const val MAX_SAMPLE_COUNT = 3_000

    /** Opportunistic hooks (launcher resume, Rules FGS battery tick, Home) throttle to at most 1 sample / 5 min. */
    const val OPPORTUNISTIC_THROTTLE_MS = 5L * 60_000L

    /** Rapid identical Tune refreshes within 2 minutes are deduplicated to avoid redundant writes. */
    const val REFRESH_DEDUP_MS = 120_000L

    /** Duplicate identical charging-callback deliveries within 2 seconds are collapsed. */
    const val TRANSITION_DEDUP_MS = 2_000L

    fun encodeSnapshot(s: TuneSnapshot): String = JSONObject().apply {
        put("atMs", s.atMs)
        put("score", s.score)
        if (s.drainPctPerHour != null) put("drainPctPerHour", s.drainPctPerHour.toDouble())
        if (s.backgroundHeavyApps != null) put("backgroundHeavyApps", s.backgroundHeavyApps)
        if (s.refreshRateHz != null) put("refreshRateHz", s.refreshRateHz)
        if (s.brightnessPercent != null) put("brightnessPercent", s.brightnessPercent)
        if (s.screenTimeoutMs != null) put("screenTimeoutMs", s.screenTimeoutMs)
        if (s.batteryTempC != null) put("batteryTempC", s.batteryTempC.toDouble())
        if (s.storageFreePct != null) put("storageFreePct", s.storageFreePct)
        put("ultimateCacheBytes", s.ultimateCacheBytes)
        put("activeUltimateSessions", s.activeUltimateSessions)
    }.toString()

    fun decodeSnapshot(raw: String): TuneSnapshot? = runCatching {
        val o = JSONObject(raw)
        TuneSnapshot(
            atMs = o.getLong("atMs"),
            score = o.getInt("score"),
            drainPctPerHour = if (o.has("drainPctPerHour")) o.getDouble("drainPctPerHour").toFloat() else null,
            backgroundHeavyApps = if (o.has("backgroundHeavyApps")) o.getInt("backgroundHeavyApps") else null,
            refreshRateHz = if (o.has("refreshRateHz")) o.getInt("refreshRateHz") else null,
            brightnessPercent = if (o.has("brightnessPercent")) o.getInt("brightnessPercent") else null,
            screenTimeoutMs = if (o.has("screenTimeoutMs")) o.getLong("screenTimeoutMs") else null,
            batteryTempC = if (o.has("batteryTempC")) o.getDouble("batteryTempC").toFloat() else null,
            storageFreePct = if (o.has("storageFreePct")) o.getInt("storageFreePct") else null,
            ultimateCacheBytes = o.optLong("ultimateCacheBytes", 0L),
            activeUltimateSessions = o.optInt("activeUltimateSessions", 0),
        )
    }.getOrNull()

    fun encodeSamples(samples: List<BatterySample>): String = JSONArray().apply {
        samples.forEach { s ->
            put(
                JSONObject().apply {
                    put("w", s.wallTimeMs)
                    put("l", s.levelPercent)
                    put("c", s.charging)
                    if (s.elapsedRealtimeMs != null) put("e", s.elapsedRealtimeMs)
                    if (s.pluggedType != null) put("p", s.pluggedType.name)
                    put("s", s.chargingStatus.name)
                    if (s.temperatureDeciC != null) put("t", s.temperatureDeciC)
                    if (s.chargeCounterUah != null) put("q", s.chargeCounterUah)
                    if (s.interactive != null) put("i", s.interactive)
                    if (s.powerSaveMode != null) put("ps", s.powerSaveMode)
                    put("src", s.source.code)
                    if (s.bootCount != null) put("b", s.bootCount)
                },
            )
        }
    }.toString()

    /** Decodes both the v1 rich object format and the legacy 2.43.0 `[atMs, levelPct, charging]` array format. */
    fun decodeSamples(raw: String): List<BatterySample> = runCatching {
        val a = JSONArray(raw)
        buildList(a.length()) {
            for (i in 0 until a.length()) {
                val item = a.opt(i) ?: continue
                when (item) {
                    is JSONObject -> {
                        val wall = item.optLong("w", -1L)
                        val level = item.optInt("l", -1)
                        if (wall <= 0L || level !in 0..100) continue
                        val charging = item.optBoolean("c", false)
                        val status = item.optString("s", "")
                            .takeIf { it.isNotEmpty() }
                            ?.let { name -> ChargingStatus.entries.firstOrNull { it.name == name } }
                            ?: if (charging) ChargingStatus.Charging else ChargingStatus.Discharging
                        val plugged = item.optString("p", "")
                            .takeIf { it.isNotEmpty() }
                            ?.let { name -> PluggedType.entries.firstOrNull { it.name == name } }
                        add(
                            BatterySample(
                                wallTimeMs = wall,
                                levelPercent = level,
                                charging = charging,
                                elapsedRealtimeMs = if (item.has("e")) item.getLong("e") else null,
                                pluggedType = plugged,
                                chargingStatus = status,
                                temperatureDeciC = if (item.has("t")) item.getInt("t") else null,
                                chargeCounterUah = if (item.has("q")) item.getLong("q").takeIf { it > 0L } else null,
                                interactive = if (item.has("i")) item.getBoolean("i") else null,
                                powerSaveMode = if (item.has("ps")) item.getBoolean("ps") else null,
                                source = SampleSource.fromCode(item.optString("src", SampleSource.Legacy.code)),
                                bootCount = if (item.has("b")) item.getInt("b") else null,
                            ),
                        )
                    }
                    is JSONArray -> {
                        if (item.length() < 3) continue
                        val wall = item.getLong(0)
                        val level = item.getInt(1)
                        if (wall <= 0L || level !in 0..100) continue
                        val charging = item.getBoolean(2)
                        add(
                            BatterySample(
                                wallTimeMs = wall,
                                levelPercent = level,
                                charging = charging,
                                source = SampleSource.Legacy,
                            ),
                        )
                    }
                }
            }
        }
    }.getOrDefault(emptyList())

    fun encodeFixNowMemory(memory: FixNowMemory): String = JSONObject().apply {
        put("dismissed", JSONArray(memory.dismissedIds.sorted()))
        put("reviewed", JSONArray(memory.reviewedIds.sorted()))
        put("attempted", JSONArray(memory.attemptedIds.sorted()))
        put("verified", JSONArray(memory.verifiedIds.sorted()))
    }.toString()

    fun decodeFixNowMemory(raw: String): FixNowMemory = runCatching {
        val o = JSONObject(raw)
        fun readSet(key: String): Set<String> {
            val arr = o.optJSONArray(key) ?: return emptySet()
            return buildSet {
                for (i in 0 until arr.length()) {
                    arr.optString(i)?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        FixNowMemory(
            dismissedIds = readSet("dismissed"),
            reviewedIds = readSet("reviewed"),
            attemptedIds = readSet("attempted"),
            verifiedIds = readSet("verified"),
        )
    }.getOrDefault(FixNowMemory())

    /** True when [b] occurred after a device reboot relative to earlier sample [a]. */
    fun isRebootBetween(a: BatterySample, b: BatterySample): Boolean {
        if (a.bootCount != null && b.bootCount != null) {
            return b.bootCount != a.bootCount
        }
        if (a.elapsedRealtimeMs != null && b.elapsedRealtimeMs != null) {
            return b.elapsedRealtimeMs < a.elapsedRealtimeMs
        }
        return false
    }

    /**
     * Returns the monotonic duration in milliseconds between earlier sample [a] and later sample [b],
     * or `null` if a reboot occurred between them or duration is non-positive.
     * Uses [BatterySample.elapsedRealtimeMs] within a boot so wall-clock / timezone adjustments never corrupt durations.
     */
    fun intraBootDurationMs(a: BatterySample, b: BatterySample): Long? {
        if (isRebootBetween(a, b)) return null
        val delta = if (a.elapsedRealtimeMs != null && b.elapsedRealtimeMs != null) {
            b.elapsedRealtimeMs - a.elapsedRealtimeMs
        } else {
            b.wallTimeMs - a.wallTimeMs
        }
        return delta.takeIf { it > 0L }
    }

    /**
     * Orders samples chronologically while remaining resilient to wall-clock jumps and reboots:
     * - When all samples carry [BatterySample.bootCount], orders strictly by `(bootCount, elapsedRealtimeMs ?: wallTimeMs)`.
     * - When samples carry [BatterySample.elapsedRealtimeMs] without [BatterySample.bootCount], preserves recorded
     *   chronological order if any backward wall-clock jump occurred within a boot (elapsed increasing while wall decreased),
     *   and sorts by elapsed/wall if the input itself is reversed.
     * - Legacy samples without elapsedRealtime are sorted by [BatterySample.wallTimeMs].
     */
    fun orderSamples(samples: List<BatterySample>): List<BatterySample> {
        val valid = samples.filter { it.levelPercent in 0..100 && it.wallTimeMs > 0L }
        if (valid.size <= 1) return valid
        if (valid.all { it.bootCount != null }) {
            return valid.sortedWith(
                compareBy<BatterySample> { it.bootCount }
                    .thenBy { it.elapsedRealtimeMs ?: it.wallTimeMs }
                    .thenBy { it.wallTimeMs },
            )
        }
        val allHaveElapsed = valid.all { it.elapsedRealtimeMs != null }
        if (!allHaveElapsed) {
            return valid.sortedBy { it.wallTimeMs }
        }
        // Check if input already represents chronological recording with either monotonic elapsed (possible wall clock jump)
        // or a reboot (wall forward, elapsed reset). Only re-sort if BOTH wall and elapsed went backward (genuinely unsorted).
        val hasGenuinelyUnsortedPair = valid.zipWithNext().any { (a, b) ->
            b.wallTimeMs < a.wallTimeMs && b.elapsedRealtimeMs!! < a.elapsedRealtimeMs!!
        }
        return if (hasGenuinelyUnsortedPair) {
            valid.sortedWith(compareBy<BatterySample> { it.wallTimeMs }.thenBy { it.elapsedRealtimeMs })
        } else {
            valid
        }
    }

    /**
     * Appends [sample] enforcing 7-day retention, 3,000-sample cap, source-aware throttling, and dedup.
     * Returns whether [sample] was accepted so [TuneStore] can skip disk writes on throttled/duplicate reads.
     */
    fun appendSampleWithResult(
        existing: List<BatterySample>,
        sample: BatterySample,
        maxAgeMs: Long = MAX_SAMPLE_AGE_MS,
        maxCount: Int = MAX_SAMPLE_COUNT,
        opportunisticThrottleMs: Long = OPPORTUNISTIC_THROTTLE_MS,
    ): SampleAppendResult {
        if (sample.levelPercent !in 0..100 || sample.wallTimeMs <= 0L) {
            return SampleAppendResult(existing.takeLast(maxCount), accepted = false, reason = "invalid_sample")
        }

        val orderedExisting = orderSamples(existing)
        val refWallMs = maxOf(sample.wallTimeMs, orderedExisting.maxOfOrNull { it.wallTimeMs } ?: sample.wallTimeMs)
        val cutoffWallMs = refWallMs - maxAgeMs

        val retained = orderedExisting.filter { prev ->
            val sameBoot = !isRebootBetween(prev, sample) &&
                (prev.bootCount == null || sample.bootCount == null || prev.bootCount == sample.bootCount)
            val recentByElapsed = sameBoot &&
                prev.elapsedRealtimeMs != null &&
                sample.elapsedRealtimeMs != null &&
                (sample.elapsedRealtimeMs - prev.elapsedRealtimeMs) in 0L..maxAgeMs
            recentByElapsed || prev.wallTimeMs >= cutoffWallMs
        }.toMutableList()

        val last = retained.lastOrNull()
        if (last != null) {
            val rebooted = isRebootBetween(last, sample)
            val deltaMs = if (!rebooted && last.elapsedRealtimeMs != null && sample.elapsedRealtimeMs != null) {
                sample.elapsedRealtimeMs - last.elapsedRealtimeMs
            } else {
                sample.wallTimeMs - last.wallTimeMs
            }
            val isChargingTransition =
                sample.definiteChargingState != last.definiteChargingState ||
                    (sample.pluggedType != null && last.pluggedType != null && sample.pluggedType != last.pluggedType)

            if (!rebooted) {
                when (sample.source) {
                    SampleSource.ChargeCallback -> {
                        if (!isChargingTransition &&
                            deltaMs in 0L until TRANSITION_DEDUP_MS &&
                            last.levelPercent == sample.levelPercent &&
                            last.definiteChargingState == sample.definiteChargingState
                        ) {
                            return SampleAppendResult(retained.takeLast(maxCount), accepted = false, reason = "dedup_transition")
                        }
                    }
                    SampleSource.LauncherResume,
                    SampleSource.RulesCallback,
                    SampleSource.HomeResume,
                    -> {
                        if (!isChargingTransition && deltaMs in 0L until opportunisticThrottleMs) {
                            return SampleAppendResult(retained.takeLast(maxCount), accepted = false, reason = "throttled")
                        }
                    }
                    SampleSource.TuneRefresh,
                    SampleSource.Legacy,
                    -> {
                        if (!isChargingTransition &&
                            deltaMs in 0L until REFRESH_DEDUP_MS &&
                            last.levelPercent == sample.levelPercent &&
                            last.charging == sample.charging &&
                            last.chargingStatus == sample.chargingStatus &&
                            last.pluggedType == sample.pluggedType &&
                            last.powerSaveMode == sample.powerSaveMode
                        ) {
                            return SampleAppendResult(retained.takeLast(maxCount), accepted = false, reason = "dedup_identical")
                        }
                    }
                }
            }
        }

        retained += sample
        val finalOrdered = if (retained.size <= 1) retained else orderSamples(retained)
        return SampleAppendResult(finalOrdered.takeLast(maxCount), accepted = true, reason = sample.source.code)
    }

    /** Convenience wrapper returning the updated sample list. */
    fun appendSample(
        existing: List<BatterySample>,
        sample: BatterySample,
        maxAgeMs: Long = MAX_SAMPLE_AGE_MS,
        maxCount: Int = MAX_SAMPLE_COUNT,
        opportunisticThrottleMs: Long = OPPORTUNISTIC_THROTTLE_MS,
    ): List<BatterySample> = appendSampleWithResult(
        existing = existing,
        sample = sample,
        maxAgeMs = maxAgeMs,
        maxCount = maxCount,
        opportunisticThrottleMs = opportunisticThrottleMs,
    ).samples
}

/**
 * Single shared on-device persistence store for battery samples (7 days / 3,000 samples),
 * Before/After snapshots, and Fix Now memory. Used by Tune, ChargeReceiver, Launcher, Rules, and Home.
 * Zero networking; performs disk writes only when a new sample is genuinely accepted.
 */
class TuneStore(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val prefs = appContext.getSharedPreferences("tune", Context.MODE_PRIVATE)
    private val baselineFile = File(appContext.filesDir, "tune_baseline.json")
    private val samplesFile = File(appContext.filesDir, "tune_battery_samples.json")
    private val fixNowFile = File(appContext.filesDir, "tune_fix_now.json")

    private val lock = Any()
    private var cachedSamples: List<BatterySample>? = null

    /** Count of actual sample-file disk writes performed by this instance (used to verify zero-write throttling). */
    @Volatile
    var sampleWriteCount: Int = 0
        private set

    fun loadSamples(): List<BatterySample> = synchronized(lock) {
        loadSamplesLocked()
    }

    private fun loadSamplesLocked(): List<BatterySample> {
        cachedSamples?.let { return it }
        val loaded = if (samplesFile.exists()) {
            runCatching { TuneCodec.decodeSamples(samplesFile.readText()) }.getOrDefault(emptyList())
        } else {
            // One-time migration from 2.43.0 SharedPreferences sample list.
            val legacyRaw = prefs.getString("samples", null)
            if (!legacyRaw.isNullOrBlank()) {
                TuneCodec.decodeSamples(legacyRaw).also { migrated ->
                    if (migrated.isNotEmpty()) {
                        writeSamplesLocked(migrated)
                        prefs.edit().remove("samples").apply()
                    }
                }
            } else {
                emptyList()
            }
        }
        cachedSamples = loaded
        return loaded
    }

    private fun writeSamplesLocked(samples: List<BatterySample>) {
        runCatching {
            val encoded = TuneCodec.encodeSamples(samples)
            val tmp = File(samplesFile.parentFile, "${samplesFile.name}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(samplesFile)) {
                samplesFile.writeText(encoded)
                tmp.delete()
            }
            sampleWriteCount++
        }
    }

    fun recordSampleResult(
        sample: BatterySample,
        opportunisticThrottleMs: Long = TuneCodec.OPPORTUNISTIC_THROTTLE_MS,
    ): SampleAppendResult = synchronized(lock) {
        val current = loadSamplesLocked()
        val result = TuneCodec.appendSampleWithResult(
            existing = current,
            sample = sample,
            opportunisticThrottleMs = opportunisticThrottleMs,
        )
        if (result.accepted) {
            cachedSamples = result.samples
            writeSamplesLocked(result.samples)
        }
        result
    }

    fun recordSample(sample: BatterySample): List<BatterySample> = recordSampleResult(sample).samples

    fun clearSamples() = synchronized(lock) {
        cachedSamples = emptyList()
        runCatching { if (samplesFile.exists()) samplesFile.delete() }
        prefs.edit().remove("samples").apply()
    }

    fun loadBaseline(): TuneSnapshot? = runCatching {
        if (!baselineFile.exists()) return null
        TuneCodec.decodeSnapshot(baselineFile.readText())
    }.getOrNull()

    fun saveBaseline(snapshot: TuneSnapshot) {
        runCatching { baselineFile.writeText(TuneCodec.encodeSnapshot(snapshot)) }
    }

    fun clearBaseline() {
        runCatching { if (baselineFile.exists()) baselineFile.delete() }
    }

    fun loadFixNowMemory(): FixNowMemory = runCatching {
        if (!fixNowFile.exists()) return FixNowMemory()
        TuneCodec.decodeFixNowMemory(fixNowFile.readText())
    }.getOrDefault(FixNowMemory())

    fun saveFixNowMemory(memory: FixNowMemory) {
        runCatching { fixNowFile.writeText(TuneCodec.encodeFixNowMemory(memory)) }
    }

    fun saveLastScore(score: Int, atMs: Long) {
        prefs.edit().putInt("last_score", score).putLong("last_at", atMs).apply()
    }

    fun loadLastScore(): Pair<Int, Long>? =
        prefs.getInt("last_score", -1).takeIf { it >= 0 }?.let { it to prefs.getLong("last_at", 0L) }

    companion object {
        private val instances = ConcurrentHashMap<String, TuneStore>()

        /** Returns the single process-wide [TuneStore] for this app data directory. */
        fun shared(context: Context): TuneStore {
            val appCtx = context.applicationContext ?: context
            val key = runCatching { appCtx.filesDir.canonicalPath }.getOrDefault(appCtx.packageName)
            return instances.getOrPut(key) { TuneStore(appCtx) }
        }
    }
}

/**
 * Opportunistic Android battery sample reader feeding the single shared [TuneStore].
 *
 * Strictly opportunistic: called only when Ultimate is already awake (launcher resume,
 * dynamic charge callbacks, explicit Tune refresh, Home refresh, or RulesService while already running).
 * Never starts a foreground service, wakelock, exact alarm, or periodic worker.
 */
object BatterySampler {
    fun readSample(
        context: Context,
        source: SampleSource,
        batteryIntent: Intent? = null,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        transitionCharging: Boolean? = null,
    ): BatterySample? {
        val intent = batteryIntent ?: runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return null

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return null
        val pct = (level * 100 / scale).coerceIn(0, 100)

        val rawStatus = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        var status = when (rawStatus) {
            BatteryManager.BATTERY_STATUS_CHARGING -> ChargingStatus.Charging
            BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargingStatus.Discharging
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargingStatus.NotCharging
            BatteryManager.BATTERY_STATUS_FULL -> ChargingStatus.Full
            else -> ChargingStatus.Unknown
        }

        val rawPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        var plugged = rawPlugged.takeIf { it >= 0 }?.let { code ->
            when {
                code == 0 -> PluggedType.Unplugged
                (code and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> PluggedType.Wireless
                (code and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> PluggedType.Ac
                (code and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> PluggedType.Usb
                Build.VERSION.SDK_INT >= 33 && (code and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> PluggedType.Dock
                else -> PluggedType.Unplugged
            }
        }

        var charging = status == ChargingStatus.Charging || status == ChargingStatus.Full ||
            (plugged != null && plugged != PluggedType.Unplugged)

        // When invoked from ACTION_POWER_CONNECTED / ACTION_POWER_DISCONNECTED, sticky EXTRA_STATUS/EXTRA_PLUGGED
        // can occasionally lag by milliseconds; honour the transition explicitly so charging edges are never misclassified.
        if (transitionCharging == true) {
            charging = true
            if (status == ChargingStatus.Discharging || status == ChargingStatus.Unknown) {
                status = ChargingStatus.Charging
            }
            if (plugged == PluggedType.Unplugged) {
                plugged = null
            }
        } else if (transitionCharging == false) {
            charging = false
            status = ChargingStatus.Discharging
            plugged = PluggedType.Unplugged
        }

        val tempDeciC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE && it in -500..1500 }

        val bm = runCatching { context.getSystemService(BatteryManager::class.java) }.getOrNull()
        val chargeCounterUah = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                ?.takeIf { it != Int.MIN_VALUE && it > 0 }
                ?.toLong()
        }.getOrNull()

        val pm = runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
        val interactive = runCatching { pm?.isInteractive }.getOrNull()
        val powerSave = runCatching { pm?.isPowerSaveMode }.getOrNull()
        val bootCount = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrNull()?.takeIf { it >= 0 }

        return BatterySample(
            wallTimeMs = nowMs,
            levelPercent = pct,
            charging = charging,
            elapsedRealtimeMs = elapsedRealtimeMs,
            pluggedType = plugged,
            chargingStatus = status,
            temperatureDeciC = tempDeciC,
            chargeCounterUah = chargeCounterUah,
            interactive = interactive,
            powerSaveMode = powerSave,
            source = source,
            bootCount = bootCount,
        )
    }

    /** Captures and records one opportunistic sample into the shared [TuneStore], honouring throttle/dedup rules. */
    fun sampleOpportunistic(
        context: Context,
        source: SampleSource,
        batteryIntent: Intent? = null,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        transitionCharging: Boolean? = null,
        opportunisticThrottleMs: Long = TuneCodec.OPPORTUNISTIC_THROTTLE_MS,
    ): SampleAppendResult? {
        val sample = readSample(
            context = context,
            source = source,
            batteryIntent = batteryIntent,
            nowMs = nowMs,
            elapsedRealtimeMs = elapsedRealtimeMs,
            transitionCharging = transitionCharging,
        ) ?: return null
        return TuneStore.shared(context).recordSampleResult(sample, opportunisticThrottleMs)
    }
}
