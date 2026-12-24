package app.ultimate.orb

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.AppIcon
import app.ultimate.inbox.News
import app.ultimate.inbox.NewsGroup
import app.ultimate.inbox.Waiting

private val Fg = Color(0xFFF3F6FB); private val Dim = Color(0xFFA9B4C4); private val New = Color(0xFFE5484D)

/** What the number on the helper stands for: everything waiting in the shade, by app. A single one opens; several unfold first. */
@Composable
internal fun NewsCard(shown: Boolean, groups: List<NewsGroup>, look: BuddyLook, now: Long, onOpen: (Waiting) -> Unit, onHistory: () -> Unit, onApp: (NewsGroup) -> Unit = {}, onClose: () -> Unit) {
    val t by animateFloatAsState(if (shown) 1f else 0f, spring(0.72f, Spring.StiffnessMediumLow), label = "news")
    // The one that is unfolded.
    var open by remember { mutableStateOf<String?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f * t.coerceIn(0f, 1f))).clickable(remember { MutableInteractionSource() }, null, onClick = onClose).safeDrawingPadding().padding(12.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = maxHeight * 0.8f).graphicsLayer { alpha = t.coerceIn(0f, 1f); scaleX = 0.86f + 0.14f * t; scaleY = 0.86f + 0.14f * t }
            .clip(RoundedCornerShape(30.dp)).background(Color(0xF7101620)).clickable(remember { MutableInteractionSource() }, null) {}.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (look != BuddyLook.Plain) { BuddyFace(look, if (groups.any { it.fresh > 0 }) Mood.Curious else Mood.Happy, Modifier.size(52.dp)); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) { Text(News.headline(groups), color = Fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold); Text("Waiting in your notifications. Tap one to open it.", color = Dim, fontSize = 13.sp) }
            }
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it.pkg }) { g ->
                    val wide = open == g.pkg
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = if (g.fresh > 0) 0.10f else 0.05f)).animateContentSize(spring(0.8f, Spring.StiffnessMediumLow))) {
                        Line(g.items[0], g.app + if (g.items.size > 1) " · ${g.items.size}" else "", g.fresh, now, icon = true, wide = wide) { if (g.items.size == 1) onOpen(g.items[0]) else open = if (wide) null else g.pkg }
                        if (wide) g.items.forEach { w -> Line(w, w.title.ifBlank { g.app }, 0, now, icon = false) { onOpen(w) } }
                        if (wide) Text("Everything ${g.app} has been sending  ›", color = Color(0xFFB9AEFF), fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.fillMaxWidth().clickable { onApp(g) }.padding(start = 60.dp, end = 12.dp, top = 14.dp, bottom = 16.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("See history", Modifier.weight(1f), false, onHistory); Pill("Got it", Modifier.weight(1f), true, onClose) }
        }
    }
}

@Composable private fun Line(w: Waiting, name: String, fresh: Int, now: Long, icon: Boolean, wide: Boolean = false, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(36.dp)) { if (icon) AppIcon(w.pkg, size = 36.dp) }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(name, color = if (icon && !wide) Dim else Fg, fontSize = if (wide) 15.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Unfolded, the messages are right below.
        if (!wide) Text(if (icon) listOf(w.title, w.text).filter { it.isNotBlank() }.joinToString(": ") else w.text, color = if (icon) Fg else Dim, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (fresh > 0) Text("$fresh", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(New).padding(horizontal = 8.dp, vertical = 3.dp))
    else Text(News.ago(w.at, now), color = Dim, fontSize = 12.sp)
}

@Composable private fun Pill(t: String, m: Modifier, strong: Boolean, onClick: () -> Unit) = Box(m.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(if (strong) Color(0xFF5B4BD6) else Color.White.copy(alpha = 0.10f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Text(t, color = Fg, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
