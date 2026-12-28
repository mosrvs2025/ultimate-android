package app.ultimate.capture

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.MainActivity
import app.ultimate.core.motionOn
import app.ultimate.core.orSay

/** "Recording your screen" and how long, with Stop beside it, for as long as something is recording. Home and the shade show it, so you never have to wonder. */
@Composable
fun RecordingLine(ink: Color, face: FontFamily, modifier: Modifier = Modifier, before: () -> Unit = {}) {
    val now by Capture.state.collectAsStateWithLifecycle(); val c = LocalContext.current; val motion = motionOn()
    // What it said last stays while it folds away.
    var last by remember { mutableStateOf(now) }; if (now.busy) last = now
    AnimatedVisibility(now.busy, enter = if (motion) expandVertically(spring(0.75f, 400f)) + fadeIn() else fadeIn(tween(0)), exit = if (motion) shrinkVertically() + fadeOut() else fadeOut(tween(0))) {
        RecordingPill(if (now.busy) now else last, ink, face, modifier, onOpen = {
            before(); runCatching { c.startActivity(Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "capture").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.orSay(c)
        }) { Capture.press(c, tidy = last.mode == Mode.Screen) }
    }
}

@Composable
internal fun RecordingPill(s: CaptureState, ink: Color, face: FontFamily, modifier: Modifier = Modifier, onOpen: () -> Unit = {}, onStop: () -> Unit = {}) {
    val what = when (s.phase) { Phase.Saving -> "Saving"; Phase.Count -> "Starting"; Phase.Paused -> "Paused"; else -> if (s.rewind) "Rewind is on" else if (s.mode == Mode.Screen) "Recording your screen" else "Filming" }
    val beat = if (motionOn() && s.phase == Phase.Rolling) rememberInfiniteTransition(label = "rec").animateFloat(1f, 0.35f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "rec") else null
    Row(modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(min = 52.dp).clip(CircleShape).background(REC.copy(alpha = 0.16f)).border(1.dp, REC.copy(alpha = 0.45f), CircleShape)
        .clickable(role = Role.Button, onClickLabel = "Open the recorder", onClick = onOpen).padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).graphicsLayer { alpha = beat?.value ?: 1f }.background(REC, CircleShape))
        Text(what, color = ink, fontSize = 15.sp, fontFamily = face, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
        if (s.phase == Phase.Rolling || s.phase == Phase.Paused) {
            if (!s.rewind) Text(CaptureMath.clock(s.ms), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = face, modifier = Modifier.padding(horizontal = 12.dp))
            Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).background(REC).clickable(role = Role.Button, onClick = onStop).semantics { contentDescription = if (s.rewind) "Save the last ${Rewind.says(s.back)}" else "Stop and save" }.padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (s.rewind) Icons.Rounded.Replay else Icons.Rounded.Stop, null, tint = Color(0xFF2A0907), modifier = Modifier.size(20.dp)); Text(if (s.rewind) "Save last ${if (s.back < 60) "${s.back} s" else "${s.back / 60} min"}" else "Stop", color = Color(0xFF2A0907), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}
