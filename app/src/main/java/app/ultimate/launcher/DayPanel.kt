package app.ultimate.launcher

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.drive.RoadStore
import app.ultimate.footprint.MediaLog
import app.ultimate.schedule.ScheduleMath
import app.ultimate.schedule.ScheduleReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Home's place in time while the clock is slid sideways. It waits a moment after you let go, so you can tap something, then comes back to now by itself. */
internal class DayTravel(private val scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis, private val read: suspend (Long) -> DayFacts) {
    var on by mutableStateOf(false); private set
    var at by mutableLongStateOf(0L); private set
    var facts by mutableStateOf<DayFacts?>(null); private set
    var marks by mutableStateOf<List<DayMark>>(emptyList()); private set
    var now = 0L; private set
    /** With a screen reader it stays until sent back. */
    var patient = false
    var motion = true
    var span = 0L..0L; private set
    private var held = false
    private var back: Job? = null; private var load: Job? = null

    fun hold() {
        back?.cancel(); held = true
        if (on) return
        now = clock(); at = now; span = DayRide.span(now, ZoneId.systemDefault()); on = true; marks = emptyList(); facts = null
        load?.cancel()
        load = scope.launch { val f = read(now); now = f.now; span = DayRide.span(f.now, f.zone); at = at.coerceIn(span.first, span.last); marks = DayRide.marks(f); facts = f }
    }

    /** True when it moved onto something new, worth feeling. */
    fun to(raw: Long): Boolean {
        val was = at; at = DayRide.settle(raw.coerceIn(span.first, span.last), marks, now)
        return at != was && (at == now || marks.any { it.at == at && it.kind != MarkKind.Notice })
    }
    /** Travels to something further on, and waits there. */
    fun jump(to: Long) { back?.cancel(); held = false; back = scope.launch { val from = at; if (motion) androidx.compose.animation.core.animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(420)) { f, _ -> at = from + ((to - from) * f).toLong() }; at = to; if (!patient) { delay(WAIT); home() } } }
    fun step(minutes: Int) { hold(); at = (at + minutes * 60_000L).coerceIn(span.first, span.last); letGo() }
    fun letGo() { held = false; back?.cancel(); if (on && !patient) back = scope.launch { delay(if (at == now) 0 else WAIT); home() } }
    /** Something in the panel was touched: the wait starts again. */
    fun touched() { if (on && !held) letGo() }
    fun goHome() { if (!on) return; held = false; back?.cancel(); back = scope.launch { home() } }
    fun stop() { back?.cancel(); load?.cancel(); held = false; on = false }

    private suspend fun home() {
        val from = at
        if (motion && from != now) androidx.compose.animation.core.animate(1f, 0f, animationSpec = androidx.compose.animation.core.tween(480)) { f, _ -> at = now + ((from - now) * f).toLong() }
        at = now; load?.cancel(); on = false
    }

    companion object { const val WAIT = 4_500L }
}

/** Reads the day from what Ultimate already keeps or may see. It asks for nothing. */
internal suspend fun readDay(context: Context, labels: Map<String, String>, now: Long): DayFacts = withContext(Dispatchers.IO) {
    val app = context.applicationContext; val zone = ZoneId.systemDefault(); val span = DayRide.span(now, zone)
    DayFacts(now, zone, android.text.format.DateFormat.is24HourFormat(app),
        events = runCatching { ScheduleReader.between(app, span.first, span.last) }.getOrNull(),
        alarm = runCatching { app.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull(),
        trips = RoadStore.trips(app),
        played = runCatching { val log = MediaLog(app); try { if (log.enabled) log.since(span.first) else emptyList() } finally { log.close() } }.getOrDefault(emptyList()),
        notices = runCatching { (app as? UltimateApp)?.notificationLog?.since(span.first, 2_000) }.getOrNull().orEmpty(),
        labels = labels)
}

/** Sideways on the clock slides through the day; a tap and a hold still do what they did. [root]: how wide home is. */
internal fun Modifier.slideDay(day: DayTravel, enabled: Boolean, root: () -> Float, tick: () -> Unit, onUsed: () -> Unit): Modifier {
    if (!enabled) return this
    val left = FloatArray(1)
    return onGloballyPositioned { left[0] = it.positionInRoot().x }
        .semantics {
            customActions = listOf(CustomAccessibilityAction("An hour later") { day.step(60); true }, CustomAccessibilityAction("An hour earlier") { day.step(-60); true }) +
                if (day.on) listOf(CustomAccessibilityAction("Back to now") { day.goHome(); true }) else emptyList()
        }
        .pointerInput(day) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var x = left[0] + down.position.x
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
                val base = if (day.on) day.at else 0L
                day.hold(); onUsed(); tick()
                val from = if (base == 0L) day.at else base; val x0 = left[0] + start.position.x; x = x0
                horizontalDrag(start.id) { c -> x += c.positionChange().x; c.consume(); if (day.to(DayRide.at(x, x0, root(), from, day.span))) tick() }
                day.letGo()
            }
        }
}

/** The sky at that hour, behind everything: it only colours home, whatever the look. */
internal fun Modifier.daySky(day: DayTravel, zone: ZoneId, shown: () -> Float) = drawBehind {
    val a = shown(); if (a < 0.01f) return@drawBehind
    val (sun, edge) = DayRide.light(day.at, zone)
    val top = lerp(lerp(Color(0xFF0B1038), Color(0xFF2F7FD0), sun), Color(0xFF5B3A8C), edge * 0.7f)
    val low = lerp(lerp(Color(0xFF060818), Color(0xFF8FC7EE), sun), Color(0xFFF08A4B), edge)
    drawRect(Brush.verticalGradient(listOf(top.copy(alpha = 0.55f * a), low.copy(alpha = 0.32f * a), Color.Transparent), endY = size.height * 0.8f))
}

