package app.ultimate.launcher

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Photo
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.battery.BatteryDrain
import app.ultimate.battery.BatteryRepository
import app.ultimate.battery.BatterySampler
import app.ultimate.battery.DrainResult
import app.ultimate.drive.RoadStore
import app.ultimate.footprint.MediaLog
import app.ultimate.identities.usual
import app.ultimate.keeps.Keeps
import app.ultimate.schedule.ScheduleMath
import app.ultimate.schedule.ScheduleReader
import app.ultimate.timeline.Source
import app.ultimate.timeline.TimelineReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Home's place in time while the clock is slid sideways. It waits a moment after you let go, so you can tap something, then comes back to now by itself. */
internal class DayTravel(private val scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis, private val trace: suspend (DayMark, Long) -> List<DayMark> = { _, _ -> emptyList() }, private val read: suspend (Long, LongRange) -> DayFacts) {
    var on by mutableStateOf(false); private set
    var at by mutableLongStateOf(0L); private set
    var facts by mutableStateOf<DayFacts?>(null); private set
    var marks by mutableStateOf<List<DayMark>>(emptyList()); private set
    var now = 0L; private set
    /** With a screen reader it stays until sent back. */
    var patient = false
    var motion = true
    var span = 0L..0L; private set
    /** Which day: 0 is today, -1 yesterday. */
    var days by mutableStateOf(0); private set
    /** The day's records are still being read. */
    var busy by mutableStateOf(false); private set
    /** The one thing being followed from time to time. */
    var thread by mutableStateOf<Thread?>(null); private set
    /** Said when a line was pulled and there is nowhere for it to go. */
    var only by mutableStateOf<String?>(null); private set
    private var held = false
    private var back: Job? = null; private var load: Job? = null; private var follow: Job? = null
    private val seen = HashMap<Int, DayFacts>()
    private val zone get() = facts?.zone ?: ZoneId.systemDefault()

    fun hold() {
        back?.cancel(); held = true
        if (on) return
        now = clock(); at = now; days = 0; span = DayRide.span(now, ZoneId.systemDefault()); on = true; marks = emptyList(); facts = null; thread = null; only = null; seen.clear()
        load?.cancel(); busy = true
        load = scope.launch { val f = read(now, span); now = f.now; seen[0] = f; facts = f; busy = false
            if (days == 0) { span = DayRide.span(f.now, f.zone); at = at.coerceIn(span.first, span.last); marks = DayRide.marks(f) } else show(days) }
    }

    /** Another day, at the same time of day. True when it is a different one from before. */
    fun day(to: Int): Boolean {
        val n = to.coerceIn(DayDig.PAST, DayDig.AHEAD); if (!on || n == days) return false
        val was = at; val by = n - days; days = n; span = DayDig.span(now, zone, n); at = DayDig.shift(was, zone, by).coerceIn(span.first, span.last); only = null; show(n); return true
    }
    private fun show(n: Int) {
        val had = seen[n]; load?.cancel(); marks = had?.let { DayRide.marks(it, span) } ?: emptyList(); busy = had == null; if (had != null) return
        // A finger on its way past doesn't read every day it crosses.
        load = scope.launch { delay(90); val f = read(now, span); seen[n] = f; if (facts == null) facts = f; if (days == n) { marks = DayRide.marks(f, span); busy = false } }
    }

    /** Follows [m] to the time before it, or after it: the same song, the same person, the same event. */
    fun pull(m: DayMark, by: Int) {
        if (!Threads.can(m)) return
        touched(); follow?.cancel(); follow = scope.launch {
            val t = thread?.takeIf { it.kind == m.kind && it.marks.any { x -> x.at == m.at } } ?: Threads.of(m, trace(m, now))
            if (t.marks.size < 2) { only = "That's the only time in the last four weeks"; return@launch }
            thread = t; only = null; val next = t.marks.getOrNull(t.index(m.at) + by); goTo((next ?: m).at)
        }
    }
    fun along(m: DayMark): Boolean { if (at == m.at) return false; goTo(m.at); return true }
    fun letThreadGo() { thread = null; touched() }
    private fun goTo(ms: Long) { back?.cancel(); val n = DayDig.daysTo(ms, now, zone); if (n != days) { days = n.coerceIn(DayDig.PAST, DayDig.AHEAD); span = DayDig.span(now, zone, days); show(days) }; at = ms.coerceIn(span.first, span.last); if (!held) letGo() }

