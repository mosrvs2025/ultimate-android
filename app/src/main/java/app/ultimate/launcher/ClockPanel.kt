package app.ultimate.launcher

import app.ultimate.core.orSay
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import app.ultimate.schedule.CalEvent
import app.ultimate.schedule.ScheduleMath
import app.ultimate.schedule.ScheduleReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The days of a month as rows of seven. Pure. */
object MonthMath {
    /** Blank places before the first and after the last day are null, so the list is always whole weeks. */
    fun cells(month: YearMonth, first: DayOfWeek): List<LocalDate?> {
        val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        val days = List<LocalDate?>(lead) { null } + List(month.lengthOfMonth()) { month.atDay(it + 1) }
        return days + List((7 - days.size % 7) % 7) { null }
    }

    fun week(first: DayOfWeek): List<DayOfWeek> = List(7) { first.plus(it.toLong()) }

    /** "Today", "Tomorrow", "Yesterday", or the date. */
    fun name(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (day) {
        today -> "Today"; today.plusDays(1) -> "Tomorrow"; today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))
    }
}

/**
 * What the clock opens into: the month, with a dot on each day that has something, the day you tap under it, and the way to the clock and
 * calendar apps. Your calendar is only read once you allow it here; without that it is still a calendar to look at.
 */
@Composable
internal fun ClockPanel(modifier: Modifier = Modifier, /** Android is about to ask about your calendar, which puts home aside for a moment. */ onAsking: () -> Unit = {}, fixed: ((LocalDate, LocalDate) -> List<CalEvent>?)? = null, today: LocalDate = LocalDate.now()) {
    val context = LocalContext.current
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val zone = remember { ZoneId.systemDefault() }
    val first = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var day by remember { mutableStateOf(today) }
    var events by remember { mutableStateOf<List<CalEvent>>(emptyList()) }
    var allowed by remember { mutableStateOf(fixed != null || ScheduleReader.allowed(context)) }
    var refused by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; refused = !ok; again++ }
    LaunchedEffect(month, again) {
        val from = month.atDay(1).minusDays(1); val to = month.atEndOfMonth().plusDays(2)
        val read = if (fixed != null) fixed(from, to)
            else withContext(Dispatchers.IO) { ScheduleReader.between(context, from.atStartOfDay(zone).toInstant().toEpochMilli(), to.atStartOfDay(zone).toInstant().toEpochMilli()) }
        allowed = read != null; events = read.orEmpty()
    }
    val busy = remember(events, month) { (1..month.lengthOfMonth()).map { month.atDay(it) }.filter { ScheduleMath.onDay(events, it, zone).isNotEmpty() }.toSet() }
    val h24 = android.text.format.DateFormat.is24HourFormat(context)
    val motion = motionOn()
    var way by remember { mutableIntStateOf(1) }
    val pages = LocalEffects.current.pages
    fun turn(by: Long) { way = if (by > 0) 1 else -1; month = month.plusMonths(by); day = if (YearMonth.from(today) == month) today else month.atDay(1) }
    val room = (LocalConfiguration.current.screenHeightDp - 326).coerceAtLeast(240).dp
    val onAccent = if (th.a.luminance() > 0.4f) Color(0xFF0A0E14) else Color.White

    Column(modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = room).clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.06f))
        .border(1.dp, th.a.copy(alpha = 0.28f), RoundedCornerShape(26.dp)).verticalScroll(rememberScrollState()).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "MMMM" else "MMMM yyyy")), color = look.fg, fontSize = 20.sp, fontFamily = look.face, modifier = Modifier.weight(1f).padding(start = 6.dp))
            if (month != YearMonth.from(today)) Text("Today", color = th.a, fontSize = 14.sp, fontFamily = look.face,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { month = YearMonth.from(today); day = today }.padding(horizontal = 12.dp, vertical = 10.dp))
            Turn(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Month before") { turn(-1) }
            Turn(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month") { turn(1) }
        }
        Row(Modifier.fillMaxWidth()) {
            MonthMath.week(first).forEach { d -> Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), color = look.dim, fontSize = 12.sp, textAlign = TextAlign.Center, fontFamily = look.face, modifier = Modifier.weight(1f)) }
        }
        var pulled by remember { mutableFloatStateOf(0f) }
        AnimatedContent(month, Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled < -48.dp.toPx()) turn(1) else if (pulled > 48.dp.toPx()) turn(-1) }) { c, dx -> c.consume(); pulled += dx }
        }, transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            // Turned as a page, the pages do the moving themselves; this only keeps both there meanwhile.
            if (motion && pages != PageTurn.Slide) fadeIn(androidx.compose.animation.core.tween(TURN_MS), 0.99f) togetherWith fadeOut(androidx.compose.animation.core.tween(TURN_MS), 0.99f)
            else if (motion) (slideInHorizontally { it * way / 2 } + fadeIn()) togetherWith (slideOutHorizontally { -it * way / 2 } + fadeOut())
            else androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
        }, label = "month") { m ->
            val part by transition.animateFloat({ androidx.compose.animation.core.tween(TURN_MS) }, label = "turn") { when (it) { androidx.compose.animation.EnterExitState.PreEnter -> 1f; androidx.compose.animation.EnterExitState.Visible -> 0f; androidx.compose.animation.EnterExitState.PostExit -> -1f } }
            val turned = if (motion && pages != PageTurn.Slide) Modifier.graphicsLayer { translationX = part * way * size.width }.pageTurn(pages) { part * way } else Modifier
            Column(Modifier.fillMaxWidth().then(turned)) {
                MonthMath.cells(m, first).chunked(7).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { d ->
                            Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) {
                                if (d != null) {
                                    val on = d == day; val now = d == today
                                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) th.a else Color.Transparent).border(1.dp, if (now && !on) th.a else Color.Transparent, CircleShape)
                                        .clickable { day = d }.semantics { selected = on; contentDescription = MonthMath.name(d, today) + if (d in busy) ", has events" else "" }, contentAlignment = Alignment.Center) {
                                        Text("${d.dayOfMonth}", color = if (on) onAccent else look.fg, fontSize = 14.sp, fontWeight = if (now) FontWeight.Bold else FontWeight.Normal, fontFamily = look.face)
                                        if (d in busy) Box(Modifier.align(Alignment.BottomCenter).offset(y = (-4).dp).size(4.dp).background(if (on) onAccent else th.b, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(MonthMath.name(day, today), color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp))
        if (!allowed) {
            Text(if (refused) "Android said no. You can allow Calendar for Ultimate in its app settings." else "See what's on your calendar, right here. It stays on this phone.", color = look.dim, fontSize = 13.sp, fontFamily = look.face, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp))
            Wide(if (refused) "Open app settings" else "Show my events", Modifier.fillMaxWidth()) {
                if (refused) go(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) else { onAsking(); runCatching { ask.launch(Manifest.permission.READ_CALENDAR) }.orSay(context) }
            }
        } else {
            val mine = ScheduleMath.onDay(events, day, zone)
            if (mine.isEmpty()) Text("Nothing on your calendar", color = look.dim, fontSize = 14.sp, fontFamily = look.face, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
            mine.forEach { e ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open in your calendar") {
                    go(context, Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.startMs).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.endMs))
                }.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(4.dp, 34.dp).background(if (e.color == 0) th.a else Color(e.color or 0xFF000000.toInt()), RoundedCornerShape(2.dp)))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(e.title.ifBlank { "Busy" }, color = look.fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                        Text(listOf(if (e.allDay) "All day" else "${ScheduleMath.time(e.startMs, zone, h24)} – ${ScheduleMath.time(e.endMs, zone, h24)}", e.location).filter { it.isNotBlank() }.joinToString(" · "),
                            color = look.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Wide("Clock", Modifier.weight(1f)) { openClock(context) }
            Wide("Calendar", Modifier.weight(1f)) { go(context, Intent(Intent.ACTION_VIEW, ContentUris.appendId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time"), day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()).build())) }
        }
    }
}

private const val TURN_MS = 420

/** The phone's clock app, at its alarms. */
internal fun openClock(context: Context) = go(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))

private fun go(context: Context, i: Intent) {
    runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { android.widget.Toast.makeText(context, "No app on this phone opens that", android.widget.Toast.LENGTH_SHORT).show() }
}

@Composable
private fun Turn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, label, tint = LocalLook.current.fg.copy(alpha = 0.8f)) }

@Composable
private fun Wide(label: String, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(modifier.squish().clip(RoundedCornerShape(50)).background(look.fg.copy(alpha = 0.09f)).clickable(onClick = onClick).padding(vertical = 13.dp), contentAlignment = Alignment.Center) { Text(label, color = look.fg, fontSize = 14.sp, fontFamily = look.face) }
}
