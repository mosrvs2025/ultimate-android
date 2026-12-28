package app.ultimate.studio

import app.ultimate.core.alive.Button
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.IconButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.GooeyProgress
import app.ultimate.core.relativeTime

/** Where Studio opens: one big way to start, and the films already begun, newest first. */
@Composable
internal fun StudioHome(manager: StudioManager, busy: Boolean, onExit: () -> Unit, onNew: () -> Unit, onOpen: (StudioProject) -> Unit) {
    val saved by manager.projects.collectAsStateWithLifecycle()
    val loading by manager.loading.collectAsStateWithLifecycle()
    val error by manager.error.collectAsStateWithLifecycle()
    val films = saved.filter { it.clips.isNotEmpty() }
    var deleting by remember { mutableStateOf<StudioProject?>(null) }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Delete \"${p.name}\"?") },
            text = { Text("The edit goes and can't be brought back. The videos and photos you used, and any video you exported, stay where they are.") },
            confirmButton = { TextButton({ manager.delete(p); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Keep") } },
        )
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onExit) { Icon(Icons.Rounded.Close, "Close Studio") }
                Text("Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (loading) GooeyProgress(Modifier.fillMaxWidth().height(2.dp))
            LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Button(onNew, Modifier.fillMaxWidth().height(if (films.isEmpty()) 160.dp else 104.dp), enabled = !busy, shape = RoundedCornerShape(24.dp)) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(32.dp)); Spacer(Modifier.width(12.dp))
                        Column { Text("New video", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("Pick videos and photos", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
                if (films.isNotEmpty()) item { Text("Keep going", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(films, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = !busy) { onOpen(p) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val c = p.clips.first()
                        Box(Modifier.clip(RoundedCornerShape(12.dp))) { FrameTile(c.uri, c.startMs, c, 72.dp) }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${clock(p.durationMs)} · ${p.clips.size} clip${if (p.clips.size == 1) "" else "s"} · ${relativeTime(p.updatedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ deleting = p }, enabled = !busy) { Icon(Icons.Rounded.DeleteOutline, "Delete ${p.name}") }
                    }
                }
            }
        }
    }
}
