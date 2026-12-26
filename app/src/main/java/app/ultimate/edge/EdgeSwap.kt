package app.ultimate.edge

import android.content.Context
import app.ultimate.battery.BatteryDrain
import app.ultimate.battery.BatteryRepository
import app.ultimate.battery.ChargeSpan
import app.ultimate.battery.ScreenDrain
import app.ultimate.battery.ScreenEvent
import app.ultimate.timeline.ChargeLog
import app.ultimate.tune.BatterySample
import app.ultimate.tune.TuneCollector
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How fast the whole phone's battery went over some stretch of days: percent an hour with the screen on and off, and how many hours of each were
 * measured. Null where there wasn't enough to say. [all] is every hour together, for phones without Usage access.
 */
data class Pace(val on: Float?, val off: Float?, val all: Float?, val onH: Float, val offH: Float, val hours: Float = onH + offH) {
    fun encode() = listOf(on, off, all, onH, offH, hours).joinToString(",") { it?.toString() ?: "" }
    companion object {
        fun decode(s: String?): Pace? { val p = s?.split(',')?.takeIf { it.size == 6 }?.map { it.toFloatOrNull() } ?: return null; return Pace(p[0], p[1], p[2], p[3] ?: 0f, p[4] ?: 0f, p[5] ?: 0f) }
    }
}

/** The battery before One Hand Operation + went and since. Pure, so it is tested. It compares the whole phone: Android tells no app what another app used. */
object SwapMath {
    const val ON_H = 3f; const val OFF_H = 6f; const val ALL_H = 12f

    /** The pace between two moments, from the readings Ultimate already keeps. Charging and restarts are left out. */
    fun pace(samples: List<BatterySample>, charges: List<ChargeSpan>, events: List<ScreenEvent>?, from: Long, to: Long): Pace {
        val runs = BatteryDrain.dischargeRuns(samples.filter { it.atMs in from..to }, charges).filter { it.size >= 2 }
        val ms = 3_600_000f; val hours = runs.sumOf { it.last().atMs - it.first().atMs } / ms; val drop = runs.sumOf { (it.first().levelPct - it.last().levelPct).coerceAtLeast(0) }
        val all = if (hours >= 1f && drop >= 2) drop / hours else null
        if (events.isNullOrEmpty()) return Pace(null, null, all, 0f, 0f, hours)
        // Android keeps its screen history for fewer days than Ultimate keeps readings. Before it begins nobody knows whether the screen was on, so those hours count only in [Pace.all].
        val known = events.minOf { it.atMs }
        val dark = ScreenDrain.offSpells(events, from, to)
        // Each stretch between two readings dropped so much over so long lit and so long dark. The two paces are the ones that fit all of them best.
        var xx = 0.0; var yy = 0.0; var xy = 0.0; var xd = 0.0; var yd = 0.0; var lit = 0f; var out = 0f
        for (r in runs) for ((a, b) in r.zipWithNext()) {
            if (a.atMs < known) continue
            val y = dark.sumOf { (s, e) -> (minOf(e, b.atMs) - maxOf(s, a.atMs)).coerceAtLeast(0) } / ms; val x = ((b.atMs - a.atMs) / ms - y).coerceAtLeast(0f); val d = (a.levelPct - b.levelPct).toDouble()
            xx += x * x; yy += y * y; xy += x * y; xd += x * d; yd += y * d; lit += x; out += y
        }
        val det = xx * yy - xy * xy
        var on = if (det > 1e-6) (xd * yy - yd * xy) / det else if (xx > 0 && yy == 0.0) xd / xx else Double.NaN; var off = if (det > 1e-6) (yd * xx - xd * xy) / det else Double.NaN
        if (off < 0) { off = 0.0; on = xd / xx } else if (on < 0) { on = 0.0; off = yd / yy }
        return Pace(on.toFloat().takeIf { it.isFinite() && lit >= 1f }, off.toFloat().takeIf { it.isFinite() && out >= 1f }, all, lit, out, hours)
    }

    enum class Verdict { Wait, Better, Same, Worse }
    data class Say(val verdict: Verdict, val title: String, val more: String)