    /** True when it moved onto something new, worth feeling. */
    fun to(raw: Long): Boolean {
        val was = at; at = DayRide.settle(raw.coerceIn(span.first, span.last), marks, now)
        return at != was && (at == now || marks.any { it.at == at && it.kind != MarkKind.Notice })
    }
    /** Travels to something further on, and waits there. */
    fun jump(to: Long) { back?.cancel(); held = false; back = scope.launch { val from = at; if (motion) androidx.compose.animation.core.animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(420)) { f, _ -> at = from + ((to - from) * f).toLong() }; at = to; if (!patient) { delay(WAIT); home() } } }
    fun step(minutes: Int) { hold(); at = (at + minutes * 60_000L).coerceIn(span.first, span.last); letGo() }
    fun letGo() { held = false; back?.cancel(); if (on && !patient) back = scope.launch { delay(if (at == now) 0 else if (days != 0 || thread != null) LONG else WAIT); home() } }
    /** Something in the panel was touched: the wait starts again. */
    fun touched() { if (on && !held) letGo() }
    fun goHome() { if (!on) return; held = false; back?.cancel(); back = scope.launch { home() } }
    fun stop() { back?.cancel(); load?.cancel(); follow?.cancel(); held = false; on = false; thread = null; days = 0 }

    private suspend fun home() {
        follow?.cancel(); thread = null; only = null
        // From another day it steps back to today first, then the clock runs home.
        if (days != 0) { val by = -days; days = 0; span = DayRide.span(now, zone); at = DayDig.shift(at, zone, by).coerceIn(span.first, span.last); marks = seen[0]?.let { DayRide.marks(it) } ?: emptyList() }
        val from = at
        if (motion && from != now) androidx.compose.animation.core.animate(1f, 0f, animationSpec = androidx.compose.animation.core.tween(480)) { f, _ -> at = now + ((from - now) * f).toLong() }
        at = now; load?.cancel(); on = false
    }

    companion object { const val WAIT = 4_500L; /** Further from now there is more to read. */ const val LONG = 12_000L }
}

