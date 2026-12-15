package app.ultimate.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.launcher.LookTokens
import kotlin.math.roundToInt

@Composable
internal fun MindCheckCard(
    state: YouTodayUiState,
    latestMood: Int?,
    look: LookTokens,
) {
    val t = state.healthDays.firstOrNull { it.day == state.today }
    val y = state.healthDays.firstOrNull { it.day == state.today - 1 }
    val sleep = t?.sleepMin ?: y?.sleepMin
    val past = state.healthDays.filter { it.day in (state.today - 14) until state.today }
    val read = MindCheck.read(
        sleepMin = sleep,
        hrvToday = t?.hrvMs ?: y?.hrvMs,
        hrvNormal = past.mapNotNull { it.hrvMs }.takeIf { it.size >= 3 }?.average(),
        restingToday = t?.restingHr ?: y?.restingHr,
        restingNormal = past.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.size >= 3 }?.average(),
        lateMin = state.phoneDays.firstOrNull { it.day == state.today }?.lateMin,
        notificationsToday = state.notificationsToday,
        notificationsNormal = state.notificationsNormal,
        mood = latestMood,
    )
    YouSurfaceCard("How you're doing", look = look) {
        if (read != null) {
            Text(read.words, color = look.fg, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = look.face)
            LinearProgressIndicator(
                progress = { read.load / 100f },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)),
                color = if (read.load < 55) look.pulse else Color(if (look.light) 0xFFB45309 else 0xFFF59E0B),
                trackColor = look.grid.copy(alpha = 0.45f),
            )
            read.factors.forEach {
                Text(
                    (if (it.good) "＋ " else "－ ") + it.text,
                    color = look.fg.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontFamily = look.face,
                )
            }
            Text(
                "An estimate from your own signals, to notice patterns with. Not a medical measure.",
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
            )
        } else {
            Text(
                "Log a check-in above, or connect Health Connect in Health, and a read on your day appears here.",
                color = look.dim,
                fontSize = 13.sp,
                fontFamily = look.face,
            )
        }
    }
}

@Composable
internal fun PassiveBodySignalsCard(
    state: YouTodayUiState,
    look: LookTokens,
    onOpenHealth: () -> Unit,
) {
    val t = state.healthDays.firstOrNull { it.day == state.today }
    val beat = state.liveHeartBpm?.takeIf { state.nowMs - it.second < 60_000 }
    val restLatest = HealthFill.latest(state.healthDays, state.today) { it.restingHr }
    val sleepLatest = HealthFill.latest(state.healthDays, state.today, 3) { it.sleepMin }
    val hrvLatest = HealthFill.latest(state.healthDays, state.today) { it.hrvMs }
    val exerciseLatest = HealthFill.latest(state.healthDays, state.today, 7) { d ->
        if (d.workouts > 0 || d.workoutMin > 0) d.workouts to d.workoutMin else null
    }
    val hcUnavailable = state.healthAvailable == false || state.healthAllowed == null
    val hasAnyPermission = !hcUnavailable && !state.healthAllowed.isNullOrEmpty()

    YouSurfaceCard(
        title = "Body signals · Health Connect",
        look = look,
        trailing = {
            Text("Passive", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        },
    ) {
        if (hcUnavailable) {
            Text(
                "Unavailable — Health Connect isn't available on this phone. Passive metrics are shown only when available and never guessed as 0.",
                color = look.dim,
                fontSize = 13.sp,
                fontFamily = look.face,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (beat != null) {
                    YouStat("❤️ ${beat.first}", "heart rate now (watch)", look)
                } else {
                    YouStat(
                        value = restLatest?.let { "❤️ ${it.value}" } ?: "—",
                        label = restLatest?.let { "resting heart rate · ${HealthFill.ago(it.daysAgo)}" }
                            ?: HealthFill.whyEmpty(HealthFill.Metric.RestingHr, state.healthAllowed),
                        look = look,
                        onClick = onOpenHealth.takeIf { restLatest == null },
                    )
                }
                YouStat(
                    value = t?.steps?.let { "%,d".format(it) } ?: "—",
                    label = if (t?.steps != null) "steps today"
                    else HealthFill.whyEmpty(HealthFill.Metric.Steps, state.healthAllowed).replace("steps in", "steps today in"),
                    look = look,
                    onClick = onOpenHealth.takeIf { t?.steps == null },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                YouStat(
                    value = sleepLatest?.value?.let { HealthInsights.hm(it.toInt()) } ?: "—",
                    label = sleepLatest?.let { "sleep · ${HealthFill.ago(it.daysAgo).let { s -> if (it.daysAgo <= 1) "last night" else s }}" }
                        ?: HealthFill.whyEmpty(HealthFill.Metric.Sleep, state.healthAllowed, 3),
                    look = look,
                    onClick = onOpenHealth.takeIf { sleepLatest == null },
                )
                YouStat(
                    value = hrvLatest?.let { "%.0f ms".format(it.value) } ?: "—",
                    label = hrvLatest?.let { "heart rate variability · ${HealthFill.ago(it.daysAgo)}" }
                        ?: HealthFill.whyEmpty(HealthFill.Metric.Hrv, state.healthAllowed),
                    look = look,
                    onClick = onOpenHealth.takeIf { hrvLatest == null },
                )
            }
            // Exercise overlay (shown beside logged check-in, never overwriting it)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val exVal = exerciseLatest?.value?.let { (count, min) ->
                    if (min > 0) HealthInsights.hm(min.toInt()) else "$count ${if (count == 1) "session" else "sessions"}"
                } ?: "—"
                val exLabel = exerciseLatest?.let {
                    val c = it.value.first
                    "exercise ($c ${if (c == 1) "session" else "sessions"}) · ${HealthFill.ago(it.daysAgo)}"
                } ?: HealthFill.whyEmpty(HealthFill.Metric.Exercise, state.healthAllowed)
                YouStat(exVal, exLabel, look, onClick = onOpenHealth.takeIf { exerciseLatest == null })
            }
            state.facts.filter { it.kind == NotificationFacts.Kind.Heart }.take(2).forEach { f ->
                Text("⌚ ${f.text}", color = look.fg, fontSize = 13.sp, fontFamily = look.face)
            }
            if (!hasAnyPermission) {
                Text(
                    "Shown beside your check-in only for Health Connect types you already allowed in Health.",
                    color = look.dim,
                    fontSize = 12.sp,
                    fontFamily = look.face,
                )
                FilledTonalButton(onClick = onOpenHealth, shape = RoundedCornerShape(12.dp)) {
                    Text("Open Health settings")
                }
            } else {
                TextButton(onClick = onOpenHealth) {
                    Text("All your health →", color = look.pulse)
                }
            }
        }
    }
}

