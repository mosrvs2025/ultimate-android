package app.ultimate.capture

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import app.ultimate.core.motionOn
import app.ultimate.core.orSay
import app.ultimate.home.QuickActions
import app.ultimate.recorder.RecorderManager
import app.ultimate.recorder.RecorderScreen
import app.ultimate.recorder.RecorderTool

/** Everything "Record" can mean. One place offers all three. */
enum class RecordKind(val label: String, val sub: String, val icon: ImageVector) {
    Voice("Voice", "Sound only", Icons.Rounded.KeyboardVoice),
    Video("Video", "Films with the screen off too", Icons.Rounded.Videocam),
    Screen("Screen", "What's on your phone", Icons.Rounded.PhoneAndroid);

    companion object {
        fun of(m: Mode) = if (m == Mode.Camera) Video else Screen
        /** Where the page opens: what is running comes first, then what you came for. */
        fun first(asked: RecordKind, filming: Mode?, voice: Boolean, mustBeVoice: Boolean): RecordKind = when { mustBeVoice -> Voice; filming != null -> of(filming); voice -> Voice; else -> asked }
    }
}

object Record {
    fun whole(c: Context) = (c.applicationContext as? UltimateApp)?.tools.orEmpty().any { it.id == "capture" }
    /** What a Record button opens: the choice between the three, or the voice recorder in an edition with only that. */
    fun ask(c: Context): Intent = if (whole(c)) Intent(c, RecordActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else QuickActions.open(c, "recorder", "start")
    fun voice(c: Context): Boolean = (c.applicationContext as? UltimateApp)?.recorder?.state?.value is RecorderManager.State.Recording
}

/** The Record card, over whatever is open: one tap starts it. While something records, it says what, and stops it. */
class RecordActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent {
            UltimateTheme {
                val s by Capture.state.collectAsStateWithLifecycle(); val r by (application as UltimateApp).recorder.state.collectAsStateWithLifecycle()
                var front by remember { mutableStateOf(Capture.look(this).front) }
                RecordCard(
                    running = if (s.busy) RecordKind.of(s.mode) else if (r is RecorderManager.State.Recording) RecordKind.Voice else null, front = front, clock = if (s.busy) CaptureMath.clock(s.ms) else "",
                    onFront = { front = !front; Capture.keep(this, Capture.look(this).copy(front = front)) },
                    onPick = { k ->
                        runCatching { startActivity(when (k) { RecordKind.Voice -> QuickActions.open(this, "recorder", "start"); RecordKind.Video -> Capture.begin(Mode.Camera, this); RecordKind.Screen -> Capture.begin(Mode.Screen, this) }) }.orSay(this); finish()
                    },
                    rewind = s.rewind, back = if (s.rewind) s.back else Capture.look(this).back, onRewind = { if (s.rewind) Capture.stop(this) else runCatching { startActivity(Capture.rewind(this)) }.orSay(this); finish() },
                    onStop = { if (s.busy) Capture.press(this) else (application as UltimateApp).recorder.stop(); finish() },
                    onMore = { runCatching { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "recorder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.orSay(this); finish() },
                    onClose = { finish() })
            }
        }
    }
}

@Composable
internal fun RecordCard(running: RecordKind?, front: Boolean, onFront: () -> Unit, onPick: (RecordKind) -> Unit, onStop: () -> Unit, onMore: () -> Unit, onClose: () -> Unit, clock: String = "", rewind: Boolean = false, back: Int = 30, onRewind: (() -> Unit)? = null) {
    val motion = motionOn(); val up = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { up.animateTo(1f, spring(0.72f, 380f)) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose).safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().graphicsLayer { translationY = (1f - up.value) * 160.dp.toPx(); alpha = up.value.coerceIn(0f, 1f) }.clip(RoundedCornerShape(32.dp)).background(Brush.verticalGradient(listOf(Color(0xFF1F2733), Color(0xFF0D1219))))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(32.dp)).clickable(remember { MutableInteractionSource() }, null) {}.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (running == null) "Record" else when (running) { RecordKind.Voice -> "Recording sound"; RecordKind.Video -> "Filming"; RecordKind.Screen -> if (rewind) "Rewind is on" else "Recording your screen" }, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (running != null && clock.isNotEmpty()) Text(clock, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 4.dp))
                Text(if (running == null) "Options" else "Open", color = WARM, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(CircleShape).clickable(onClick = onMore).padding(horizontal = 14.dp, vertical = 14.dp))
            }
            if (running != null) Row(Modifier.fillMaxWidth().height(64.dp).clip(CircleShape).background(REC).clickable(role = Role.Button, onClick = onStop), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(if (rewind) Icons.Rounded.Replay else Icons.Rounded.Stop, null, tint = Color(0xFF2A0907)); Text(if (rewind) "Save the last ${Rewind.says(back)}" else "Stop and save", color = Color(0xFF2A0907), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
            }
            if (running != null && rewind && onRewind != null) Text("Turn off Rewind", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onRewind).padding(horizontal = 20.dp, vertical = 14.dp))
            if (running == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RecordKind.entries.forEach { k ->
                        Column(Modifier.weight(1f).height(148.dp).clip(RoundedCornerShape(26.dp)).background(Color.White.copy(alpha = 0.07f)).clickable(role = Role.Button) { onPick(k) }.semantics(mergeDescendants = true) { contentDescription = "Record ${k.label.lowercase()}" }.padding(horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Box(Modifier.size(58.dp).clip(CircleShape).background(Brush.linearGradient(listOf(WARM, REC))), contentAlignment = Alignment.Center) { Icon(k.icon, null, tint = Color(0xFF2A0907), modifier = Modifier.size(28.dp)) }
                            Text(k.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                            Text(k.sub, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, lineHeight = 15.sp, minLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                Row(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onFront).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Cameraswitch, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
                    Text(if (front) "Video uses the front camera" else "Video uses the back camera", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                }
                if (onRewind != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.07f)).clickable(role = Role.Button, onClick = onRewind).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Replay, null, tint = WARM); Column(Modifier.padding(start = 14.dp)) { Text("Rewind", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("Save the last ${Rewind.says(back)} after it happened", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp) }
                }
            }
        }
    }
}

