package app.ultimate.watch

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.alive.Button
import app.ultimate.core.motionOn

/** The watch app's version, and one button when there is a newer one. */
@Composable
internal fun UpdateCard(version: Pair<Long, String>?) {
    val c = LocalContext.current; val ours = remember { WatchUpdater.bundled(c) }; val status by WatchLink.updateStatus.collectAsStateWithLifecycle(); var auto by remember { mutableStateOf(WatchUpdater.auto(c)) }
    // While it installs the watch is quiet for a moment; the last step stays up rather than nothing.
    if (ours == null || (version == null && status == null)) return
    UpdateLook(version, ours, WatchStep.of(status), auto, { auto = it; WatchUpdater.setAuto(c, it) }) { WatchUpdater.start(c) }
}

@Composable
internal fun UpdateLook(version: Pair<Long, String>?, ours: Pair<Long, String>, step: WatchStep?, auto: Boolean, onAuto: (Boolean) -> Unit, onSend: () -> Unit) {
    val old = version != null && version.first < ours.first; val tooOld = version != null && version.first < 3
    val live = step != null && !(step.kind == WatchStep.Kind.Done && old)
    Surface(shape = RoundedCornerShape(24.dp), color = if (old || live) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Dial(if (live) step else null, old)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (live) step!!.title else if (old) "New version for your watch" else "Your watch is up to date", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    val about = if (live) step!!.about else if (tooOld) "Its version is too old to update from here. Use Install on my watch below once; after that it's one tap." else if (old) "${version!!.second} on the watch, ${ours.second} here" else ""
                    Text(about.ifEmpty { "Ultimate+ ${version?.second ?: ours.second}" }, style = MaterialTheme.typography.bodyMedium)
                }
            }
            val again = step?.kind == WatchStep.Kind.Failed || step?.kind == WatchStep.Kind.You
            if (old && !tooOld && (!live || again)) Button(onSend, Modifier.fillMaxWidth().height(54.dp)) { Text(if (again) "Send it again" else "Update my watch", fontSize = 17.sp) }
            if (!live || step?.kind == WatchStep.Kind.Done) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) { Text("Update it by itself", fontWeight = FontWeight.SemiBold); Text("Sends each new version when the watch is near", style = MaterialTheme.typography.bodySmall) }
                Switch(auto, onAuto, Modifier.semantics { contentDescription = "Update the watch by itself" })
            }
        }
    }
}

/** A little watch whose edge fills with how much has arrived. */
@Composable
private fun Dial(step: WatchStep?, old: Boolean) {
    val ink = MaterialTheme.colorScheme.onSurface; val bright = when (step?.kind) { WatchStep.Kind.Failed -> MaterialTheme.colorScheme.error; WatchStep.Kind.Done -> Color(0xFF3DDC97); else -> MaterialTheme.colorScheme.primary }
    val part by animateFloatAsState(step?.part ?: if (old) 0f else 1f, spring(0.8f, 90f), label = "part"); val seeking = step?.kind == WatchStep.Kind.Busy && step.part == null
    val turn = if (seeking && motionOn()) rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "t").value else 0f
    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 26.dp.toPx(); val r = 27.dp.toPx(); drawRoundRect(ink.copy(alpha = 0.22f), Offset(center.x - w / 2, 0f), Size(w, size.height), CornerRadius(8.dp.toPx())); drawCircle(Color(0xFF0C1118), r + 4.dp.toPx())
            val s = Stroke(5.dp.toPx(), cap = StrokeCap.Round); val at = Offset(center.x - r, center.y - r); drawCircle(Color.White.copy(alpha = 0.16f), r, style = s)
            if (seeking) drawArc(bright, turn - 90f, 80f, false, at, Size(r * 2, r * 2), style = s) else if (part > 0.005f) drawArc(bright, -90f, 360f * part, false, at, Size(r * 2, r * 2), style = s)
        }
        Icon(when (step?.kind) { WatchStep.Kind.You -> Icons.Rounded.TouchApp; WatchStep.Kind.Failed -> Icons.Rounded.PriorityHigh; WatchStep.Kind.Busy -> Icons.Rounded.ArrowDownward; WatchStep.Kind.Done -> Icons.Rounded.Check; null -> if (old) Icons.Rounded.ArrowDownward else Icons.Rounded.Check }, null, Modifier.size(24.dp), tint = Color.White)
    }
}