/** Reads the day from what Ultimate already keeps or may see. It asks for nothing. */
internal suspend fun readDay(context: Context, labels: Map<String, String>, now: Long, span: LongRange = DayRide.span(now, ZoneId.systemDefault())): DayFacts = withContext(Dispatchers.IO) {
    val app = context.applicationContext; val u = app as? UltimateApp; val zone = ZoneId.systemDefault()
    val power = runCatching { BatteryRepository.get(app).samples() }.getOrDefault(emptyList())
    DayFacts(now, zone, android.text.format.DateFormat.is24HourFormat(app),
        events = runCatching { ScheduleReader.between(app, span.first, span.last) }.getOrNull(),
        alarm = runCatching { app.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull(),
        trips = RoadStore.trips(app),
        played = runCatching { val log = MediaLog(app); try { if (log.enabled) log.since(span.first, 5_000).filter { it.startedAt <= span.last } else emptyList() } finally { log.close() } }.getOrDefault(emptyList()),
        notices = runCatching { u?.notificationLog?.since(span.first, 2_000)?.filter { it.at <= span.last } }.getOrNull().orEmpty(),
        labels = labels,
        keeps = if (BuildConfig.HAS_ORB) runCatching { Keeps.get(app).all.value.filter { it.at in span } }.getOrDefault(emptyList()) else emptyList(),
        photos = runCatching { u?.let { TimelineReader.photos(it, span.first) }?.filter { it.source == Source.Photo && it.at <= span.last && it.uri != null }?.map { it.at to it.uri!! } }.getOrNull().orEmpty(),
        battery = power + listOfNotNull(BatterySampler.read(app, now)), drain = (BatteryDrain.latest(power) as? DrainResult.Rate)?.pctPerHour,
        places = if (BuildConfig.HAS_SENSORS) runCatching { u?.identitiesManager?.state?.value?.takeIf { it.config.enabled }?.places?.usual() }.getOrNull().orEmpty() else emptyList())
}

/** Every time [m] happened in the last four weeks; for an event, also the ones still to come. */
internal suspend fun traceDay(context: Context, labels: Map<String, String>, m: DayMark, now: Long): List<DayMark> = withContext(Dispatchers.IO) {
    val app = context.applicationContext; val u = app as? UltimateApp; val zone = ZoneId.systemDefault(); val from = DayDig.span(now, zone, DayDig.PAST).first; val to = if (m.kind == MarkKind.Event) DayDig.span(now, zone, DayDig.AHEAD).last else now
    val f = DayFacts(now, zone, android.text.format.DateFormat.is24HourFormat(app), labels = labels)
    val g = runCatching { when (m.kind) {
        MarkKind.Event -> f.copy(events = ScheduleReader.between(app, from, to))
        MarkKind.Drive -> f.copy(trips = RoadStore.trips(app))
        MarkKind.Played -> { val log = MediaLog(app); try { f.copy(played = log.since(from, 20_000).filter { it.title.trim().equals(m.title.trim(), true) }) } finally { log.close() } }
        // One person's messages on their own, so what they said each time isn't lost among the others.
        MarkKind.Notice -> f.copy(notices = u?.notificationLog?.of(m.arg, from).orEmpty().filter { m.who.isBlank() || (it.who ?: it.title).trim() == m.who })
        MarkKind.Keep -> f.copy(keeps = Keeps.get(app).all.value)
        MarkKind.Photo -> f.copy(photos = u?.let { TimelineReader.photos(it, from) }.orEmpty().filter { it.source == Source.Photo && it.uri != null }.map { it.at to it.uri!! })
        else -> f
    } }.getOrDefault(f)
    // Without the alarm and the usual drives, which are not part of it.
    DayRide.marks(g, from..to).filter { it.kind == m.kind }
}

/** Sideways on the clock slides through the day; a tap and a hold still do what they did. [root]: how wide home is. */
internal fun Modifier.slideDay(day: DayTravel, enabled: Boolean, root: () -> Float, tick: () -> Unit, onDug: () -> Unit = {}, onUsed: () -> Unit): Modifier {
    if (!enabled) return this
    val left = FloatArray(1)
    return onGloballyPositioned { left[0] = it.positionInRoot().x }
        .semantics {
            customActions = listOf(CustomAccessibilityAction("An hour later") { day.step(60); true }, CustomAccessibilityAction("An hour earlier") { day.step(-60); true }, CustomAccessibilityAction("The day before") { day.hold(); day.day(day.days - 1); day.letGo(); true }, CustomAccessibilityAction("The day after") { day.hold(); day.day(day.days + 1); day.letGo(); true }) +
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
                val y0 = start.position.y; val was = day.days
                // Any way it goes from here: straight down is a day back.
                drag(start.id) { c -> x += c.positionChange().x; c.consume()
                    // Down digs into the days before, up looks ahead.
                    if (day.day(DayDig.days((c.position.y - y0) / density, was))) { tick(); onDug() }
                    if (day.to(DayRide.at(x, x0, root(), DayDig.shift(from, ZoneId.systemDefault(), day.days - was), day.span))) tick() }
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
    MarkKind.Keep -> Icons.Rounded.Favorite; MarkKind.Photo -> Icons.Rounded.Photo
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
    MarkKind.Keep -> onOpenTool("keeps", null)
    MarkKind.Photo -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(m.arg), "image/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        .onFailure { android.widget.Toast.makeText(context, "No app on this phone opens that", android.widget.Toast.LENGTH_SHORT).show() }
} }

@Composable
internal fun DayPanel(day: DayTravel, modifier: Modifier = Modifier, onOpen: (DayMark) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    // Grey is too weak against a daytime sky.
    val soft = look.fg.copy(alpha = 0.74f)
    val shape = RoundedCornerShape(26.dp)
    val facts = day.facts
    val near = DayRide.near(day.marks, day.at)
    // While you look back he keeps off the card and its way home.
    if (day.at != day.now) androidx.compose.runtime.DisposableEffect(Unit) { app.ultimate.orb.Buddy.aside(true); onDispose { app.ultimate.orb.Buddy.aside(false) } }
    Column(modifier.widthIn(max = 420.dp).fillMaxWidth().clip(shape).background(look.fg.copy(alpha = 0.07f)).border(1.dp, th.a.copy(alpha = 0.28f), shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            val zone = facts?.zone ?: ZoneId.systemDefault()
            Column(Modifier.weight(1f).padding(start = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(DayRide.headline(day.at, day.now, zone), color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                // The big clock doesn't say morning or evening.
                if (day.at != day.now) Text(ScheduleMath.time(day.at, zone, facts?.h24 == true), color = soft, fontSize = 13.sp, fontFamily = look.face)
            }
            if (day.at != day.now) { Dig(Icons.Rounded.KeyboardArrowDown, "The day before", day.days > DayDig.PAST) { day.day(day.days - 1); day.touched() }; if (day.days < 0) Dig(Icons.Rounded.KeyboardArrowUp, "The day after", true) { day.day(day.days + 1); day.touched() } }
            if (day.at != day.now) Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { day.goHome() }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text("Back to now", color = th.a, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face) }
        }
        // What it was like then. The line stays there while there is nothing to say, so nothing jumps under the finger.
        if (day.at != day.now) Text(facts?.let { DayDig.then(it, day.at) }.orEmpty(), color = th.a.copy(alpha = 0.95f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face, modifier = Modifier.padding(horizontal = 6.dp).heightIn(min = 18.dp))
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
                if (day.days == 0) drawLine(look.fg.copy(alpha = 0.6f), Offset(x(day.now), y - 9.dp.toPx()), Offset(x(day.now), y + 9.dp.toPx()), 1.5.dp.toPx())
                drawCircle(th.a.copy(alpha = 0.25f), 12.dp.toPx(), Offset(x(day.at), y)); drawCircle(look.fg, 6.dp.toPx(), Offset(x(day.at), y))
            })
        day.thread?.let { ThreadLine(it, day, onOpen) }
        day.only?.let { Text(it, color = th.a, fontSize = 13.sp, fontFamily = look.face, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) }
        near.filter { m -> day.thread?.marks?.any { it.at == m.at && it.kind == m.kind } != true }.forEach { m ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pullThread(m, day).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { onOpen(m) }.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                MarkPicture(m, if (m.at > day.now) th.b else th.a)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(m.title, color = look.fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    Text(m.sub, color = soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                }
            }
        }
        val beyond = if (near.isEmpty() && day.thread == null && !day.busy) DayRide.beyond(day.marks, day.at, day.now) else null
        if (beyond != null) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Go there") { day.jump(beyond.at) }.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon(beyond.kind), null, tint = soft, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (beyond.at > day.at) "Next after that" else "Last before that", color = soft, fontSize = 12.sp, fontFamily = look.face)
                Text(beyond.title, color = look.fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
            }
            Text(ScheduleMath.time(beyond.at, facts?.zone ?: ZoneId.systemDefault(), facts?.h24 == true), color = th.a, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
        } else if (near.isEmpty() && facts != null && day.thread == null) Text(when {
            day.busy -> "Looking\u2026"
            day.at == day.now -> "Slide right for what's coming, left for what was, down for the days before."
            day.at > day.now && facts.events == null -> "Your calendar isn't shown yet. Tap the clock to add it."
            day.at > day.now -> "Nothing planned around then."
            else -> "Nothing kept from around then."
        }, color = soft, fontSize = 14.sp, fontFamily = look.face, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp))
    }
}