/** Voice, Video, Screen: the same switch on top of all three pages. */
@Composable
internal fun RecordSwitch(now: RecordKind, enabled: Boolean, pick: (RecordKind) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(5.dp)) {
    val part = maxWidth / RecordKind.entries.size; val x by animateDpAsState(part * now.ordinal, spring(0.72f, 420f), label = "kind")
    Box(Modifier.offset(x = x).width(part).fillMaxHeight().clip(CircleShape).background(Brush.linearGradient(listOf(WARM, REC))))
    Row(Modifier.fillMaxSize()) { RecordKind.entries.forEach { k ->
        val ink by animateColorAsState(if (k == now) Color(0xFF2A0907) else MaterialTheme.colorScheme.onSurface, label = "ink")
        Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).selectable(k == now, enabled, Role.Tab) { pick(k) }, contentAlignment = Alignment.Center) { Text(k.label, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
    } }
}

/** One page for all of it, whichever tool you came through. */
@Composable
internal fun RecordHub(recorder: RecorderTool, onExit: () -> Unit, launch: ToolLaunch, asked: RecordKind) {
    val c = LocalContext.current; val whole = remember { Record.whole(c) }
    fun voiceOnly() = launch.openItemId != null || launch.source == "start"
    var kind by rememberSaveable { mutableStateOf(RecordKind.first(asked, Capture.state.value.takeIf { it.busy }?.mode, Record.voice(c), !whole || voiceOnly())) }
    // Asked for something else while the page is already open.
    var last by remember { mutableStateOf(launch) }
    LaunchedEffect(launch) { if (launch !== last) { last = launch; kind = RecordKind.first(asked, Capture.state.value.takeIf { it.busy }?.mode, Record.voice(c), !whole || voiceOnly()) } }
    if (kind == RecordKind.Voice) RecorderScreen(recorder, onExit, launch.openItemId, launch = launch, autoStart = (launch.source == "start" && !launch.consumed).also { if (it) launch.consumed = true }, onKind = if (whole) ({ kind = it }) else null)
    else CaptureScreen(onExit, if (kind == RecordKind.Video) Mode.Camera else Mode.Screen) { kind = it }
}
