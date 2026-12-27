package app.ultimate.alfie

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHORT = DateTimeFormatter.ofPattern("MMMM d", Locale.US)
private val DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

/** His diary. A tap on a page shows what it was made from; you can rewrite it or throw it away. [at] is open to begin with. */
@Composable
internal fun DiaryPage(all: List<Page>, on: Boolean, busy: Boolean, note: String?, cost: String?, at: String?, today: LocalDate, weeks: List<Week>, wondered: LocalDate?, photos: suspend (LocalDate) -> List<ImageBitmap>, onOn: (Boolean) -> Unit, onNow: () -> Unit, onSave: (Page) -> Unit, onDelete: (Page) -> Unit, onDropWeek: (Week) -> Unit, onClear: () -> Unit, onExit: () -> Unit) {
    val there = remember { at?.removePrefix("week:")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }; val toWeek = at?.startsWith("week:") == true
    var open by remember { mutableStateOf(there.takeIf { !toWeek }) }; var wideWeek by remember { mutableStateOf<LocalDate?>(null) }; var editing by remember { mutableStateOf<LocalDate?>(null) }; var text by remember { mutableStateOf("") }; var asked by remember { mutableStateOf<LocalDate?>(null) }; var sure by remember { mutableStateOf(false) }; var find by remember { mutableStateOf("") }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant; val shown = remember(all, find) { Diary.find(all, find) }; val list = rememberLazyListState()
    // A week comes right above its last day, so what is newest is on top.
    val words = find.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
    val rows: List<Any> = remember(shown, weeks, find) { (shown + weeks.filter { w -> val t = (w.words + "\n" + w.facts.joinToString("\n") { it.text }).lowercase(Locale.ROOT); words.all { it in t } }).sortedWith(compareByDescending<Any> { if (it is Week) it.end else (it as Page).day }.thenBy { it is Page }) }
    LaunchedEffect(Unit) { val i = rows.indexOfFirst { if (it is Week) toWeek && it.end == there else !toWeek && (it as Page).day == there }; if (i > 0) list.scrollToItem(i + 1) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Diary", style = MaterialTheme.typography.titleLarge) }
        if (all.size > 6 || find.isNotEmpty()) OutlinedTextField(find, { find = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(26.dp), placeholder = { Text("Find a day by what was in it") })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "on") { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onOn), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Text("Think about my day at night", fontWeight = FontWeight.Medium)
                    Text("On the charger, while you're not using the phone. It all stays here.", style = MaterialTheme.typography.bodySmall, color = dim) }; Switch(on, null) }
                val yesterday = all.any { it.day == today.minusDays(1) }
                if (on && (!yesterday || weeks.none { it.end == Weeks.end(today) })) Button(onNow, enabled = !busy) { Text(if (busy) "Thinking\u2026" else if (yesterday) "Tell me about last week" else "Write yesterday now") }
                (note ?: cost?.takeIf { on })?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = dim) }
            } }
            if (all.isEmpty() && weeks.isEmpty() && on) item(key = "none") { Text("The first page comes after a night on the charger.", Modifier.padding(16.dp), color = dim) }
            else if (rows.isEmpty() && find.isNotBlank()) item(key = "nothing") { Text("Nothing like that.", Modifier.padding(16.dp), color = dim) }
            items(rows, key = { if (it is Week) "week:${it.end}" else (it as Page).day.toString() }) { r ->
                if (r is Week) { WeekCard(r, wideWeek == r.end, photos, { wideWeek = if (wideWeek == r.end) null else r.end }) { onDropWeek(r) }; return@items }
                val p = r as Page; val wide = open == p.day
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClickLabel = if (wide) "Close" else "What is this from?") { open = if (wide) null else p.day }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (p.day == today.minusDays(1)) "Yesterday" else p.day.format(DAY), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    if (editing == p.day) { OutlinedTextField(text, { text = it.take(2_000) }, Modifier.fillMaxWidth()); Row { Button({ onSave(p.copy(words = text.trim(), mine = true)); editing = null }, enabled = text.isNotBlank()) { Text("Save") }; TextButton({ editing = null }) { Text("Cancel") } } }
                    else {
                        Text(Diary.text(p)); p.say?.let { Text(it.text, fontWeight = FontWeight.Medium) }
                        if (p.why.isNotBlank()) Text("You said: ${p.why}") else Wonder.again(p, all)?.let { Text("Last time, on ${it.day.format(DAY)}, you said: ${it.why}", color = dim) }
                        if (Wonder.asks(p, all, wondered)) Why { onSave(p.copy(why = it)) }
                        if (wide) { if (p.words.isNotBlank()) { Text(if (p.mine) "In your words. The records say:" else "What this is from:", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = dim); p.facts.forEach { Text(it.text.replaceFirstChar { x -> x.uppercase() }, style = MaterialTheme.typography.bodySmall, color = dim) } }
                            Row { TextButton({ text = Diary.text(p); editing = p.day }) { Text("Rewrite") }; if (p.why.isNotBlank()) TextButton({ onSave(p.copy(why = "")) }) { Text("Forget what I said") }; TextButton({ if (asked == p.day) { onDelete(p); asked = null } else asked = p.day }) { Text(if (asked == p.day) "Tap again to throw it away" else "Throw away", color = MaterialTheme.colorScheme.error) } } }
                    }
                } }
            if (all.size + weeks.size > 0 && find.isBlank()) item(key = "end") { TextButton({ if (sure) { onClear(); sure = false } else sure = true }) { Text(if (sure) "Tap again to throw away all ${all.size + weeks.size}" else "Throw them all away", color = MaterialTheme.colorScheme.error) } }
        }
    }
}

/** What was behind it, in your own words. */
@Composable
private fun Why(onSave: (String) -> Unit) {
    var t by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(t, { t = it.take(160) }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(26.dp), placeholder = { Text("Do you know why?") }); TextButton({ onSave(t.trim()) }, enabled = t.isNotBlank()) { Text("Save") } }
}

/** The story of a week, with your own photos of it. They are looked up each time and never copied. */
@Composable
private fun WeekCard(w: Week, wide: Boolean, photos: suspend (LocalDate) -> List<ImageBitmap>, onTap: () -> Unit, onDrop: () -> Unit) {
    var pics by remember(w.end) { mutableStateOf<List<ImageBitmap>>(emptyList()) }; LaunchedEffect(w.end) { pics = photos(w.end) }; var sure by remember(w.end) { mutableStateOf(false) }; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.secondaryContainer).clickable(onClickLabel = if (wide) "Close" else "What is this from?", onClick = onTap).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("The week of ${Weeks.days(w.end).start.format(SHORT)}", style = MaterialTheme.typography.titleMedium)
        pics.chunked(3).forEach { l -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { l.forEach { Image(it, null, Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }; repeat(3 - l.size) { Spacer(Modifier.weight(1f)) } } }
        Text(w.words.ifBlank { w.facts.joinToString("\n") { it.text } })
        if (wide) { if (w.words.isNotBlank()) { Text("What this is from:", style = MaterialTheme.typography.labelMedium, color = dim); w.facts.forEach { Text(it.text, style = MaterialTheme.typography.bodySmall, color = dim) } }
            TextButton({ if (sure) onDrop() else sure = true }) { Text(if (sure) "Tap again to throw it away" else "Throw away", color = MaterialTheme.colorScheme.error) } }
    }
}
