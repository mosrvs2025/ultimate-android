package app.ultimate.timeline

import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.glassFill
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.drive.RoadStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 4:05, or 1:12:30. */
private fun length(ms: Long) = android.text.format.DateUtils.formatElapsedTime(ms / 1000)

private fun Moment.play() = PlaybackMemory.Play(title,detail,app,at,end)

@Composable
internal fun PlaybackHistory(host: UltimateApp, target: Moment, records: List<Moment>, demo: Boolean, embedded: Boolean,
                            close: () -> Unit, inspect: (Long) -> Unit) {
    BackHandler(onBack = close)
    var entries by remember(target) { mutableStateOf<List<PlaybackMemory.Entry>?>(null) }
    var hasTrips by remember(target) { mutableStateOf(false) }
    LaunchedEffect(target,records) {
        val trips = withContext(Dispatchers.IO) {
            if (demo || host.youLock.locked) emptyList() else runCatching {
                RoadStore.trips(host).map { PlaybackMemory.Window(it.startMs,it.endMs) }
            }.getOrDefault(emptyList())
        }
        hasTrips = trips.isNotEmpty()
        entries = withContext(Dispatchers.Default) {
            PlaybackMemory.recall(target.play(),records.filter { it.source == Source.Watched }.map { it.play() },
                trips,records.distinctBy { it.uid }.map { it.at to it.source })
        }
    }
    val stamp = remember { SimpleDateFormat("EEE, MMM d · h:mm a",Locale.getDefault()) }
    // Its own background: opened by itself there is none behind it.
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) { Column(Modifier.fillMaxSize().then(if (embedded) Modifier else Modifier.statusBarsPadding().navigationBarsPadding()).padding(horizontal=16.dp)) {
        TextButton(close) { Text("‹  Back to Days") }
        val rows = entries
        if (rows == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=24.dp)) {
            item {
                Surface(shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("CONTINUITY  /  PLAYBACK",style=MaterialTheme.typography.labelMedium)
                        Text(target.title.ifBlank { "Untitled playback" },style=MaterialTheme.typography.headlineSmall)
                        Text("${rows.size} saved" + if (hasTrips) " · ${rows.count { it.drivingMs > 0 }} overlapping drives" else "")
                        Text("First in history · " + stamp.format(Date(rows.last().play.start)))
                    }
                }
            }
            item {
                Text("Matches the same title, details and app in loaded history. Entries may be split or incomplete. Drive overlap only compares timestamps.",style=MaterialTheme.typography.bodySmall)
                if (!hasTrips) Text("Drive history unavailable",color=MaterialTheme.colorScheme.primary)
            }
            items(rows) { row ->
                val p = row.play
                val duration = p.end-p.start
                Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        if (p == target.play()) Text("Selected playback",color=MaterialTheme.colorScheme.primary)
                        Text(stamp.format(Date(p.start)),fontWeight=FontWeight.Bold)
                        if (duration <= 0) Text("Duration and overlap unavailable")
                        else if (hasTrips) {
                            val fraction = row.drivingMs.toFloat()/duration
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small).glassFill(MaterialTheme.colorScheme.surfaceVariant)) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f,1f)).background(MaterialTheme.colorScheme.primary))
                            }
                            Text(if (row.drivingMs == 0L) "No matching drive" else
                                "${length(row.drivingMs)} of ${length(duration)} overlapped a drive")
                        }
                        Text("Within 5 minutes of the start",style=MaterialTheme.typography.labelLarge)
                        Text(row.nearby.entries.joinToString("  ·  ") { "${it.value} ${it.key.label}" }
                            .ifBlank { "No other sources recorded nearby" })
                        OutlinedButton({ inspect(p.start) },Modifier.fillMaxWidth()) { Text("Explore this hour") }
                    }
                }
            }
        }
    } }
}
