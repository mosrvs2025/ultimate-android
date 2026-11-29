package app.ultimate.recorder

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.RecentResults
import app.ultimate.core.ShellActions
import app.ultimate.core.ToolBackButton
import app.ultimate.core.formatDuration
import app.ultimate.core.pressScale
import app.ultimate.core.GooeyTabs

private val RED = Color(0xFFE53935)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RecorderScreen(tool: RecorderTool, onExit: () -> Unit, openId: String? = null, autoStart: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(openId) }
    open?.let { id -> RecordingView(tool.manager, id) { open = null }; return }
    BackHandler(onBack = onExit)
    val m = tool.manager
    val state by m.state.collectAsStateWithLifecycle()
    val error by m.error.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var quality by rememberSaveable { mutableStateOf(RecordQuality.Voice) }
    var mic by rememberSaveable { mutableStateOf<Int?>(null) }
    val mics = androidx.compose.runtime.remember(state is RecorderManager.State.Idle) { runCatching { m.microphones() }.getOrDefault(emptyList()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) m.start(quality, mic) else m.error.value = "Recorder needs the microphone. Allow it in Settings to record." }
    val withConsent = app.ultimate.core.rememberNotificationConsent()
    val recording = state as? RecorderManager.State.Recording
    // Opened to record (from the widget, the orb or a rule): start straight away, asking for the microphone first if needed.
    androidx.compose.runtime.LaunchedEffect(autoStart) {
        if (autoStart && state is RecorderManager.State.Idle) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) withConsent { m.start(quality, mic) }
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Recorder") }, navigationIcon = { ToolBackButton(onExit) }, actions = { ShellActions() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(16.dp))
            LiveWave(recording?.levels.orEmpty(), recording?.paused == true, Modifier.fillMaxWidth().height(140.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                formatDuration(recording?.elapsedMs ?: 0), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold,
                color = if (recording != null && !recording.paused) RED else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                when {
                    state is RecorderManager.State.Saving -> "Saving…"
                    recording?.paused == true -> "Paused"
                    recording != null -> "Recording · keeps going with the screen off"
                    else -> "Tap the button to start"
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(recording != null, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                        FilledTonalIconButton(m::togglePause, Modifier.size(56.dp)) {
                            Icon(if (recording?.paused == true) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (recording?.paused == true) "Resume" else "Pause")
                        }
                    }
                }
                RecordButton(recording != null) {
                    if (recording != null) m.stop()
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) withConsent { m.start(quality, mic) }
                    else ask.launch(Manifest.permission.RECORD_AUDIO)
                }
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(recording != null, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                        FilledTonalIconButton(m::bookmark, Modifier.size(56.dp)) { Icon(Icons.Rounded.Bookmark, "Bookmark this moment") }
                    }
                }
            }
            recording?.let { r ->
                Text(buildString {
                    append(r.quality.label); append(" · "); append(r.mic)
                    if (r.bookmarks.isNotEmpty()) append(" · ${r.bookmarks.size} bookmark${if (r.bookmarks.size == 1) "" else "s"}")
                    if (r.clips > 0) append(" · distorted ${r.clips}×")
                }, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                r.warning?.let { Text(it, Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 12.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
            }
            Spacer(Modifier.height(24.dp))
            AnimatedVisibility(recording == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GooeyTabs(RecordQuality.entries.map { it.label }, RecordQuality.entries.indexOf(quality), { quality = RecordQuality.entries[it] }, scrollable = true)
                    Text(quality.blurb, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (mics.size > 2) androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        mics.forEach { c -> androidx.compose.material3.FilterChip(mic == c.id, { mic = c.id }, { Text(c.label) }) }
                    }
                    if (mics.any { it.label.startsWith("Bluetooth") }) Text("A Bluetooth headset records in call quality, and only while Android routes its microphone; if it doesn't, the phone's own is used.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center)
                }
            }
            error?.let { Text(it, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
            val notice by m.notice.collectAsStateWithLifecycle()
            notice?.let { n ->
                Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    androidx.compose.material3.TextButton({ m.notice.value = null }) { Text("OK") }
                }
            }
            Spacer(Modifier.height(20.dp))
            RecordingList(m) { open = it }
            Text(
                "Tap a recording to play it, bookmark it, tag it and transcribe it on the phone. In the Library it can also go to Video to audio to trim, clean up and convert, or to Studio as a soundtrack.",
                Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center,
            )
        }
    }
}

/** The big button: a red circle that morphs into a rounded square while recording, with a breathing halo. */
@Composable
private fun RecordButton(recording: Boolean, onClick: () -> Unit) {
    val corner by animateDpAsState(if (recording) 12.dp else 40.dp, spring(Spring.DampingRatioMediumBouncy), label = "corner")
    val inner by animateDpAsState(if (recording) 34.dp else 64.dp, spring(Spring.DampingRatioMediumBouncy), label = "inner")
    val halo by rememberInfiniteTransition(label = "halo").animateFloat(1f, 1.18f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breath")
    val ring by animateColorAsState(if (recording) RED.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant, label = "ring")
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (recording) 80.dp * halo else 80.dp).clip(CircleShape).background(ring))
        Box(Modifier.size(80.dp).pressScale(0.9f).clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable(onClickLabel = if (recording) "Stop and save" else "Record", onClick = onClick), contentAlignment = Alignment.Center) {
            Box(Modifier.size(inner).clip(RoundedCornerShape(corner)).background(RED))
        }
    }
}

