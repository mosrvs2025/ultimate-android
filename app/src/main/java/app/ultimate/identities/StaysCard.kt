package app.ultimate.identities

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.GooeySwitch
import app.ultimate.launcher.LocalLook
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date

/** How long you've been here, when you usually leave, and the day so far. Asks first: it keeps nothing until you say yes. */
@Composable
internal fun StaysCard(stays: List<Stay>?, places: List<LearnedPlace>, details: Map<String, Blueprint>, here: String?, now: Long, onKeep: (Boolean) -> Unit, onForget: (() -> Unit)?, leave: Boolean = false, onLeave: ((Boolean) -> Unit)? = null) {
    val look = LocalLook.current; val c = LocalContext.current; val z = ZoneId.systemDefault(); val f = android.text.format.DateFormat.getTimeFormat(c); val clock = { t: Long -> f.format(Date(t)) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.06f)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (stays == null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Remember when I come and go?", color = look.fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text("Then this page shows how long you've been here, when you usually leave, and your day. Kept on this phone for 90 days.", color = look.dim, fontSize = 14.sp, lineHeight = 19.sp, fontFamily = look.face)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tap("Yes, remember", true) { onKeep(true) }; if (onForget != null) Tap("Delete what's kept", onClick = onForget) }
            return@Column
        }
        fun place(id: String) = places.firstOrNull { it.id == id }
        fun title(id: String) = place(id)?.let { PlaceWords.title(it, details[id]) } ?: "A place"
        Stays.here(stays, here)?.let { s ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(StaysWords.long(now - s.from), color = look.fg, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text(StaysWords.since(s, now, z, clock), color = look.dim, fontSize = 14.sp, fontFamily = look.face)
                StaysWords.more(stays, s, now, z, clock) { id -> place(id)?.takeIf { !PlaceWords.unnamed(it) }?.label }.forEach { Text(it, Modifier.padding(top = 3.dp), color = look.fg, fontSize = 15.sp, lineHeight = 20.sp, fontFamily = look.face) }
            }
        }
        if (onLeave != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Tell me when it's about time to go", color = look.fg, fontSize = 15.sp, fontFamily = look.face)
                Text("About ten minutes before you usually leave, on your phone and watch. It needs to have seen you leave four times at about the same time.", color = look.dim, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = look.face)
            }
            GooeySwitch(leave, onLeave)
        }
        // ── One day at a time ──
        var back by rememberSaveable { mutableIntStateOf(0) }; val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate(); val day = today.minusDays(back.toLong())
        val far = stays.firstOrNull()?.let { ChronoUnit.DAYS.between(Instant.ofEpochMilli(it.from).atZone(z).toLocalDate(), today).toInt() } ?: 0
        val l = Stays.day(stays, day, z); val names = stays.groupBy { it.place }.entries.sortedByDescending { e -> e.value.sumOf { it.ms } }.map { it.key }
        val inks = listOf(look.pulse, Color(0xFFFFB454), Color(0xFF9D8CFF), Color(0xFF57E08A), Color(0xFFFF7FB0), Color(0xFF6FC3FF)); fun ink(p: String) = inks[names.indexOf(p).coerceAtLeast(0) % inks.size]
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when (back) { 0 -> "Today"; 1 -> "Yesterday"; else -> day.format(DateTimeFormatter.ofPattern("EEEE, MMM d")) }, Modifier.weight(1f), color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            if (far > 0) { IconButton({ back++ }, enabled = back < far) { Icon(Icons.Rounded.ChevronLeft, "The day before", tint = look.fg.copy(alpha = if (back < far) 1f else 0.25f)) }
                IconButton({ back-- }, enabled = back > 0) { Icon(Icons.Rounded.ChevronRight, "The day after", tint = look.fg.copy(alpha = if (back > 0) 1f else 0.25f)) } }
        }
        if (l.isEmpty()) Text(if (back == 0) "Nothing yet. It fills in while you go about your day." else "Nothing kept from this day.", color = look.dim, fontSize = 14.sp, fontFamily = look.face)
        else {
            val a = day.atStartOfDay(z).toInstant().toEpochMilli(); val b = day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
            Box(Modifier.fillMaxWidth().height(18.dp).semantics { contentDescription = "The day from midnight to midnight" }.drawBehind {
                val r = CornerRadius(size.height / 2); drawRoundRect(look.fg.copy(alpha = 0.10f), cornerRadius = r)
                l.forEach { s -> val x = size.width * (s.from - a) / (b - a); val w = (size.width * (s.to - s.from) / (b - a)).coerceAtLeast(4.dp.toPx()); drawRoundRect(ink(s.place), Offset(x.coerceAtMost(size.width - w), 0f), Size(w, size.height), CornerRadius(minOf(w, size.height) / 2)) } })
            l.takeLast(12).forEach { s -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).background(ink(s.place), CircleShape))
                Column(Modifier.weight(1f)) { Text(title(s.place), color = look.fg, fontSize = 15.sp, fontFamily = look.face); Text(if (s.open && back == 0) "since ${clock(s.from)}" else "${clock(s.from)} \u2013 ${clock(s.to)}", color = look.dim, fontSize = 13.sp, fontFamily = look.face) }
                Text(StaysWords.long(if (s.open && back == 0) now - s.from else s.ms), color = look.dim, fontSize = 14.sp, fontFamily = look.face) } }
        }
        Text("Stop remembering", Modifier.clip(RoundedCornerShape(50)).clickable { onKeep(false) }.padding(vertical = 10.dp), color = look.pulse, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
    }
}
