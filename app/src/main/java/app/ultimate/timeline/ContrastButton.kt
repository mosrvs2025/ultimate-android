package app.ultimate.timeline

import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.FilterChip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

private fun number(n: Double) = if (n % 1.0 == 0.0) n.toInt().toString() else n.toString()

@Composable
internal fun ContrastButton(records: List<Moment>, day: Long, now: Long, filter: Source?,
                            inspect: (Source, Int?) -> Unit) {
    var show by remember(day) { mutableStateOf(false) }
    OutlinedButton({ show = true },Modifier.fillMaxWidth()) { Text("Continuity  ·  What changed?") }
    if (!show) return
    val zone = remember { TimeZone.getDefault() }
    val today = TimelineMath.dayOf(now,zone)
    val cutoff = if (day == today) Math.floorMod(now + zone.getOffset(now),86400000L).toInt()/60000 else 1440
    val date = remember { SimpleDateFormat("EEE, MMM d",Locale.getDefault()).apply { timeZone = zone } }
    fun label(d: Long) = date.format(Date(TimelineMath.startOf(d,zone)))
    // The way this phone shows the time.
    val context = androidx.compose.ui.platform.LocalContext.current
    val time = remember { (android.text.format.DateFormat.getTimeFormat(context).clone() as java.text.DateFormat).apply { timeZone = TimeZone.getTimeZone("UTC") } }
    fun clock(minute: Int) = time.format(Date(minute * 60_000L))
    var excluded by remember { mutableStateOf(emptySet<Long>()) }
    var points by remember(records, filter) { mutableStateOf<List<DayContrast.Point>?>(null) }
    LaunchedEffect(records, filter) {
        points = withContext(Dispatchers.Default) {
            records.asSequence().filter { filter == null || it.source == filter }
                .distinctBy { TimelineMath.dayOf(it.at,zone) to it.uid }
                .map { DayContrast.Point(it.source,TimelineMath.dayOf(it.at,zone),
                    Math.floorMod(it.at+zone.getOffset(it.at),86400000L).toInt()/60000) }.toList()
        }
    }
    val results = remember(points, excluded) { DayContrast.compare(points.orEmpty(),day,cutoff,excluded) }
    Dialog({ show = false }) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("What changed?", style = MaterialTheme.typography.headlineSmall)
                Text(label(day) + " · " + (if (day == today) "before " + clock(cutoff) else "full day"),
                    color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.height(2.dp))
                    Text("Comparing retained records with the previous four matching weekdays, through the same clock time. Missing sources are skipped. Partial histories can skew results.",
                        style = MaterialTheme.typography.bodySmall)
                    if (points == null) Text("Comparing…")
                    else if (results.isEmpty()) Text("Need records from the same source on this day and at least three comparison days. Try another day or clear the source filter.")
                    results.forEach { result ->
                        val tint = result.source.tint()
                        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(tint.copy(alpha=.10f))
                            .padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Text(result.source.label, fontWeight=FontWeight.Bold)
                            Text("${result.selected.count} vs ${number(result.median)}",style=MaterialTheme.typography.headlineMedium)
                            Text("Selected day vs median of ${result.prior.size} days",style=MaterialTheme.typography.bodySmall)
                            Text(when {
                                result.delta == 0.0 -> "Matches the median"
                                result.outside && result.delta > 0 -> "More than every comparison day"
                                result.outside -> "Fewer than every comparison day"
                                else -> "Within the observed range"
                            })
                            val rows = listOf(result.selected) + result.prior
                            val max = rows.maxOf { it.count }.toFloat()
                            rows.forEach { row ->
                                Row {
                                    Text(label(row.day),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                                    Text(row.count.toString(),style=MaterialTheme.typography.labelMedium)
                                }
                                Box(Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small)
                                    .background(tint.copy(alpha=.12f))) {
                                    Box(Modifier.fillMaxWidth(row.count/max).fillMaxHeight()
                                        .background(tint.copy(alpha=if (row.day == day) 1f else .5f)))
                                }
                            }
                            result.peak?.let { h ->
                                val diff = result.hourly[h]
                                Text("Largest hourly shift · ${clock(h*60)}–${clock(minOf(cutoff,(h+1)*60))}\n" +
                                    number(kotlin.math.abs(diff)) + (if (diff > 0) " above" else " below") + " that hour’s median")
                                if (result.selected.hours[h] > 0) TextButton({
                                    show=false
                                    inspect(result.source,h)
                                }) { Text("See this hour") }
                            }
                            TextButton({ show=false; inspect(result.source,null) }) { Text("See day’s records") }
                        }
                    }
                    Text("Was one day unusual?",fontWeight=FontWeight.Bold)
                    Text("Exclude it to recalculate all comparisons. Changes reset when you close this view.",style=MaterialTheme.typography.bodySmall)
                    (1..4).forEach { week ->
                        val d = day - week*7L
                        FilterChip(d in excluded, {
                            excluded = if (d in excluded) excluded - d else excluded + d
                        }, { Text((if (d in excluded) "Restore " else "Exclude ") + label(d)) })
                    }
                }
                TextButton({ show=false },Modifier.fillMaxWidth()) { Text("Done") }
            }
        }
    }
}
