package app.ultimate.tune

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.battery.BatteryDay
import app.ultimate.battery.BatteryDrain
import app.ultimate.battery.BatteryInsights
import app.ultimate.battery.DrainResult
import app.ultimate.battery.FixItem
import app.ultimate.battery.FixKind
import app.ultimate.battery.FixState
import app.ultimate.battery.GapReason
import app.ultimate.launcher.LocalLook

/** Shown wherever Tune opens an app's battery page. */
internal const val RESTRICT_WARNING =
    "Restricting background can break messaging, alarms, wearables and VPNs. Ultimate never changes this setting; you choose in Android Settings."

/** Pure words for the battery cards, tested without a phone. */
object BatteryWords {
    fun drain(r: DrainResult): String = BatteryDrain.words(r)

    /** Chart axis label in the phone's current time zone: "18:00" on the 24 h chart, "Mon" on the 7-day one. */
    fun axisLabel(ms: Long, week: Boolean, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofPattern(if (week) "EEE" else "HH:mm", Locale.US).format(Instant.ofEpochMilli(ms).atZone(zone))

    /** "18 readings · 62% of the day covered · 2 gaps (phone idle) · 1 restart", or why there is nothing to draw. */
    fun coverage(day: BatteryDay): String {
        if (day.sampleCount == 0) return "No readings in this window yet. Readings are taken when you go home, open Tune or Timeline, or plug in."
        val idle = day.gaps.count { it.reason == GapReason.NoReadings }
        val reboots = day.gaps.count { it.reason == GapReason.Reboot }
        return listOfNotNull(
            "${day.sampleCount} reading${if (day.sampleCount == 1) "" else "s"}",
            "${(day.coverage * 100).toInt()}% covered",
            idle.takeIf { it > 0 }?.let { "$it gap${if (it == 1) "" else "s"} (phone idle or not opened)" },
            reboots.takeIf { it > 0 }?.let { "$it restart${if (it == 1) "" else "s"}" },
        ).joinToString(" · ")
    }
}

/** 24 h (or 7 d) battery line with charging bands and gaps that stay gaps (chart drawing ported from Gemini's 2.47.0 build). */
@Composable
internal fun BatteryTimelineCard(insights: BatteryInsights?, onOpenBatteryUsage: () -> Unit, zone: ZoneId = ZoneId.systemDefault()) {
    val look = LocalLook.current
    var week by rememberSaveable { mutableStateOf(false) }
    HudCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (week) "BATTERY · 7 DAYS" else "BATTERY · 24 H", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
            HudSecondaryButton(if (week) "Show 24 h" else "Show 7 days") { week = !week }
        }
        if (insights == null) {
            Text("Reading the battery log…", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            return@HudCard
        }
        val day = if (week) insights.week else insights.day
        Spacer(Modifier.height(8.dp))
        val axis = TextStyle(fontFeatureSettings = "tnum")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.height(120.dp).width(30.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                listOf("100%", "50%", "0%").forEach { Text(it, color = look.dim, fontSize = 9.sp, fontFamily = look.face, style = axis) }
            }
            Spacer(Modifier.width(6.dp))
            BatteryChart(day, Modifier.weight(1f).height(120.dp).semantics { contentDescription = "Battery level chart. ${BatteryWords.coverage(day)}" })
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().padding(start = 36.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(BatteryWords.axisLabel(day.fromMs, week, zone), color = look.dim, fontSize = 10.sp, fontFamily = look.face, style = axis)
            Text(BatteryWords.axisLabel(day.fromMs + (day.toMs - day.fromMs) / 2, week, zone), color = look.dim, fontSize = 10.sp, fontFamily = look.face, style = axis)
            Text("Now", color = look.dim, fontSize = 10.sp, fontFamily = look.face, style = axis)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendDot(look.pulse, "On battery")
            LegendDot(look.ok, "Charging")
            LegendDot(look.dim.copy(alpha = 0.5f), "Gap (no readings)")
        }
        Spacer(Modifier.height(6.dp))
        Text(BatteryWords.coverage(day), color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        Spacer(Modifier.height(8.dp))
        FactRow("Latest drain", BatteryWords.drain(insights.latest))
        FactRow("Last 24 h on battery", BatteryWords.drain(insights.last24h))
        Spacer(Modifier.height(4.dp))
        Text(
            "Lighter green = charging times worked out from readings. Shaded stretches are gaps: Ultimate never wakes the phone to measure, so time in Doze has no readings and no line.",
            color = look.dim, fontSize = 11.sp, fontFamily = look.face,
        )
        Spacer(Modifier.height(8.dp))
        HudActionButton("Android battery usage", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenBatteryUsage)
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val look = LocalLook.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, color = look.dim, fontSize = 10.sp, fontFamily = look.face)
    }
}

