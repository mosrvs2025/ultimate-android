package app.ultimate.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.screentime.ScreenTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** What this phone kept about one app's last seven days. Asks for nothing: with nothing to show it is null. */
internal fun readAppWeek(app: UltimateApp, pkg: String, now: Long, zone: ZoneId): List<AppSlot>? {
    val from = AppWeekMath.start(now, zone)
    val notes = if (BuildConfig.HAS_INBOX) runCatching { app.notificationLog.of(pkg, from).map { it.at to (it.who ?: it.title) } }.getOrDefault(emptyList()) else emptyList()
    val open = runCatching { AppWeekMath.sessions(ScreenTime(app).events(from, now).filter { it.pkg == pkg }.map { it.at to it.resumed }, now) }.getOrDefault(emptyList())
    return if (notes.isEmpty() && open.isEmpty()) null else AppWeekMath.build(now, zone, notes, open)
}

/** At the top of the menu you get by holding an app: its week, to slide through. */
@Composable
internal fun AppWeek(pkg: String, onUsed: () -> Unit = {}) {
    val c = LocalContext.current; val app = c.applicationContext as? UltimateApp ?: return; var week by remember(pkg) { mutableStateOf<List<AppSlot>?>(null) }
    LaunchedEffect(pkg) { week = withContext(Dispatchers.IO) { runCatching { readAppWeek(app, pkg, System.currentTimeMillis(), ZoneId.systemDefault()) }.getOrNull() } }
    week?.let { AppWeekStrip(it, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(c), onUsed) }
}

@Composable
internal fun AppWeekStrip(week: List<AppSlot>, zone: ZoneId, h24: Boolean, onUsed: () -> Unit = {}) {
    var at by remember(week) { mutableIntStateOf(-1) }; val haptic = LocalHapticFeedback.current; val cs = MaterialTheme.colorScheme
    val most = remember(week) { week.maxOf { it.openMs }.coerceAtLeast(1) }; val loud = remember(week) { week.maxOf { it.notes }.coerceAtLeast(1) }
    fun title(s: AppSlot): String { val z = Instant.ofEpochMilli(s.at).atZone(zone); fun t(h: Int): String { return app.ultimate.schedule.ScheduleMath.time(z.toLocalDate().atTime(h % 24, 0).atZone(zone).toInstant().toEpochMilli(), zone, h24) }; return "${z.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${t(z.hour)} \u2013 ${t(z.hour + 3)}" }
    fun go(i: Int) { val n = i.coerceIn(0, week.lastIndex); if (n != at) { if (at >= 0) onUsed(); at = n; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
    val head = if (at < 0) "Its week" else title(week[at])
    val line = if (at < 0) AppWeekMath.say(week.sumOf { it.notes }, week.sumOf { it.openMs }, emptyList()) else week[at].let { AppWeekMath.say(it.notes, it.openMs, it.who) }
    Column(Modifier.width(264.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(head, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(line, Modifier.heightIn(min = 34.dp), color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(56.dp).clearAndSetSemantics { contentDescription = "Slide through its week"; stateDescription = "$head. $line"
            progressBarRangeInfo = ProgressBarRangeInfo(at.coerceAtLeast(0).toFloat(), 0f..week.lastIndex.toFloat(), week.size - 2); setProgress { go(it.toInt()); true } }
            .pointerInput(week) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); fun at(x: Float) { go((x / size.width * week.size).toInt()) }; at(d.position.x); horizontalDrag(d.id) { it.consume(); at(it.position.x) } } }
            .drawBehind {
                val w = size.width / week.size; val mid = size.height * 0.68f
                week.forEachIndexed { i, s -> val x = i * w; val lit = at < 0 || i == at
                    if (i > 0 && i % AppWeekMath.PER_DAY == 0) drawLine(cs.outlineVariant.copy(alpha = 0.5f), Offset(x, 4.dp.toPx()), Offset(x, size.height - 4.dp.toPx()), 1f)
                    val up = if (s.openMs > 0) 3.dp.toPx() + (mid - 7.dp.toPx()) * (s.openMs / most.toFloat()) else 1.dp.toPx()
                    drawRoundRect(cs.primary.copy(alpha = if (s.openMs <= 0) 0.25f else if (lit) 1f else 0.45f), Offset(x + w * 0.15f, mid - up), Size(w * 0.7f, up), CornerRadius(w * 0.3f))
                    if (s.notes > 0) { val r = 1.4.dp.toPx() + 3.dp.toPx() * (s.notes / loud.toFloat()); drawCircle(cs.tertiary.copy(alpha = if (lit) 1f else 0.5f), r.coerceAtMost(w * 0.9f), Offset(x + w / 2, mid + 8.dp.toPx())) }
                }
                if (at >= 0) drawLine(cs.onSurface.copy(alpha = 0.7f), Offset((at + 0.5f) * w, 0f), Offset((at + 0.5f) * w, size.height), 1.5.dp.toPx())
            })
    }
}