    fun verdict(was: Pace, now: Pace): Say {
        val lit = was.on != null && was.onH >= ON_H
        val a = if (lit) was.on else was.all?.takeIf { was.hours >= ALL_H }
        val b = if (lit) now.on else now.all
        if (a == null) return Say(Verdict.Wait, "No before to compare with", "Ultimate hadn't kept enough battery readings from before. What you see is the pace since.")
        val need = if (lit) ON_H else ALL_H; val have = if (lit) now.onH else now.hours
        if (b == null || have < need) return Say(Verdict.Wait, "Measuring", "${short(have)} of ${short(need)} hours ${if (lit) "with the screen on " else ""}so far. Just use your phone.")
        val d = a - b; val what = if (lit) "an hour with the screen on" else "an hour"
        if (abs(d) < max(0.5f, a * 0.1f)) return Say(Verdict.Same, "About the same", "Any difference is too small to be sure of.")
        if (d < 0) return Say(Verdict.Worse, "Using ${short(-d)}% more $what", "Swipes don't explain that. Busier days or another app might.")
        val min = if (b > 0.2f) ((100f / b - 100f / a) * 60f).roundToInt() else 0
        return Say(Verdict.Better, "Saving ${short(d)}% $what", if (lit && min >= 5) "That's about ${BatteryDrain.span(min * 60_000L)} more screen time from a full battery." else "Your battery lasts longer than it did.")
    }

    fun short(v: Float): String = if (v >= 100f || abs(v - v.roundToInt()) < 0.05f) v.roundToInt().toString() else "%.1f".format(java.util.Locale.US, v)
}

/** Where One Hand Operation + stands. [Asked] is when you went to switch it off: no app can see whether you did, so it asks. */
enum class SwapStage { Never, There, Asked, Off, Gone }

data class SwapView(val stage: SwapStage, val was: Pace? = null, val now: Pace? = null, val sinceMs: Long = 0)

/** Follows the change from One Hand Operation + to Edge gestures. It looks when the page opens and when Edge gestures starts, and never in between. */
object EdgeSwap {
    private const val WEEK = 7 * 86_400_000L
    private fun prefs(c: Context) = c.getSharedPreferences("edge_swap", Context.MODE_PRIVATE)
    private fun here(c: Context) = runCatching { c.packageManager.getApplicationInfo(EdgeBatteryCheck.ONE_HAND, 0).enabled }.getOrNull()

    /** Notes whether it is still there, and keeps the pace from before the moment it is found gone: readings are only kept for a week. */
    fun look(c: Context, now: Long = System.currentTimeMillis()): SwapStage {
        val p = prefs(c); val on = here(c); val at = p.getLong("changed", 0L); val seen = p.getLong("seen", 0L)
        if (on == true) {
            if (at > 0 && p.getBoolean("gone", false)) p.edit().clear().apply() // Installed again: a new beginning.
            p.edit().putLong("seen", now).apply()
            return if (p.getLong("changed", 0L) > 0) SwapStage.Off else if (p.getBoolean("asked", false)) SwapStage.Asked else SwapStage.There
        }
        if (at == 0L) { if (seen == 0L) return SwapStage.Never; changed(c, seen, now, gone = on == null) } else if (on == null && !p.getBoolean("gone", false)) p.edit().putBoolean("gone", true).apply()
        return if (on == null) SwapStage.Gone else SwapStage.Off
    }

    private fun changed(c: Context, before: Long, now: Long, gone: Boolean) = prefs(c).edit().putString("was", pace(c, before - WEEK, before).encode()).putLong("changed", now).putBoolean("gone", gone).remove("asked").apply()
    fun asked(c: Context, yes: Boolean) = prefs(c).edit().putBoolean("asked", yes).apply()
    /** You said it is switched off. */
    fun off(c: Context, now: Long = System.currentTimeMillis()) = changed(c, now, now, gone = false)
    fun again(c: Context) = prefs(c).edit().clear().apply()

    fun view(c: Context, now: Long = System.currentTimeMillis()): SwapView {
        val s = look(c, now); val p = prefs(c); val at = p.getLong("changed", 0L)
        return when (s) {
            SwapStage.Never -> SwapView(s)
            SwapStage.There, SwapStage.Asked -> SwapView(s, was = pace(c, now - WEEK, now))
            else -> SwapView(s, Pace.decode(p.getString("was", null)), pace(c, max(at, now - WEEK), now), at)
        }
    }

    private fun pace(c: Context, from: Long, to: Long): Pace = runCatching {
        val charges = (ChargeLog.sessions(c) + listOfNotNull(ChargeLog.current(c, to))).map { ChargeSpan(it.start, it.end, it.inferred) }
        SwapMath.pace(BatteryRepository.get(c).samples(), charges, TuneCollector(c).readScreenEvents(from, to), from, to)
    }.getOrDefault(Pace(null, null, null, 0f, 0f))
}