/** Static chart (no animation, so reduced motion needs nothing): grid, shaded gaps, charging bands, then the measured line. */
@Composable
private fun BatteryChart(day: BatteryDay, modifier: Modifier) {
    val look = LocalLook.current
    Canvas(modifier) {
        val padY = 6.dp.toPx()
        val plotH = (size.height - 2 * padY).coerceAtLeast(1f)
        val span = (day.toMs - day.fromMs).coerceAtLeast(1L).toFloat()
        fun x(t: Long) = ((t - day.fromMs) / span).coerceIn(0f, 1f) * size.width
        fun y(p: Int) = padY + plotH * (1f - p.coerceIn(0, 100) / 100f)
        listOf(0, 50, 100).forEach { p -> drawLine(look.grid, Offset(0f, y(p)), Offset(size.width, y(p)), 1.dp.toPx()) }
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        day.gaps.forEach { g ->
            drawRect(look.dim.copy(alpha = if (look.light) 0.08f else 0.11f), Offset(x(g.startMs), padY), Size((x(g.endMs) - x(g.startMs)).coerceAtLeast(2f), plotH))
            if (g.reason == GapReason.Reboot) drawLine(look.hazard.copy(alpha = 0.65f), Offset(x(g.startMs), padY), Offset(x(g.startMs), padY + plotH), 1.2.dp.toPx(), pathEffect = dash)
        }
        day.bands.forEach { b ->
            val w = (x(b.endMs) - x(b.startMs)).coerceAtLeast(3f)
            drawRect(look.ok.copy(alpha = if (b.inferred) 0.09f else 0.18f), Offset(x(b.startMs), padY), Size(w, plotH))
            drawLine(look.ok.copy(alpha = if (b.inferred) 0.45f else 0.85f), Offset(x(b.startMs), padY), Offset(x(b.startMs) + w, padY), 2.dp.toPx())
        }
        val stroke = 2.2.dp.toPx()
        day.runs.forEach { run ->
            run.points.zipWithNext { a, b ->
                drawLine(if (a.charging && b.charging) look.ok else look.pulse, Offset(x(a.atMs), y(a.levelPct)), Offset(x(b.atMs), y(b.levelPct)), stroke, cap = StrokeCap.Round)
            }
            val r = (if (run.points.size == 1) 3.2.dp else 2.2.dp).toPx()
            run.points.forEach { p -> drawCircle(if (p.charging) look.ok else look.pulse, r, Offset(x(p.atMs), y(p.levelPct))) }
        }
    }
}

/** Screen-off and overnight drain from Android's own screen events. */
@Composable
internal fun ScreenOffCard(insights: BatteryInsights?, screenAccess: Boolean, onOpenUsageAccess: () -> Unit) {
    val look = LocalLook.current
    HudCard {
        Text("SCREEN-OFF & OVERNIGHT DRAIN", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        Spacer(Modifier.height(6.dp))
        val so = insights?.screenOff
        if (!screenAccess || so == null) {
            Text("Unavailable: needs Usage Access", color = look.fg, fontSize = 14.sp, fontFamily = look.face)
            Text("Android's screen on/off events come from Usage Access (the same access the usage estimates use). No new permission.", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            Spacer(Modifier.height(8.dp))
            HudActionButton("Allow usage access", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenUsageAccess)
            return@HudCard
        }
        FactRow("Screen off (24 h)", BatteryDrain.span(so.totalOffMs) + if (so.measuredOffMs < so.totalOffMs) " · ${BatteryDrain.span(so.measuredOffMs)} measurable" else "")
        FactRow("Screen-off drain", BatteryWords.drain(so.combined))
        FactRow("Overnight", so.overnight?.let { o -> "${BatteryDrain.span(o.durationMs)} off · " + (o.why ?: BatteryWords.drain(o.result)) } ?: "no 3 h+ screen-off spell overnight")
        Spacer(Modifier.height(4.dp))
        Text(
            "Measured from the reading just before the screen went off to the one just after it came on (each within 10 min), so a little screen-on time at each end is included. Spells with charging or a restart are left out.",
            color = look.dim, fontSize = 11.sp, fontFamily = look.face,
        )
    }
}

/** One Fix Now item with its honest state. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixNowCard(item: FixItem, onOpen: () -> Unit, onMarkReviewed: () -> Unit, onDismiss: () -> Unit = {}) {
    val look = LocalLook.current
    val color = when (item.state) { FixState.Verified -> look.ok; FixState.Reviewed -> look.dim; FixState.Suggested -> look.pulse }
    HudCard(borderColor = color.copy(alpha = 0.4f)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            HudTag(item.state.label, color)
            Text(if (item.kind == FixKind.Readable) "Ultimate can check this" else "Only you can check this", color = look.dim, fontSize = 10.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(6.dp))
        Text(item.title, color = look.fg, fontSize = 15.sp, fontFamily = look.face)
        Text(item.detail, color = look.dim, fontSize = 12.sp, fontFamily = look.face)
        Text(item.evidence, color = look.fg.copy(alpha = 0.8f), fontSize = 11.sp, fontFamily = look.face)
        if (item.target is TuneTarget.AppBattery) Text(RESTRICT_WARNING, color = look.hazard, fontSize = 11.sp, fontFamily = look.face)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.state != FixState.Verified) HudActionButton("Open setting", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpen)
            if (item.canMarkReviewed) HudSecondaryButton("Mark reviewed", onClick = onMarkReviewed)
            HudSecondaryButton("Dismiss", onClick = onDismiss)
        }
        if (item.kind == FixKind.Readable && item.state == FixState.Suggested) Text("Re-measure after changing it; it is marked done only when Tune reads the new value.", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
    }
}

/** Long-term charging habits, kept apart from daily runtime. */
@Composable
internal fun ChargingHabitsCard(insights: BatteryInsights?) {
    val look = LocalLook.current
    val h = insights?.habits ?: return
    HudCard {
        Text("CHARGING HABITS · LONG-TERM HEALTH (7 DAYS)", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        Spacer(Modifier.height(6.dp))
        FactRow("Charges", "${h.sessions}" + if (h.inferred > 0) " (${h.inferred} with approximate times)" else "")
        FactRow("Overnight charges", "${h.overnight}")
        FactRow("Usually plugged in at", h.medianPlugInPct?.let { "$it%" } ?: "unavailable")
        FactRow("Usually unplugged at", h.medianUnplugPct?.let { "$it%" } ?: "unavailable")
        Spacer(Modifier.height(4.dp))
        h.advice.forEach { Text(it, color = look.fg.copy(alpha = 0.88f), fontSize = 12.sp, fontFamily = look.face) }
        Text("This is about battery wear over months, not today's runtime.", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
    }
}
