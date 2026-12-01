package app.ultimate.battery

import app.ultimate.tune.TuneTarget
import org.json.JSONObject

/**
 * The three honest states of a Fix Now item:
 * - [Suggested]: worth doing, not done yet (or not confirmed yet).
 * - [Verified]: Ultimate can read the setting itself, and a re-measure after the suggestion showed it really changed.
 * - [Reviewed]: Ultimate cannot read this setting; you marked it reviewed. It stays unverified and says so.
 */
enum class FixState(val label: String) { Suggested("Suggested"), Verified("Verified done"), Reviewed("Reviewed (unverified)") }

/** Whether Ultimate can read the fact behind an item ([Readable]) or only you can check it ([Unreadable]). */
enum class FixKind { Readable, Unreadable }

/** The facts Fix Now reads; null = Android did not report it this time (never treated as good or bad). */
data class FixFacts(
    val powerSaveMode: Boolean?,
    val screenTimeoutMs: Long?,
    val adaptiveBrightness: Boolean?,
    val refreshRateHz: Float?,
    val lowerRefreshHz: Int?,
    val batteryPct: Int?,
    val charging: Boolean?,
    /** Latest measured drain, %/h, only when [BatteryDrain] produced a real rate. */
    val drainPctPerHour: Float?,
    /** The top usage-estimate app with heavy background time, if any (package, label). */
    val heavyBackgroundApp: Pair<String, String>? = null,
)

/** What is remembered between measurements for one item. */
data class FixRecord(val id: String, val state: FixState, val sinceMs: Long, val badValue: String = "", val changedAtMs: Long = 0L, val dismissed: Boolean = false)

data class FixItem(
    val id: String,
    val title: String,
    val detail: String,
    val kind: FixKind,
    val state: FixState,
    val target: TuneTarget,
    val evidence: String,
    /** You hid it; it stays hidden across measurements until you show dismissed items again. Its state is still tracked. */
    val dismissed: Boolean = false,
) {
    /** Only items Ultimate cannot read can be marked reviewed; readable ones are confirmed by re-measuring. */
    val canMarkReviewed get() = kind == FixKind.Unreadable && state == FixState.Suggested
}

object FixNow {
    const val LONG_TIMEOUT_MS = 60_000L
    const val HIGH_REFRESH_HZ = 65f
    const val HIGH_DRAIN_PCT_PER_HOUR = 8f
    const val LOW_BATTERY_PCT = 30

    /** One readable check: null = unknown this time, true = needs fixing, with the value as words. */
    private data class Check(val id: String, val bad: Boolean?, val value: String, val title: String, val detail: String, val target: TuneTarget, val applicable: Boolean = true)

    private fun readable(f: FixFacts): List<Check> = listOf(
        Check(
            "battery_saver",
            f.powerSaveMode?.let { on -> !on },
            when (f.powerSaveMode) { true -> "Battery Saver on"; false -> "Battery Saver off"; null -> "unavailable" },
            "Turn on Battery Saver",
            "Battery is low or draining fast. Battery Saver limits background work and visual effects until you charge.",
            TuneTarget.BatterySaver,
            // Only worth suggesting while the battery is low on battery power or draining fast; otherwise the item is dropped.
            applicable = f.powerSaveMode == true || (f.batteryPct != null && f.batteryPct <= LOW_BATTERY_PCT && f.charging == false) ||
                (f.drainPctPerHour ?: 0f) >= HIGH_DRAIN_PCT_PER_HOUR,
        ),
        Check(
            "screen_timeout",
            f.screenTimeoutMs?.let { it > LONG_TIMEOUT_MS },
            f.screenTimeoutMs?.let { "timeout ${it / 1000} s" } ?: "unavailable",
            "Shorten screen timeout to 30 s or 1 min",
            "The screen is the biggest single drain; a long timeout keeps it lit after you stop looking.",
            TuneTarget.DisplaySettings,
        ),
        Check(
            "adaptive_brightness",
            f.adaptiveBrightness?.let { !it },
            when (f.adaptiveBrightness) { true -> "adaptive brightness on"; false -> "adaptive brightness off"; null -> "unavailable" },
            "Turn on adaptive brightness",
            "Lets the phone dim the screen in darker rooms instead of holding a fixed level.",
            TuneTarget.DisplaySettings,
        ),
        Check(
            "refresh_rate",
            f.refreshRateHz?.let { hz -> hz > HIGH_REFRESH_HZ },
            f.refreshRateHz?.let { "${it.toInt()} Hz now" } ?: "unavailable",
            "Use the standard refresh rate (${f.lowerRefreshHz ?: 60} Hz)",
            "High refresh looks smoother but costs battery. As read from Android's current display mode, which some phones vary on their own.",
            TuneTarget.DisplaySettings,
            applicable = f.refreshRateHz == null || f.refreshRateHz <= HIGH_REFRESH_HZ || f.lowerRefreshHz != null,
        ),
    )

