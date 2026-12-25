package app.ultimate.identities

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.GlassCard
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.UsualHours
import app.ultimate.launcher.UsualPlace

/** Places you named, with their hours. One you haven't named has nothing to call it. */
fun List<LearnedPlace>.usual(): List<UsualPlace> = filter { !it.label.startsWith(PlaceLearner.UNNAMED) }.map { UsualPlace(it.label, it.hourHistogram) }

internal object UsualDayWords {
    fun title(at: List<Pair<String, Float>>) = when { at.isEmpty() -> "Not seen enough at this hour"; at[0].second >= 0.6f -> "Usually ${at[0].first}"; else -> "Often ${at[0].first}" }
    fun more(at: List<Pair<String, Float>>) = at.drop(1).filter { it.second >= 0.1f }.take(2).takeIf { it.isNotEmpty() }?.joinToString(" or ", "Sometimes ") { it.first }
}

/** Your usual day as one bar, a colour for each place. Slide along it to see where you usually are. */
@Composable
internal fun UsualDay(places: List<UsualPlace>, now: Int) {
    val hours = (0..23).map { UsualHours.at(places, it) }; if (hours.count { it.isNotEmpty() } < 3) return
    val look = LocalLook.current; val haptic = LocalHapticFeedback.current; var at by rememberSaveable { mutableIntStateOf(now) }
    val names = hours.flatMap { h -> h.take(1).map { it.first } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    val inks = listOf(look.pulse, Color(0xFFFFB454), Color(0xFF9D8CFF), Color(0xFF57E08A), Color(0xFFFF7FB0), Color(0xFF6FC3FF))
    fun ink(n: String) = inks[names.indexOf(n).coerceAtLeast(0) % inks.size]
    fun go(h: Int) { val n = h.coerceIn(0, 23); if (n != at) { at = n; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
    GlassCard { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("%02d:00".format(at) + if (at == now) " \u00b7 around now" else "", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
        Text(UsualDayWords.title(hours[at]), color = look.fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Text(UsualDayWords.more(hours[at]) ?: "Slide along the day to look around", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
        Box(Modifier.fillMaxWidth().height(52.dp).clearAndSetSemantics { contentDescription = "Your usual day"; stateDescription = "$at o'clock. ${UsualDayWords.title(hours[at])}"; progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..23f, 22); setProgress { go(it.toInt()); true } }
            .pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); fun to(x: Float) { go((x / size.width * 24).toInt()) }; to(d.position.x); horizontalDrag(d.id) { it.consume(); to(it.position.x) } } }
            .drawBehind { val w = size.width / 24
                hours.forEachIndexed { h, l -> val top = l.firstOrNull(); val tall = if (top == null) 0.12f else 0.3f + 0.6f * top.second; val high = size.height * (if (h == at) (tall + 0.1f).coerceAtMost(1f) else tall)
                    drawRoundRect(if (top == null) look.fg.copy(alpha = 0.12f) else ink(top.first).copy(alpha = if (h == at) 1f else 0.55f), Offset(h * w + w * 0.12f, size.height - high), Size(w * 0.76f, high), CornerRadius(w * 0.3f)) } })
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf("00", "06", "12", "18", "24").forEach { Text(it, color = look.dim, fontSize = 10.sp, fontFamily = look.face) } }
    } }
}
