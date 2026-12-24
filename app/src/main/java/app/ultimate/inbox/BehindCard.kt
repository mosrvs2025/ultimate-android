package app.ultimate.inbox

import app.ultimate.core.glassFill
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ultimate.core.GooeyProgress

/** Who and what an app's number is made of. Tap one to see what it last said; [onRead] shows every one of them in the history. */
@Composable
internal fun BehindRows(b: Behind, now: Long, onRead: (Bunch) -> Unit) {
    var open by remember(b) { mutableStateOf<String?>(null) }; var all by remember(b) { mutableStateOf(false) }
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().animateContentSize(spring(0.8f, Spring.StiffnessMediumLow)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        b.bunches.take(if (all) 30 else 5).forEach { x ->
            val id = "${x.person}:${x.name}"; val wide = open == id
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (wide) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surface.copy(alpha = 0f)).clickable { open = if (wide) null else id }.padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).glassFill(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                        if (x.person) Text(x.name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        else Icon(Icons.Rounded.Notifications, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row { Text(x.name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = if (wide) 3 else 1, overflow = TextOverflow.Ellipsis); Text("${x.count}", Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold) }
                        GooeyProgress({ x.count / b.count.toFloat() }, Modifier.fillMaxWidth().padding(vertical = 4.dp).height(5.dp), color = MaterialTheme.colorScheme.secondary, live = false)
                        val said = x.latest.firstOrNull()?.text?.lineSequence()?.lastOrNull { it.isNotBlank() }.orEmpty()
                        if (!wide && said.isNotEmpty()) Text(said, style = MaterialTheme.typography.bodySmall, color = faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (wide) Column(Modifier.padding(start = 48.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (x.writers.isNotEmpty()) Text("Writing most: " + x.writers.joinToString { "${it.first} (${it.second})" }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    x.latest.forEach { r ->
                        Column { Text(r.text.ifBlank { r.title }, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis); Text(News.ago(r.at, now).let { if (it == "now") it else "$it ago" }, style = MaterialTheme.typography.labelSmall, color = faint) }
                    }
                    if (x.opened > 0) Text("You opened ${x.opened}", style = MaterialTheme.typography.labelSmall, color = faint)
                    TextButton({ onRead(x) }) { Text("Read them all") }
                }
            }
        }
        if (!all && b.bunches.size > 5) TextButton({ all = true }) { Text("Show ${b.bunches.size - 5} more") }
        val rest = listOfNotNull(
            b.singles.takeIf { it > 0 }?.let { if (b.bunches.isEmpty()) "All $it are different: no person or notice repeats." else if (it == 1) "1 more came only once." else "$it more came only once each." },
            b.peak?.let { "Most arrive around ${NotifyMath.clock(it)}." }, b.night.takeIf { it > 0 }?.let { "$it came between midnight and 6am." })
        if (rest.isNotEmpty()) Text(rest.joinToString(" "), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = faint)
    }
}
