package app.ultimate.alfie

import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.Switch
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId

/** Your chats with him: tap one to read it and carry on where you were. */
@Composable
internal fun ChatHistory(all: List<Chat>, saves: Boolean, onOpen: (Chat) -> Unit, onNew: () -> Unit, onStar: (Chat) -> Unit, onDelete: (Chat) -> Unit, onClear: () -> Unit, onSaves: (Boolean) -> Unit, onExit: () -> Unit) {
    var find by remember { mutableStateOf("") }; var asked by remember { mutableStateOf<Long?>(null) }; var sure by remember { mutableStateOf(false) }; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val shelves = remember(all) { Chats.shelves(all, LocalDate.now(), ZoneId.systemDefault()) }; val hits = remember(all, find) { Chats.find(all, find) }
    val close = near("chats", remember(all) { all.map { x -> x.id to x.lines.filter { it.mine }.joinToString("\n") { it.text } } }, find); val also = close.ids.mapNotNull { id -> all.firstOrNull { it.id == id } }.filter { x -> hits.none { it.chat.id == x.id } }
    @Composable fun One(chat: Chat, line: String) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "Open this chat") { onOpen(chat) }.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(chat.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(line, style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(DateUtils.getRelativeTimeSpanString(chat.last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(), style = MaterialTheme.typography.labelSmall, color = dim)
        }
        if (asked == chat.id) TextButton({ onDelete(chat); asked = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        else { IconButton({ onStar(chat) }) { Icon(if (chat.star) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (chat.star) "Remove the star" else "Star, so it is always kept", tint = if (chat.star) MaterialTheme.colorScheme.primary else dim) }; IconButton({ asked = chat.id }) { Icon(Icons.Rounded.Delete, "Delete this chat", tint = dim) } }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Your chats", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            FilledTonalButton(onNew, contentPadding = PaddingValues(horizontal = 14.dp)) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text("New chat", Modifier.padding(start = 6.dp)) }
        }
        if (all.size > 3 || find.isNotEmpty()) OutlinedTextField(find, { find = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(26.dp), placeholder = { Text("Find something you talked about") })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (all.isEmpty()) item { Text(if (saves) "Nothing here yet. What you talk about shows up here by itself." else "Your chats aren't being saved.", Modifier.padding(vertical = 24.dp), color = dim) }
            if (find.isBlank()) shelves.forEach { (name, l) -> item(key = name) { Text(name, Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(l, key = { it.id }) { x -> One(x, x.lines.lastOrNull { !it.mine }?.text.orEmpty()) } }
            else { if (hits.isEmpty() && also.isEmpty() && close.busy == null) item { Text("Nothing like that.", color = dim) }; items(hits, key = { it.chat.id }) { h -> One(h.chat, h.line.text) }
                close.busy?.let { b -> item(key = "busy") { Text(b, style = MaterialTheme.typography.bodySmall, color = dim) } }
                if (also.isNotEmpty()) { item(key = "near") { Text("Close in meaning", Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }; items(also, key = { "n${it.id}" }) { x -> One(x, x.lines.lastOrNull { !it.mine }?.text.orEmpty()) } }
                if (close.offer) item(key = "offer") { Column(Modifier.padding(top = 8.dp)) { Text("I can find it by what it means, not only by the exact words. One download of 165 MB, and it stays on this phone.", color = dim); close.wrong?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row { TextButton({ close.get(false) }) { Text("Get it on Wi-Fi") }; TextButton({ close.get(true) }) { Text("Use mobile data too") } } } } }
            item(key = "end") { Column(Modifier.padding(top = 16.dp)) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(saves, role = Role.Switch) { onSaves(it) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Save my chats"); Text("Only on this phone. Never in a backup, and not while it's locked.", style = MaterialTheme.typography.bodySmall, color = dim) }; Switch(saves, null) }
                if (all.isNotEmpty()) TextButton({ if (sure) { onClear(); sure = false } else sure = true }) { Text(if (sure) "Tap again to delete all ${all.size}, starred too" else "Delete them all", color = MaterialTheme.colorScheme.error) }
            } }
        }
    }
}