private fun icon(k: MarkKind) = when (k) {
    MarkKind.Event -> Icons.Rounded.CalendarToday; MarkKind.Alarm -> Icons.Rounded.Alarm; MarkKind.Leave -> Icons.Rounded.Schedule
    MarkKind.Drive -> Icons.Rounded.DirectionsCar; MarkKind.Played -> Icons.Rounded.PlayArrow; MarkKind.Notice -> Icons.Rounded.Notifications
}

/** Opens what a line is about. */
internal fun openMark(context: Context, repo: LauncherRepo, m: DayMark, onOpenTool: (String, String?) -> Unit) { when (m.kind) {
    MarkKind.Event -> runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, m.arg.toLong())).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, m.at).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, m.end).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(context, "No app on this phone opens that", android.widget.Toast.LENGTH_SHORT).show() }
    MarkKind.Alarm -> openClock(context)
    MarkKind.Leave, MarkKind.Drive -> onOpenTool("drive", null)
    MarkKind.Played -> if (!repo.launch(m.arg)) android.widget.Toast.makeText(context, "That app isn't here any more", android.widget.Toast.LENGTH_SHORT).show()
    MarkKind.Notice -> onOpenTool("inbox", null)
} }

@Composable
internal fun DayPanel(day: DayTravel, modifier: Modifier = Modifier, onOpen: (DayMark) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    // Grey is too weak against a daytime sky.
    val soft = look.fg.copy(alpha = 0.74f)
    val shape = RoundedCornerShape(26.dp)
    val facts = day.facts
    val near = DayRide.near(day.marks, day.at)
    Column(modifier.widthIn(max = 420.dp).fillMaxWidth().clip(shape).background(look.fg.copy(alpha = 0.07f)).border(1.dp, th.a.copy(alpha = 0.28f), shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            val zone = facts?.zone ?: ZoneId.systemDefault()
            Column(Modifier.weight(1f).padding(start = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(DayRide.headline(day.at, day.now, zone), color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                // The big clock doesn't say morning or evening.
                if (day.at != day.now) Text(ScheduleMath.time(day.at, zone, facts?.h24 == true), color = soft, fontSize = 13.sp, fontFamily = look.face)
            }
            if (day.at != day.now) Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { day.goHome() }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text("Back to now", color = th.a, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face) }
        }
        // The whole day as a line: a dot for each thing, a tick for now, and where you are.
        Box(Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 6.dp).clearAndSetSemantics {}
            .pointerInput(day) {
                fun go(x: Float) { day.to(day.span.first + ((day.span.last - day.span.first) * (x / size.width).coerceIn(0f, 1f)).toLong()) }
                awaitEachGesture { val d = awaitFirstDown(); d.consume(); day.hold(); go(d.position.x); horizontalDrag(d.id) { it.consume(); go(it.position.x) }; day.letGo() }
            }.drawBehind {
                val y = size.height / 2; val whole = (day.span.last - day.span.first).coerceAtLeast(1).toFloat()
                fun x(ms: Long) = ((ms - day.span.first) / whole).coerceIn(0f, 1f) * size.width
                drawLine(look.fg.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
                day.marks.forEach { m -> if (m.kind == MarkKind.Notice) drawCircle(look.fg.copy(alpha = 0.3f), 1.5.dp.toPx(), Offset(x(m.at), y)) else drawCircle(if (m.at > day.now) th.b else th.a, 3.5.dp.toPx(), Offset(x(m.at), y)) }
                drawLine(look.fg.copy(alpha = 0.6f), Offset(x(day.now), y - 9.dp.toPx()), Offset(x(day.now), y + 9.dp.toPx()), 1.5.dp.toPx())
                drawCircle(th.a.copy(alpha = 0.25f), 12.dp.toPx(), Offset(x(day.at), y)); drawCircle(look.fg, 6.dp.toPx(), Offset(x(day.at), y))
            })
        near.forEach { m ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { onOpen(m) }.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon(m.kind), null, tint = if (m.at > day.now) th.b else th.a, modifier = Modifier.size(20.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(m.title, color = look.fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    Text(m.sub, color = soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                }
            }
        }
        val beyond = if (near.isEmpty()) DayRide.beyond(day.marks, day.at, day.now) else null
        if (beyond != null) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Go there") { day.jump(beyond.at) }.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon(beyond.kind), null, tint = soft, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (beyond.at > day.at) "Next after that" else "Last before that", color = soft, fontSize = 12.sp, fontFamily = look.face)
                Text(beyond.title, color = look.fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
            }
            Text(ScheduleMath.time(beyond.at, facts?.zone ?: ZoneId.systemDefault(), facts?.h24 == true), color = th.a, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
        } else if (near.isEmpty() && facts != null) Text(when {
            day.at == day.now -> "Slide right for what's coming, left for what was."
            day.at > day.now && facts.events == null -> "Your calendar isn't shown yet. Tap the clock to add it."
            day.at > day.now -> "Nothing planned around then."
            else -> "Nothing kept from around then."
        }, color = soft, fontSize = 14.sp, fontFamily = look.face, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp))
    }
}
