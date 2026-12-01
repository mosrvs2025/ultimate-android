package app.ultimate.tune

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pure JSON codec for [TuneSnapshot] and [BatterySample] so persistence round-trips are unit-tested.
 */
object TuneCodec {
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
            put(JSONArray().put(s.atMs).put(s.levelPct).put(s.charging))
        }
    }.toString()

    fun decodeSamples(raw: String): List<BatterySample> = runCatching {
        val a = JSONArray(raw)
        (0 until a.length()).map { i ->
            val row = a.getJSONArray(i)
            BatterySample(row.getLong(0), row.getInt(1), row.getBoolean(2))
        }
    }.getOrDefault(emptyList())

    /** Appends [sample] while trimming stale (> 72 h) and redundant (< 2 min identical) entries. */
    fun appendSample(
        existing: List<BatterySample>,
        sample: BatterySample,
        maxAgeMs: Long = 72L * 3_600_000L,
        maxCount: Int = 200,
    ): List<BatterySample> {
        val cutoff = sample.atMs - maxAgeMs
        val recent = existing.filter { it.atMs >= cutoff }.sortedBy { it.atMs }.toMutableList()
        val last = recent.lastOrNull()
        if (last != null &&
            sample.atMs - last.atMs < 120_000L &&
            last.levelPct == sample.levelPct &&
            last.charging == sample.charging
        ) {
            return recent.takeLast(maxCount)
        }
        recent += sample
        return recent.takeLast(maxCount)
    }
}

/** On-device persistence for Tune battery samples and Before/After snapshots. Nothing leaves the phone. */
class TuneStore(context: Context) {
    private val prefs = context.getSharedPreferences("tune", Context.MODE_PRIVATE)
    private val baselineFile = File(context.filesDir, "tune_baseline.json")

    fun loadSamples(): List<BatterySample> = TuneCodec.decodeSamples(prefs.getString("samples", "[]") ?: "[]")

    fun recordSample(sample: BatterySample): List<BatterySample> {
        val updated = TuneCodec.appendSample(loadSamples(), sample)
        prefs.edit().putString("samples", TuneCodec.encodeSamples(updated)).apply()
        return updated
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

    fun saveLastScore(score: Int, atMs: Long) {
        prefs.edit().putInt("last_score", score).putLong("last_at", atMs).apply()
    }

    /** Fix Now item states between measurements (see [app.ultimate.battery.FixNow]). */
    fun loadFixRecords(): Map<String, app.ultimate.battery.FixRecord> = app.ultimate.battery.FixNow.decode(prefs.getString("fix_now", null))

    fun saveFixRecords(records: Map<String, app.ultimate.battery.FixRecord>) {
        prefs.edit().putString("fix_now", app.ultimate.battery.FixNow.encode(records)).apply()
    }

    fun loadLastScore(): Pair<Int, Long>? =
        prefs.getInt("last_score", -1).takeIf { it >= 0 }?.let { it to prefs.getLong("last_at", 0L) }
}