/** Scrolling live levels: newest on the right, mirrored around the middle like a voice memo. */
@Composable
private fun LiveWave(levels: List<Float>, paused: Boolean, modifier: Modifier) {
    val color = if (paused) MaterialTheme.colorScheme.outline else RED
    val idle = MaterialTheme.colorScheme.surfaceVariant
    val pulse by rememberInfiniteTransition(label = "idle").animateFloat(0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Restart), label = "p")
    Canvas(modifier) {
        val bars = 80
        val slot = size.width / bars
        val w = slot * 0.6f
        val shown = levels.takeLast(bars)
        for (i in 0 until bars) {
            val v = shown.getOrNull(i - (bars - shown.size))
            val h = if (v == null) (0.03f + 0.03f * kotlin.math.sin((i / 6f + pulse * 6.28f)).let { it * it }) * size.height
            else (v.coerceAtLeast(0.03f) * size.height)
            drawRoundRect(if (v == null) idle else color, Offset(i * slot + (slot - w) / 2, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Every recording, searchable by name, tag or what was said, with favourites on their own. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RecordingList(m: RecorderManager, onOpen: (String) -> Unit) {
    val all by m.recordings.collectAsStateWithLifecycle()
    if (all.isEmpty()) return
    val app = LocalContext.current.applicationContext as app.ultimate.UltimateApp
    val transcripts by app.transcripts.all.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var favs by rememberSaveable { mutableStateOf(false) }
    val shown = androidx.compose.runtime.remember(all, query, favs, transcripts) { RecorderMath.search(all, query, favs, transcripts) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Recordings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        androidx.compose.material3.OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search names, tags and what was said") })
        androidx.compose.material3.FilterChip(favs, { favs = !favs }, { Text("Favourites only") })
        if (shown.isEmpty()) Text("Nothing matches.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        shown.take(50).forEach { r ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onOpen(r.id) }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(width = 56.dp, height = 28.dp)) {
                    val n = r.peaks.size.coerceAtLeast(1); val step = size.width / n
                    r.peaks.forEachIndexed { i, v -> val h = v.coerceAtLeast(0.06f) * size.height; drawRect(RED.copy(alpha = 0.7f), Offset(i * step, (size.height - h) / 2), Size(step.coerceAtLeast(1f), h)) }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text((if (r.favorite) "★ " else "") + r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    Text(buildString {
                        append(formatDuration(r.durationMs))
                        if (r.bookmarks.isNotEmpty()) append(" · ${r.bookmarks.size} bookmark${if (r.bookmarks.size == 1) "" else "s"}")
                        if (transcripts.containsKey(r.uri)) append(" · transcript")
                        if (r.tags.isNotEmpty()) append(" · " + r.tags.joinToString(" ") { "#$it" })
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}