@Composable
private fun Dig(what: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, go: () -> Unit) = Box(Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(enabled, onClickLabel = label, role = Role.Button, onClick = go), contentAlignment = Alignment.Center) { Icon(what, label, tint = LocalLook.current.fg.copy(alpha = if (enabled) 0.8f else 0.25f), modifier = Modifier.size(22.dp)) }

/** A line pulled sideways goes to the same thing at another time: right for the next, left for the one before. A tap still opens it. */
@Composable
private fun Modifier.pullThread(m: DayMark, day: DayTravel): Modifier {
    if (!Threads.can(m)) return this
    var dx by androidx.compose.runtime.remember(m) { androidx.compose.runtime.mutableFloatStateOf(0f) }; val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ease by androidx.compose.animation.core.animateFloatAsState(dx, androidx.compose.animation.core.spring(0.6f, 500f), label = "pull")
    return graphicsLayer { translationX = ease }
        .semantics { customActions = listOf(CustomAccessibilityAction("The time before this") { day.pull(m, -1); true }, CustomAccessibilityAction("The next time") { day.pull(m, 1); true }) }
        .pointerInput(m, day) { awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false); var far = 0f
            val s = awaitHorizontalTouchSlopOrCancellation(d.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
            day.hold(); val reach = 52.dp.toPx(); var past = false
            horizontalDrag(s.id) { c -> far += c.positionChange().x; c.consume(); dx = far * 0.6f; val now = kotlin.math.abs(far) > reach; if (now != past) { past = now; if (now) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) } }
            dx = 0f; day.letGo(); if (past) day.pull(m, if (far > 0) 1 else -1)
        } }
}