@Composable
internal fun PhoneLifeCard(state: YouTodayUiState, look: LookTokens) {
    val p = state.phoneDays.firstOrNull { it.day == state.today }
    val week = state.phoneDays.filter { it.day in (state.today - 7) until state.today }
        .map { it.screenMin }.takeIf { it.isNotEmpty() }?.average()
    val notifLabel = buildString {
        append("notifications today")
        state.notificationsNormal?.let { append(" · usually ~${it.roundToInt()}") }
    }
    YouSurfaceCard("Your phone life", look = look) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            YouStat(
                value = p?.let { HealthInsights.hm(it.screenMin.toInt()) } ?: "—",
                label = "screen time today" + (week?.let { " · usually ${HealthInsights.hm(it.toInt())}" } ?: ""),
                look = look,
            )
            YouStat(
                value = state.notificationsToday?.toString() ?: "—",
                label = notifLabel,
                look = look,
            )
        }
        p?.lateMin?.takeIf { it > 0 }?.let {
            Text("${HealthInsights.hm(it.toInt())} on the phone after midnight", color = look.fg, fontSize = 13.sp, fontFamily = look.face)
        }
    }
}

@Composable
internal fun LearningCard(state: YouTodayUiState, look: LookTokens) {
    val insights = remember(state.healthDays, state.phoneDays) { HealthInsights.find(state.healthDays, state.phoneDays).take(3) }
    val loggedDays = remember(state.entries) { YouJournalMath.loggedDayCount(state.entries) }
    YouSurfaceCard("What I'm learning about you", look = look) {
        if (insights.isEmpty()) {
            Text(
                "Patterns between your sleep, heart, activity, phone use and check-ins show up here after about a week of data.",
                color = look.dim,
                fontSize = 13.sp,
                fontFamily = look.face,
            )
        }
        insights.forEach {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(it.title, color = look.fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, fontFamily = look.face)
                Text(it.text, color = look.fg.copy(alpha = 0.85f), fontSize = 13.sp, fontFamily = look.face)
            }
        }
        Text(
            "$loggedDays day${if (loggedDays == 1) "" else "s"} logged in your private journal. Nothing is sent anywhere.",
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
    }
}
