package app.ultimate.tune

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** 24 h (or 7 d) battery line with charging bands and gaps that stay gaps. */
@Composable
internal fun BatteryTimelineCard(insights: BatteryInsights?, onOpenBatteryUsage: () -> Unit) {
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
        BatteryChart(day, Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Battery level chart. ${BatteryWords.coverage(day)}" })
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (week) "7 days ago" else "24 h ago", color = look.dim, fontSize = 10.sp, fontFamily = look.face)
            Text("now", color = look.dim, fontSize = 10.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(6.dp))
        Text(BatteryWords.coverage(day), color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        Spacer(Modifier.height(8.dp))
        FactRow("Latest drain", BatteryWords.drain(insights.latest))
        FactRow("Last 24 h on battery", BatteryWords.drain(insights.last24h))
        Spacer(Modifier.height(4.dp))
        Text(
            "Green bands: charging (lighter = times worked out from readings). Blank stretches are gaps: Ultimate never wakes the phone to measure, so time in Doze has no readings and is not drawn as a line.",
            color = look.dim, fontSize = 11.sp, fontFamily = look.face,
        )
        Spacer(Modifier.height(8.dp))
        HudActionButton("Android battery usage", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenBatteryUsage)
    }
}

@Composable
private fun BatteryChart(day: BatteryDay, modifier: Modifier) {
    val look = LocalLook.current
    Canvas(modifier) {
        val span = (day.toMs - day.fromMs).coerceAtLeast(1L).toFloat()
        fun x(t: Long) = ((t - day.fromMs) / span).coerceIn(0f, 1f) * size.width
        fun y(p: Int) = size.height * (1f - p.coerceIn(0, 100) / 100f)
        // Level grid at 25/50/75 %.
        listOf(25, 50, 75).forEach { p -> drawLine(look.grid, Offset(0f, y(p)), Offset(size.width, y(p)), 1f) }
        day.bands.forEach { b ->
            drawRect(look.ok.copy(alpha = if (b.inferred) 0.10f else 0.20f), Offset(x(b.startMs), 0f), Size((x(b.endMs) - x(b.startMs)).coerceAtLeast(2f), size.height))
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        day.gaps.forEach { g ->
            drawLine(look.dim.copy(alpha = 0.5f), Offset(x(g.startMs), size.height - 1f), Offset(x(g.endMs), size.height - 1f), 2f, pathEffect = dash)
        }
        day.runs.forEach { run ->
            if (run.points.size == 1) {
                val p = run.points.first(); drawCircle(look.pulse, 3.dp.toPx(), Offset(x(p.atMs), y(p.levelPct)))
            } else {
                val path = Path()
                run.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.atMs), y(p.levelPct)) else path.lineTo(x(p.atMs), y(p.levelPct)) }
                drawPath(path, look.pulse, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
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
@Composable
internal fun FixNowCard(item: FixItem, onOpen: () -> Unit, onMarkReviewed: () -> Unit) {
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
        if (item.state != FixState.Verified) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionButton("Open setting", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpen)
                if (item.canMarkReviewed) HudSecondaryButton("Mark reviewed", onClick = onMarkReviewed)
            }
            if (item.kind == FixKind.Readable && item.state == FixState.Suggested) Text("Re-measure after changing it; it is marked done only when Tune reads the new value.", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        }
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