/** One thing followed through the weeks: a dot for each time, what was said, and the way along. */
@Composable
private fun ThreadLine(t: Thread, day: DayTravel, onOpen: (DayMark) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current; val soft = look.fg.copy(alpha = 0.74f); val i = t.index(day.at); val m = t.marks[i]; val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(th.a.copy(alpha = 0.13f)).padding(start = 6.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).pullThread(m, day).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { onOpen(m) }, verticalAlignment = Alignment.CenterVertically) {
                MarkPicture(m, th.a)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(t.title, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    Text("${t.count(day.at)} \u00b7 ${DayDig.name(day.now, day.facts?.zone ?: ZoneId.systemDefault(), day.days)}, ${Threads.time(m.at, day.facts)}", color = soft, fontSize = 12.sp, maxLines = 1, fontFamily = look.face)
                }
            }
            Dig(Icons.Rounded.Close, "Let this thread go", true) { day.letThreadGo() }
        }
        Box(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 14.dp).clearAndSetSemantics {}
            .pointerInput(t) { fun go(x: Float) { t.near(x / size.width)?.let { if (day.along(it)) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) } }
                awaitEachGesture { val d = awaitFirstDown(); d.consume(); day.hold(); go(d.position.x); horizontalDrag(d.id) { it.consume(); go(it.position.x) }; day.letGo() } }
            .drawBehind { val y = size.height / 2; val a = t.marks.first().at; val whole = (t.marks.last().at - a).coerceAtLeast(1).toFloat(); fun x(ms: Long) = (ms - a) / whole * size.width
                drawLine(th.a.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round); t.marks.forEach { drawCircle(th.a.copy(alpha = 0.75f), 3.dp.toPx(), Offset(x(it.at), y)) }
                drawCircle(th.a.copy(alpha = 0.3f), 11.dp.toPx(), Offset(x(m.at), y)); drawCircle(look.fg, 5.5.dp.toPx(), Offset(x(m.at), y)) })
        val more = m.said.ifBlank { if (m.kind == MarkKind.Notice) "" else m.sub }
        if (more.isNotBlank()) Text(more, Modifier.padding(horizontal = 8.dp), color = look.fg.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
    }
}

/** The photo itself when it is one, else what kind of thing it is. */
@Composable
private fun MarkPicture(m: DayMark, tint: Color) {
    val c = androidx.compose.ui.platform.LocalContext.current; var pic by androidx.compose.runtime.remember(m.arg) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    if (m.kind == MarkKind.Photo) androidx.compose.runtime.LaunchedEffect(m.arg) { pic = withContext(Dispatchers.IO) { runCatching { c.contentResolver.loadThumbnail(android.net.Uri.parse(m.arg), android.util.Size(160, 160), null).asImageBitmap() }.getOrNull() } }
    val p = pic; if (p != null) androidx.compose.foundation.Image(p, null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop) else Icon(icon(m.kind), null, tint = tint, modifier = Modifier.size(20.dp))
}
