package app.ultimate.alfie

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

/** His diary. A tap on a page shows what it was made from; you can rewrite it or throw it away. [at] is open to begin with. */
@Composable
internal fun DiaryPage(all: List<Page>, on: Boolean, busy: Boolean, note: String?, cost: String?, at: LocalDate?, today: LocalDate, onOn: (Boolean) -> Unit, onNow: () -> Unit, onSave: (Page) -> Unit, onDelete: (Page) -> Unit, onClear: () -> Unit, onExit: () -> Unit) {
    var open by remember { mutableStateOf(at) }; var editing by remember { mutableStateOf<LocalDate?>(null) }; var text by remember { mutableStateOf("") }; var asked by remember { mutableStateOf<LocalDate?>(null) }; var sure by remember { mutableStateOf(false) }; var find by remember { mutableStateOf("") }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant; val shown = remember(all, find) { Diary.find(all, find) }; val list = rememberLazyListState()
    LaunchedEffect(Unit) { val i = all.indexOfFirst { it.day == at }; if (i > 0) list.scrollToItem(i + 1) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Diary", style = MaterialTheme.typography.titleLarge) }
        if (all.size > 6 || find.isNotEmpty()) OutlinedTextField(find, { find = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(26.dp), placeholder = { Text("Find a day by what was in it") })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "on") { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onOn), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Text("Think about my day at night", fontWeight = FontWeight.Medium)
                    Text("On the charger, while you're not using the phone. It all stays here.", style = MaterialTheme.typography.bodySmall, color = dim) }; Switch(on, null) }
                if (on && all.none { it.day == today.minusDays(1) }) Button(onNow, enabled = !busy) { Text(if (busy) "Thinking\u2026" else "Write yesterday now") }
                (note ?: cost?.takeIf { on })?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = dim) }
            } }
            if (all.isEmpty() && on) item(key = "none") { Text("The first page comes after a night on the charger.", Modifier.padding(16.dp), color = dim) }
            else if (shown.isEmpty() && all.isNotEmpty()) item(key = "nothing") { Text("Nothing like that.", Modifier.padding(16.dp), color = dim) }
            items(shown, key = { it.day.toString() }) { p -> val wide = open == p.day
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClickLabel = if (wide) "Close" else "What is this from?") { open = if (wide) null else p.day }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (p.day == today.minusDays(1)) "Yesterday" else p.day.format(DAY), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    if (editing == p.day) { OutlinedTextField(text, { text = it.take(2_000) }, Modifier.fillMaxWidth()); Row { Button({ onSave(p.copy(words = text.trim(), mine = true)); editing = null }, enabled = text.isNotBlank()) { Text("Save") }; TextButton({ editing = null }) { Text("Cancel") } } }
                    else {
                        Text(Diary.text(p)); p.say?.let { Text(it.text, fontWeight = FontWeight.Medium) }
                        if (wide) { if (p.words.isNotBlank()) { Text(if (p.mine) "In your words. The records say:" else "What this is from:", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = dim); p.facts.forEach { Text(it.text.replaceFirstChar { x -> x.uppercase() }, style = MaterialTheme.typography.bodySmall, color = dim) } }
                            Row { TextButton({ text = Diary.text(p); editing = p.day }) { Text("Rewrite") }; TextButton({ if (asked == p.day) { onDelete(p); asked = null } else asked = p.day }) { Text(if (asked == p.day) "Tap again to throw it away" else "Throw away", color = MaterialTheme.colorScheme.error) } } }
                    }
                } }
            if (all.isNotEmpty() && find.isBlank()) item(key = "end") { TextButton({ if (sure) { onClear(); sure = false } else sure = true }) { Text(if (sure) "Tap again to throw away all ${all.size}" else "Throw them all away", color = MaterialTheme.colorScheme.error) } }
        }
    }
}
