package app.ultimate.schedule

import app.ultimate.core.orSay
import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import app.ultimate.core.alive.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Your day from the phone's calendar, and the place the calendar permission is asked for (only when you tap). */
class ScheduleTool : Tool {
    override val id = "schedule"
    override val title = "Schedule"
    override val tagline = "Your work hours and what's next today, from your phone's calendar"
    override val icon = Icons.Rounded.CalendarMonth
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Today and tomorrow")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = ScheduleScreen(onExit)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleScreen(onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val ctx = LocalContext.current
    val zone = ZoneId.systemDefault()
    val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
    var allowed by remember { mutableStateOf(ScheduleReader.allowed(ctx)) }
    var asked by remember { mutableIntStateOf(0) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; denied = !ok; asked++ }
    var events by remember { mutableStateOf<List<CalEvent>>(emptyList()) }
    var calendars by remember { mutableStateOf<List<CalInfo>>(emptyList()) }
    var rule by remember { mutableStateOf(ScheduleSettings.rule(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(allowed, asked) {
        allowed = ScheduleReader.allowed(ctx)
        while (allowed) {
            now = System.currentTimeMillis()
            events = withContext(Dispatchers.IO) { ScheduleReader.events(ctx, now, zone).orEmpty() }
            calendars = withContext(Dispatchers.IO) { ScheduleReader.calendars(ctx) }
            delay(60_000)
        }
    }
    fun save(r: WorkRule) { rule = r; ScheduleSettings.setRule(ctx, r) }

    Scaffold(topBar = { TopAppBar(title = { Text("Schedule") }, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!allowed) {
                Spacer(Modifier.height(12.dp))
                Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Text("See your work hours on the home screen", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Ultimate reads today's and tomorrow's events from your phone's calendar (Samsung Calendar, Google Calendar, Outlook, or a shift app that syncs to it) and shows when work starts and ends. It's read on the phone only, never saved or sent anywhere, and it can't change your calendar.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button({ ask.launch(Manifest.permission.READ_CALENDAR) }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp)) { Text("Show my schedule") }
                if (denied) {
                    Text("Android didn't allow it. If it no longer asks, allow Calendar in the app's settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton({ ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open app settings") }
                }
                return@Column
            }
            val h = ScheduleMath.headline(events, rule, now, zone, h24)
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(h.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(h.detail, style = MaterialTheme.typography.bodyLarge)
                }
            }
            val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            DaySection("Today", ScheduleMath.onDay(events, today, zone), rule, zone, h24, now)
            DaySection("Tomorrow", ScheduleMath.onDay(events, today.plusDays(1), zone), rule, zone, h24, now)

            Text("What counts as work", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            var words by remember(rule.words) { mutableStateOf(rule.words.joinToString(", ")) }
            OutlinedTextField(
                words, { words = it; save(rule.copy(words = it.split(',').map { w -> w.trim() }.filter { w -> w.isNotEmpty() })) },
                Modifier.fillMaxWidth(), label = { Text("Words in the title") }, supportingText = { Text("Separate with commas. Whole words only, so \"homework\" isn't work.") }, singleLine = true,
            )
            if (calendars.isNotEmpty()) {
                Text("Or everything in these calendars", color = MaterialTheme.colorScheme.onSurfaceVariant)
                calendars.forEach { c ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        save(rule.copy(calendars = if (c.id in rule.calendars) rule.calendars - c.id else rule.calendars + c.id))
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(c.id in rule.calendars, null)
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(c.color or 0xFF000000.toInt())))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name.ifBlank { "Calendar" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (c.account.isNotBlank() && c.account != c.name) Text(c.account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text("To see this on your home screen, switch on the Schedule card in the launcher settings, under Cards.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DaySection(label: String, list: List<CalEvent>, rule: WorkRule, zone: ZoneId, h24: Boolean, now: Long) {
    val ctx = LocalContext.current
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (list.isEmpty()) { Text("Nothing on your calendar", color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    list.forEach { e ->
        val work = ScheduleMath.isWork(e, rule)
        val past = !e.allDay && e.endMs <= now
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(ctx)
            }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(width = 4.dp, height = 36.dp).clip(RoundedCornerShape(2.dp)).background(Color(e.color or 0xFF000000.toInt()).copy(alpha = if (past) 0.4f else 1f)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title.ifBlank { "Busy" }, fontWeight = if (work) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                val time = if (e.allDay) "All day" else "${ScheduleMath.time(e.startMs, zone, h24)} \u2013 ${ScheduleMath.time(e.endMs, zone, h24)}"
                Text(listOf(time, e.location, e.calendar).filter { it.isNotBlank() }.joinToString(" \u00b7 "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (work) Text("Work", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}