    /** Items Ultimate cannot check; they can only be marked reviewed by you. */
    private fun unreadable(f: FixFacts): List<FixItem> = buildList {
        add(FixItem("adaptive_battery", "Check Adaptive Battery is on",
            "Adaptive Battery learns which apps you rarely use and limits them. Ultimate does not read this setting, so it cannot verify it.",
            FixKind.Unreadable, FixState.Suggested, TuneTarget.AdaptiveBattery, "Not readable by apps"))
        add(FixItem("battery_protection", "Review Battery Protection (charge limit)",
            "Long-term battery health, not today's runtime: a charge limit (around 80–85 %) or adaptive charging eases wear over months. Phones name and place it differently and apps cannot read it, so Ultimate cannot verify it.",
            FixKind.Unreadable, FixState.Suggested, TuneTarget.BatteryProtection, "Not readable by apps"))
        f.heavyBackgroundApp?.let { (pkg, label) ->
            add(FixItem("app_background:$pkg", "Review background use of $label",
                "It has the highest background usage estimate today. Restricting background can break messaging, alarms, wearables and VPNs, so only restrict it if you don't rely on it. Ultimate never changes this; you choose in Android Settings.",
                FixKind.Unreadable, FixState.Suggested, TuneTarget.AppBattery(pkg), "Usage estimate from Usage Access"))
        }
    }

    /**
     * One measurement: returns the list to show and the records to keep.
     * Readable items: bad with no record -> Suggested; Suggested and now good on a later measurement -> Verified;
     * Verified and bad again -> Suggested again; good with no record -> not shown (already fine); unknown -> unchanged.
     * Unreadable items: Suggested until you mark them Reviewed; never Verified.
     */
    fun evaluate(facts: FixFacts, records: Map<String, FixRecord>, nowMs: Long): Pair<List<FixItem>, Map<String, FixRecord>> {
        val next = records.toMutableMap()
        val items = mutableListOf<FixItem>()
        for (c in readable(facts)) {
            val rec = records[c.id]
            if (!c.applicable) { next.remove(c.id); continue }
            val state: FixState? = when {
                c.bad == null -> rec?.state
                rec == null -> if (c.bad) FixState.Suggested.also { next[c.id] = FixRecord(c.id, it, nowMs, c.value) } else null
                rec.state == FixState.Suggested && !c.bad && nowMs > rec.sinceMs -> FixState.Verified.also { next[c.id] = rec.copy(state = it, changedAtMs = nowMs) }
                rec.state == FixState.Verified && c.bad -> FixState.Suggested.also { next[c.id] = FixRecord(c.id, it, nowMs, c.value, dismissed = rec.dismissed) }
                else -> rec.state
            }
            if (state != null) {
                val r = next[c.id]
                val evidence = if (state == FixState.Verified && r != null) "Was ${r.badValue}, now ${c.value} (re-measured)" else c.value
                items += FixItem(c.id, c.title, c.detail, FixKind.Readable, state, c.target, evidence, dismissed = next[c.id]?.dismissed == true)
            }
        }
        for (u in unreadable(facts)) {
            val rec = records[u.id]
            if (rec == null) next[u.id] = FixRecord(u.id, FixState.Suggested, nowMs)
            items += u.copy(state = if (rec?.state == FixState.Reviewed) FixState.Reviewed else FixState.Suggested, dismissed = rec?.dismissed == true)
        }
        return items.sortedBy { it.state.ordinal } to next
    }

    /** Marks an unreadable item reviewed. Readable items are ignored: only a re-measure can mark them done. */
    fun markReviewed(records: Map<String, FixRecord>, id: String, nowMs: Long): Map<String, FixRecord> {
        if (!isUnreadable(id)) return records
        return records + (id to FixRecord(id, FixState.Reviewed, nowMs, changedAtMs = nowMs, dismissed = records[id]?.dismissed == true))
    }

    /** Hides an item; remembered with its record, so it stays hidden after the next measurement and a restart. */
    fun dismiss(records: Map<String, FixRecord>, id: String, nowMs: Long): Map<String, FixRecord> =
        records + (id to (records[id]?.copy(dismissed = true) ?: FixRecord(id, FixState.Suggested, nowMs, dismissed = true)))

    /** Shows every dismissed item again (their states are unchanged). */
    fun restoreDismissed(records: Map<String, FixRecord>): Map<String, FixRecord> = records.mapValues { it.value.copy(dismissed = false) }

    fun isUnreadable(id: String) = id == "adaptive_battery" || id == "battery_protection" || id.startsWith("app_background:")

    fun encode(records: Map<String, FixRecord>): String = JSONObject().apply {
        records.values.forEach { r -> put(r.id, JSONObject().put("s", r.state.name).put("t", r.sinceMs).put("v", r.badValue).put("c", r.changedAtMs).apply { if (r.dismissed) put("d", true) }) }
    }.toString()

    fun decode(raw: String?): Map<String, FixRecord> = runCatching {
        val o = JSONObject(raw ?: return emptyMap())
        o.keys().asSequence().mapNotNull { k ->
            runCatching { val r = o.getJSONObject(k); FixRecord(k, FixState.valueOf(r.getString("s")), r.getLong("t"), r.optString("v"), r.optLong("c"), r.optBoolean("d", false)) }.getOrNull()
        }.associateBy { it.id }
    }.getOrDefault(emptyMap())
}
