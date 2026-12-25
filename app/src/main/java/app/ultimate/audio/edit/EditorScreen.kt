package app.ultimate.audio.edit

import app.ultimate.core.orSay
import app.ultimate.core.glassFill
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import app.ultimate.core.alive.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.audio.engine.AudioEntry
import app.ultimate.audio.engine.OpusSupport
import app.ultimate.audio.model.OutFormat
import app.ultimate.core.formatBytes
import app.ultimate.core.formatDuration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Composable
fun EditorScreen(c: EditorController, recent: List<AudioEntry>, onExit: () -> Unit) {
    val state by c.state.collectAsStateWithLifecycle()
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { c.open(it) } }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { c.open(it) } }
    val openAudio = { docPicker.launch(arrayOf("audio/*", "video/*")) }
    val openVideo = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    DisposableEffect(Unit) { onDispose { c.pause() } }

    when (val p = state.phase) {
        EditorState.Phase.Empty -> EmptyScreen(recent, openAudio, openVideo, onOpen = { c.openEntry(it.id) }, onExit = onExit)
        is EditorState.Phase.Loading -> LoadingScreen(state.name, p, onCancel = c::close)
        is EditorState.Phase.Failed -> FailedScreen(p.message, openAudio, onBack = c::close)
        EditorState.Phase.Ready -> EditingScreen(c, state, openAudio)
    }
}

// ───────────────────────────── Before a file is open ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmptyScreen(recent: List<AudioEntry>, onOpenAudio: () -> Unit, onOpenVideo: () -> Unit, onOpen: (AudioEntry) -> Unit, onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val primary = MaterialTheme.colorScheme.primary; val tertiary = MaterialTheme.colorScheme.tertiary
    Scaffold(topBar = { TopAppBar(title = {}, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val n = 48; val step = size.width / n; val mid = size.height / 2
                val brush = Brush.horizontalGradient(listOf(primary, tertiary))
                // A selection window drifts across the demo wave, the way picking a part looks in the editor.
                val selA = (phase * 1.4f - 0.2f) * size.width; val selB = selA + size.width * 0.3f
                drawRoundRect(primary.copy(alpha = 0.14f), Offset(selA, 0f), Size(selB - selA, size.height), CornerRadius(12f, 12f))
                for (i in 0 until n) {
                    val x = step * (i + 0.5f)
                    val v = (0.18f + 0.8f * abs(kotlin.math.sin(i / 3.1f + phase * 6.28f)) * (0.45f + 0.55f * abs(kotlin.math.sin(i / 11f)))).coerceIn(0.06f, 1f)
                    val inSel = x in selA..selB
                    drawLine(if (inSel) brush else Brush.linearGradient(listOf(primary.copy(alpha = 0.35f), tertiary.copy(alpha = 0.35f))), Offset(x, mid - v * mid), Offset(x, mid + v * mid), step * 0.55f, StrokeCap.Round)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Audio editor", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Trim, cut out, fade, make louder, even out and take out pauses. You hear every change straight away, and your original file is never changed.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(22.dp))
            Button(onOpenAudio, Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) {
                Icon(Icons.Rounded.FolderOpen, null); Spacer(Modifier.width(10.dp)); Text("Open an audio file", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onOpenVideo, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(18.dp)) {
                Icon(Icons.Rounded.MusicNote, null); Spacer(Modifier.width(10.dp)); Text("Edit the sound of a video")
            }
            if (recent.isNotEmpty()) {
                Spacer(Modifier.height(26.dp))
                Text("Your recent audio", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                recent.take(6).forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onOpen(e) }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiniWave(e.peaks, Modifier.size(width = 56.dp, height = 32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                            Text("${formatDuration(e.durationMs)} · ${e.format.label} · ${formatBytes(e.bytes)}${if (e.edited) " · edited" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Edit", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun MiniWave(peaks: List<Float>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        if (peaks.isEmpty()) return@Canvas
        val n = 18; val step = size.width / n; val mid = size.height / 2
        for (i in 0 until n) {
            val a = i * peaks.size / n; val b = max(a + 1, (i + 1) * peaks.size / n)
            val v = (peaks.subList(a, min(b, peaks.size)).maxOrNull() ?: 0f).coerceIn(0.08f, 1f)
            drawLine(color, Offset(step * (i + 0.5f), mid - v * mid), Offset(step * (i + 0.5f), mid + v * mid), step * 0.5f, StrokeCap.Round)
        }
    }
}

@Composable
private fun LoadingScreen(name: String, p: EditorState.Phase.Loading, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    val cs = MaterialTheme.colorScheme
    val primary = cs.primary; val tertiary = cs.tertiary; val track = cs.onSurface.copy(alpha = 0.10f)
    // The fill eases toward the real progress so it glides instead of jumping between updates.
    val shown by androidx.compose.animation.core.animateFloatAsState(p.fraction.coerceIn(0f, 1f), tween(260, easing = LinearEasing), label = "fill")
    val t = rememberInfiniteTransition(label = "load")
    val shimmer by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "shimmer")
    val breathe by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "breathe")
    // Each column grows in as it arrives, so the wave rises rather than popping in.
    val heights = remember { mutableStateOf(FloatArray(0)) }
    val latest by rememberUpdatedState(p)
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            val target = latest.wave
            val cur = heights.value.let { if (it.size == target.size) it.copyOf() else FloatArray(target.size) }
            var moved = false
            for (i in cur.indices) { val d = target[i] - cur[i]; if (abs(d) > 0.002f) { cur[i] += d * 0.18f; moved = true } }
            if (moved || cur.size != heights.value.size) heights.value = cur
        }
    }
    Surface(Modifier.fillMaxSize(), color = cs.background, contentColor = cs.onBackground) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("${(shown * 100).toInt()}%", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = cs.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("Getting the sound ready", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            if (name.isNotBlank()) Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            // Drawn in its own layer so the sweep of light only lands on the bars, not the background.
            Canvas(Modifier.fillMaxWidth().height(150.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
                val h = heights.value
                val n = if (h.isNotEmpty()) h.size else EditLoad.COLUMNS
                val step = size.width / n; val mid = size.height / 2; val bar = step * 0.6f
                val lit = Brush.verticalGradient(listOf(tertiary, primary, tertiary), 0f, size.height)
                // Not yet read: a faint resting line that breathes, so it is clear it is still working.
                for (i in 0 until n) {
                    val x = step * (i + 0.5f)
                    val v = if (i < h.size) h[i] else 0f
                    if (v < 0.015f) {
                        val r = 0.03f + 0.03f * breathe * (0.5f + 0.5f * kotlin.math.sin(i * 0.7f + shimmer * 6.28f))
                        drawLine(track, Offset(x, mid - r * mid), Offset(x, mid + r * mid), bar, StrokeCap.Round)
                    } else {
                        val hv = (0.06f + 0.94f * v).coerceAtMost(1f)
                        drawLine(lit, Offset(x, mid - hv * mid), Offset(x, mid + hv * mid), bar, StrokeCap.Round)
                    }
                }
                // A soft band of light sweeps across the part that is in, like the sound being polished.
                val sx = (shimmer * 1.6f - 0.3f) * size.width
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent), sx - size.width * 0.12f, sx + size.width * 0.12f), blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                // Where each part is being read right now: a glowing head that pulses.
                val heads = if (h.isEmpty()) emptyList() else (0 until p.parts).mapNotNull { k ->
                    val from = k * n / p.parts; val to = (k + 1) * n / p.parts
                    var last = from - 1
                    for (i in from until to) if (h[i] >= 0.015f) last = i
                    if (last in from until to - 1) last + 1 else null
                }
                for (i in heads) {
                    val x = step * (i + 0.5f)
                    drawCircle(primary.copy(alpha = 0.25f + 0.25f * breathe), radius = bar * (1.6f + breathe), center = Offset(x, mid))
                    drawCircle(primary, radius = bar * 0.7f, center = Offset(x, mid))
                }
            }
            Spacer(Modifier.height(18.dp))
            // A slim bar under the wave for the exact progress.
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(track)) {
                Box(Modifier.fillMaxWidth(shown).height(6.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(primary, tertiary))))
            }
            Spacer(Modifier.height(10.dp))
            val detail = buildList {
                p.speed?.let { add("${if (it >= 10) it.toInt() else (it * 10).toInt() / 10f}× faster than playing it") }
                if (p.parts > 1) add("${p.parts} parts at once")
            }.joinToString(" · ")
            Text(detail.ifEmpty { "Reading the file" }, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(22.dp))
            OutlinedButton(onCancel, shape = RoundedCornerShape(18.dp)) { Text("Cancel") }
        }
    }
}

@Composable
private fun FailedScreen(message: String, onOpen: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Couldn't open that", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Button(onOpen) { Text("Choose another file") }
            TextButton(onBack) { Text("Back") }
        }
    }
}

// ───────────────────────────── Editing ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditingScreen(c: EditorController, s: EditorState, onOpenAnother: () -> Unit) {
    val view = LocalView.current
    val length = s.edit.length
    // What part of the timeline the big wave shows. A new length (a trim, a delete) keeps the view where it can.
    var viewStart by remember { mutableLongStateOf(0L) }
    var viewFrames by remember { mutableLongStateOf(length) }
    val minFrames = max(200L, s.rate / 10L)
    fun clampView() {
        viewFrames = viewFrames.coerceIn(min(minFrames, length), max(1L, length))
        viewStart = viewStart.coerceIn(0L, max(0L, length - viewFrames))
    }
    LaunchedEffect(length) { if (viewFrames > length || viewFrames <= 0) { viewFrames = length; viewStart = 0 }; clampView() }

    // Where the sound is right now: read every frame while playing, and the view follows it.
    var pos by remember { mutableLongStateOf(s.playhead) }
    LaunchedEffect(s.playing, s.playhead) {
        pos = s.playhead
        while (s.playing) {
            withFrameNanos { }
            pos = c.livePosition()
            if (pos > viewStart + viewFrames || pos < viewStart) { viewStart = (pos - viewFrames / 10).coerceIn(0L, max(0L, length - viewFrames)) }
        }
    }

    var saving by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    BackHandler { if (c.dirty()) leaving = true else c.close() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton({ if (c.dirty()) leaving = true else c.close() }) { Icon(Icons.Rounded.Close, "Close this file") } },
                actions = {
                    IconButton(c::undo, enabled = s.canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, s.undoLabel?.let { "Undo $it" } ?: "Undo") }
                    IconButton(c::redo, enabled = s.canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, s.redoLabel?.let { "Redo $it" } ?: "Redo") }
                    FilledTonalButton({ saving = true }, Modifier.padding(end = 8.dp)) { Icon(Icons.Rounded.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save") }
                },
            )
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                TimeHeader(pos, length, s.selection, s.rate, onClear = { c.select(null) })
                Spacer(Modifier.height(10.dp))
                WaveEditor(
                    c, s, pos, viewStart, viewFrames,
                    onView = { start, frames -> viewFrames = frames; viewStart = start; clampView() },
                    onTap = { f ->
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        s.selection?.let { sel -> if (f !in sel.start..sel.end) c.select(null) }
                        c.seek(f)
                    },
                    onSelect = c::select,
                )
                Spacer(Modifier.height(8.dp))
                Overview(c, s, pos, viewStart, viewFrames) { start -> viewStart = start; clampView() }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (s.selection == null) "Tap to place · drag to pick a part · pinch to zoom" else "Drag the handles to adjust · tap outside to clear",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton({ val f = (viewFrames / 2).coerceAtLeast(minFrames); viewStart = (pos - f / 2).coerceAtLeast(0); viewFrames = f; clampView() }) { Icon(Icons.Rounded.ZoomIn, "Zoom in") }
                    IconButton({ val f = viewFrames * 2; viewStart -= viewFrames / 2; viewFrames = f; clampView() }) { Icon(Icons.Rounded.ZoomOut, "Zoom out") }
                }
                Transport(s, onPlay = c::togglePlay, onStart = c::skipToStart, onBack5 = { c.nudge(-5000) }, onFwd5 = { c.nudge(5000) }, onLoop = c::toggleLoop)
                Spacer(Modifier.height(14.dp))
                Actions(c, s)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(c::selectAll, Modifier.weight(1f)) { Icon(Icons.Rounded.SelectAll, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pick all") }
                    OutlinedButton(c::revert, Modifier.weight(1f), enabled = s.canUndo) { Icon(Icons.Rounded.Restore, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Start over") }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Your edits are worked out as you listen; saving makes a new file in Music/Ultimate and leaves the one you opened as it was.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(96.dp))
            }
            Toast(s.toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp))
        }
    }

    if (saving || s.save !is EditorState.SaveState.Idle) SaveSheet(c, s, onDismiss = { saving = false; c.dismissSave() }, onOpenAnother = { saving = false; c.dismissSave(); c.close(); onOpenAnother() })
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Close without saving?") },
        text = { Text("Your edits haven't been saved. The original file stays as it is either way.") },
        confirmButton = { TextButton({ leaving = false; saving = true }) { Text("Save first") } },
        dismissButton = {
            Row {
                TextButton({ leaving = false; c.close() }) { Text("Discard edits") }
                TextButton({ leaving = false }) { Text("Keep editing") }
            }
        },
    )
}

@Composable
private fun TimeHeader(pos: Long, length: Long, sel: Span?, rate: Int, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
        Text(EditTime.of(pos, rate), style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Monospace), fontWeight = FontWeight.SemiBold)
        Text(" / ${EditTime.of(length, rate)}", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    AnimatedVisibility(sel != null) {
        val shown = sel ?: Span(0, 0)
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.padding(top = 6.dp)) {
            Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Picked ${EditTime.of(shown.start, rate)} – ${EditTime.of(shown.end, rate)}  ·  ${EditTime.of(shown.frames, rate)}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                IconButton(onClear, Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, "Clear the pick", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
        }
    }
}

/** The big wave: draws the view, and turns touches into taps, picks, handle drags and pinch zoom. */
@Composable
private fun WaveEditor(
    c: EditorController, s: EditorState, pos: Long, viewStart: Long, viewFrames: Long,
    onView: (start: Long, frames: Long) -> Unit, onTap: (Long) -> Unit, onSelect: (Span?) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    val head = MaterialTheme.colorScheme.onSurface
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val rulerColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val barPx = with(density) { 3.dp.toPx() }; val gapPx = with(density) { 2.dp.toPx() }
    val handlePx = with(density) { 28.dp.toPx() }
    val rulerPx = with(density) { 20.dp.toPx() }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val cols = max(1, (widthPx / (barPx + gapPx)).toInt())
    val heights = remember(s.edit, viewStart, viewFrames, cols) { EditWave.columns(s.edit, c.peaks, c.block, viewStart, viewStart + viewFrames, cols) }
    val cuts = remember(s.edit) { s.edit.cuts() }

    // The touch handler is set up once, so it reads the latest view through this.
    val latest by rememberUpdatedState(Triple(viewStart, viewFrames, s.selection))
    val length = s.edit.length
    val minFrames = max(200L, s.rate / 10L)

    Box(
        Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(22.dp)).background(bg)
            .semantics { contentDescription = "Waveform. Tap to move the playhead, drag to pick a part, pinch to zoom." }
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(length) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val (vs0, vf0, sel0) = latest
                    val w = size.width.toFloat()
                    fun frameAt(x: Float, vs: Long = latest.first, vf: Long = latest.second) = (vs + (x / w * vf).toLong()).coerceIn(0L, length)
                    fun xOf(f: Long) = (f - vs0).toFloat() / vf0 * w
                    val f0 = frameAt(down.position.x, vs0, vf0)
                    // Grabbing near a handle moves that end; anywhere else starts a new pick.
                    val handle = when {
                        sel0 == null -> 0
                        abs(down.position.x - xOf(sel0.start)) < handlePx && abs(down.position.x - xOf(sel0.start)) <= abs(down.position.x - xOf(sel0.end)) -> 1
                        abs(down.position.x - xOf(sel0.end)) < handlePx -> 2
                        else -> 0
                    }
                    val fixed = when (handle) { 1 -> sel0!!.end; 2 -> sel0!!.start; else -> f0 }
                    var dragging = false; var pinched = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            pinched = true
                            val zoom = ev.calculateZoom(); val pan = ev.calculatePan(); val cx = ev.calculateCentroid(useCurrent = true).x
                            val (vs, vf, _) = latest
                            if (zoom != 1f || pan.x != 0f) {
                                val nf = (vf / zoom).toLong().coerceIn(min(minFrames, length), max(1L, length))
                                val at = vs + (cx / w * vf).toLong()
                                val ns = at - (cx / w * nf).toLong() - (pan.x / w * nf).toLong()
                                onView(ns.coerceIn(0L, max(0L, length - nf)), nf)
                            }
                            ev.changes.forEach { it.consume() }
                            continue
                        }
                        if (pinched) continue
                        val ch = pressed[0]
                        if (!dragging && abs(ch.position.x - down.position.x) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            val f = frameAt(ch.position.x.coerceIn(0f, w))
                            onSelect(Span(min(f, fixed), max(f, fixed)))
                            ch.consume()
                        }
                    }
                    if (!dragging && !pinched) onTap(f0)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height - rulerPx; val mid = h / 2
            fun xOf(f: Long) = (f - viewStart).toFloat() / viewFrames * w
            val brush = Brush.verticalGradient(listOf(primary, tertiary, primary), 0f, h)
            val sel = s.selection
            // The picked part, under the bars.
            if (sel != null) {
                val a = xOf(sel.start).coerceIn(-10f, w + 10f); val b = xOf(sel.end).coerceIn(-10f, w + 10f)
                drawRect(primary.copy(alpha = 0.16f), Offset(a, 0f), Size(b - a, h))
            }
            val step = w / cols
            for (i in 0 until cols) {
                val x = step * (i + 0.5f)
                val f = viewStart + ((i + 0.5f) / cols * viewFrames).toLong()
                if (f >= length) break
                val v = heights[i].toDouble().pow(0.6).toFloat().coerceAtLeast(0.012f)
                val lit = if (sel != null) f in sel.start until sel.end else f <= pos
                val y = v * (mid - 6f)
                if (lit) drawLine(brush, Offset(x, mid - y), Offset(x, mid + y), barPx, StrokeCap.Round)
                else drawLine(if (sel == null) primary.copy(alpha = 0.42f) else muted, Offset(x, mid - y), Offset(x, mid + y), barPx, StrokeCap.Round)
            }
            // Where a cut joins two parts.
            cuts.forEach { f -> val x = xOf(f); if (x in 0f..w) drawLine(tertiary.copy(alpha = 0.7f), Offset(x, 0f), Offset(x, h), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))) }
            // Handles: a bar the height of the wave with a round grip at the bottom.
            if (sel != null) {
                listOf(sel.start, sel.end).forEach { f ->
                    val x = xOf(f)
                    if (x in -20f..w + 20f) {
                        drawLine(primary, Offset(x, 0f), Offset(x, h), 3f)
                        drawRoundRect(primary, Offset(x - 9f, h - 46f), Size(18f, 40f), CornerRadius(9f, 9f))
                        drawLine(Color.White.copy(alpha = 0.85f), Offset(x, h - 38f), Offset(x, h - 14f), 2f)
                    }
                }
            }
            // The playhead.
            val px = xOf(pos)
            if (px in 0f..w) {
                drawLine(head, Offset(px, 0f), Offset(px, h), 2.5f)
                drawCircle(head, 6f, Offset(px, 6f))
            }
            // The ruler: ticks at a step that leaves room for their labels.
            val secs = viewFrames.toDouble() / s.rate
            val stepS = listOf(0.05, 0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 60.0, 120.0, 300.0, 600.0, 900.0, 1800.0, 3600.0)
                .firstOrNull { it / secs * w >= 150f } ?: 7200.0
            val first = kotlin.math.ceil(viewStart.toDouble() / s.rate / stepS) * stepS
            var t = first
            val style = TextStyle(fontSize = 10.sp, color = rulerColor, fontFamily = FontFamily.Monospace)
            while (t <= (viewStart + viewFrames).toDouble() / s.rate) {
                val x = ((t * s.rate - viewStart) / viewFrames * w).toFloat()
                drawLine(rulerColor.copy(alpha = 0.5f), Offset(x, h), Offset(x, h + 6f), 1f)
                val label = rulerLabel(t, stepS)
                val m = measurer.measure(label, style)
                if (x + 3f + m.size.width < w) drawText(m, topLeft = Offset(x + 3f, h + 3f))
                t += stepS
            }
        }
    }
}

private fun rulerLabel(t: Double, step: Double): String {
    val m = (t / 60).toInt(); val sec = t - m * 60
    return if (step < 1.0) String.format(java.util.Locale.US, "%d:%04.1f", m, sec) else String.format(java.util.Locale.US, "%d:%02d", m, sec.toInt())
}

/** The whole edit, small, with the part the big wave shows; drag or tap to move around. */
@Composable
private fun Overview(c: EditorController, s: EditorState, pos: Long, viewStart: Long, viewFrames: Long, onMove: (Long) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val length = s.edit.length
    val heights = remember(s.edit) { EditWave.columns(s.edit, c.peaks, c.block, 0, length, 120) }
    val latest by rememberUpdatedState(viewFrames)
    fun moveTo(x: Float, w: Float) = onMove(((x / w) * length - latest / 2).toLong().coerceIn(0L, max(0L, length - latest)))
    Canvas(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainer)
            .pointerInput(length) {
                detectTapGestures { moveTo(it.x, size.width.toFloat()) }
            }
            .pointerInput(length) {
                detectDragGestures { change, _ -> moveTo(change.position.x, size.width.toFloat()) }
            },
    ) {
        val w = size.width; val mid = size.height / 2; val step = w / heights.size
        heights.forEachIndexed { i, v ->
            val y = v.toDouble().pow(0.6).toFloat().coerceAtLeast(0.03f) * (mid - 4f)
            drawLine(primary.copy(alpha = 0.55f), Offset(step * (i + 0.5f), mid - y), Offset(step * (i + 0.5f), mid + y), step * 0.6f, StrokeCap.Round)
        }
        if (length > 0) {
            s.selection?.let { sel -> drawRect(primary.copy(alpha = 0.18f), Offset(sel.start.toFloat() / length * w, 0f), Size(sel.frames.toFloat() / length * w, size.height)) }
            if (viewFrames < length) {
                val a = viewStart.toFloat() / length * w; val b = (viewStart + viewFrames).toFloat() / length * w
                drawRoundRect(outline, Offset(a, 1f), Size(max(6f, b - a), size.height - 2f), CornerRadius(10f, 10f), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
            }
            val px = pos.toFloat() / length * w
            drawLine(primary, Offset(px, 0f), Offset(px, size.height), 2f)
        }
    }
}

@Composable
private fun Transport(s: EditorState, onPlay: () -> Unit, onStart: () -> Unit, onBack5: () -> Unit, onFwd5: () -> Unit, onLoop: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onStart) { Icon(Icons.Rounded.SkipPrevious, "Back to the start", Modifier.size(28.dp)) }
        TextButton(onBack5) { Text("−5 s", style = MaterialTheme.typography.titleSmall) }
        val primary = MaterialTheme.colorScheme.primary; val tertiary = MaterialTheme.colorScheme.tertiary
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(Brush.linearGradient(listOf(primary, tertiary))).clickable(onClick = onPlay)
                .semantics { contentDescription = if (s.playing) "Pause" else if (s.selection != null) "Play the picked part" else "Play" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
        TextButton(onFwd5) { Text("+5 s", style = MaterialTheme.typography.titleSmall) }
        IconButton(onLoop) {
            Icon(Icons.Rounded.Repeat, if (s.loop) "Looping: on" else "Looping: off", Modifier.size(28.dp), tint = if (s.loop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
    Text(
        when {
            s.loop && s.selection != null -> "Loops the picked part"
            s.loop -> "Loops everything"
            s.selection != null -> "Play plays the picked part"
            else -> ""
        },
        Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun EditAction.icon(): ImageVector = when (this) {
    EditAction.Trim -> Icons.Rounded.ContentCut
    EditAction.Delete -> Icons.Rounded.Delete
    EditAction.FadeIn -> Icons.AutoMirrored.Rounded.TrendingUp
    EditAction.FadeOut -> Icons.AutoMirrored.Rounded.TrendingDown
    EditAction.Louder -> Icons.AutoMirrored.Rounded.VolumeUp
    EditAction.Quieter -> Icons.Rounded.VolumeDown
    EditAction.Silence -> Icons.AutoMirrored.Rounded.VolumeOff
    EditAction.Duplicate -> Icons.Rounded.ContentCopy
    EditAction.Normalize -> Icons.Rounded.AutoFixHigh
    EditAction.RemovePauses -> Icons.Rounded.Compress
}

/** What each action does, in the words shown under the grid when it is pressed without a pick. */
private fun EditAction.hint(picked: Boolean): String = when (this) {
    EditAction.Trim -> "Keeps only the picked part"
    EditAction.Delete -> "Takes the picked part out"
    EditAction.FadeIn -> if (picked) "Fades the picked part in" else "Fades in the first 3 s"
    EditAction.FadeOut -> if (picked) "Fades the picked part out" else "Fades out the last 3 s"
    EditAction.Louder -> if (picked) "Picked part 3 dB louder" else "Everything 3 dB louder"
    EditAction.Quieter -> if (picked) "Picked part 3 dB quieter" else "Everything 3 dB quieter"
    EditAction.Silence -> "Silences the picked part, keeping its length"
    EditAction.Duplicate -> "Plays the picked part twice"
    EditAction.Normalize -> "Brings the loudest moment just under the top"
    EditAction.RemovePauses -> "Shortens silences over 0.7 s"
}

@Composable
private fun Actions(c: EditorController, s: EditorState) {
    val picked = s.selection != null
    var tip by remember { mutableStateOf<String?>(null) }
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(10.dp)) {
            EditAction.entries.chunked(5).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { a ->
                        val enabled = c.can(a)
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .clickable { if (enabled) { c.apply(a); tip = null } else tip = "Drag across the wave to pick a part first · ${a.hint(picked)}" }
                                .padding(vertical = 10.dp)
                                .semantics { contentDescription = "${a.label}. ${a.hint(picked)}" },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            Box(Modifier.size(44.dp).clip(CircleShape).background(if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                                Icon(a.icon(), null, tint = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else tint, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(a.label, style = MaterialTheme.typography.labelMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), maxLines = 1)
                        }
                    }
                }
            }
            AnimatedVisibility(tip != null) {
                Text(tip.orEmpty(), Modifier.fillMaxWidth().padding(6.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    LaunchedEffect(tip) { if (tip != null) { kotlinx.coroutines.delay(3500); tip = null } }
}

@Composable
private fun Toast(text: String?, modifier: Modifier) {
    var last by remember { mutableStateOf("") }
    if (text != null) last = text
    AnimatedVisibility(text != null, modifier, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp) {
            Text(last, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge)
        }
    }
}

// ───────────────────────────── Saving ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaveSheet(c: EditorController, s: EditorState, onDismiss: () -> Unit, onOpenAnother: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var name by remember { mutableStateOf(EditNames.suggest(s.name)) }
    var format by remember { mutableStateOf(OutFormat.Mp3) }
    var kbps by remember { mutableStateOf(192) }
    val secs = s.edit.length.toDouble() / s.rate
    ModalBottomSheet(onDismissRequest = { if (s.save !is EditorState.SaveState.Saving) onDismiss() }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            when (val st = s.save) {
                is EditorState.SaveState.Saving -> {
                    Text("Saving…", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(progress = { st.fraction }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                    Spacer(Modifier.height(8.dp))
                    Text("${(st.fraction * 100).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(c::cancelSave, Modifier.align(Alignment.End)) { Text("Cancel") }
                }
                is EditorState.SaveState.Done -> {
                    val e = st.entry
                    Text("Saved", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${e.displayName} · ${formatDuration(e.durationMs)} · ${formatBytes(e.bytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("In Music/Ultimate, and in your Library.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(e.uri), e.format.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.orSay(context) }) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Play")
                        }
                        FilledTonalButton({
                            val send = Intent(Intent.ACTION_SEND).setType(e.format.mime).putExtra(Intent.EXTRA_STREAM, Uri.parse(e.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            runCatching { context.startActivity(Intent.createChooser(send, "Share")) }.orSay(context)
                        }) { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onDismiss) { Text("Keep editing") }
                        TextButton(onOpenAnother) { Text("Open another file") }
                    }
                }
                else -> {
                    Text("Save as a new file", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${EditTime.of(s.edit.length, s.rate)} long · the file you opened stays as it was", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true, suffix = { Text(".${format.ext}") })
                    Spacer(Modifier.height(14.dp))
                    Text("Format", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutFormat.entries.filter { it != OutFormat.Opus || OpusSupport.available }.forEach { f ->
                            FilterChip(format == f, { format = f }, label = { Text(f.label) })
                        }
                    }
                    Text(EditNames.formatLine(format), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (format != OutFormat.Wav) {
                        Spacer(Modifier.height(10.dp))
                        Text("Quality", style = MaterialTheme.typography.labelLarge)
                        val options = if (format == OutFormat.Opus) listOf(32, 64, 96, 128) else listOf(96, 128, 192, 256, 320)
                        if (kbps !in options) kbps = options[options.size / 2]
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            options.forEach { k -> FilterChip(kbps == k, { kbps = k }, label = { Text("$k") }) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val est = if (format == OutFormat.Wav) (secs * s.rate * s.channels * 2).toLong() else (secs * kbps * 125).toLong()
                    Text("About ${formatBytes(est)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (st is EditorState.SaveState.Failed) Text(st.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(16.dp))
                    Button({ c.save(name, format, kbps) }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp)) {
                        Icon(Icons.Rounded.Save, null); Spacer(Modifier.width(8.dp)); Text("Save", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/** Words for the save sheet, kept apart so they can be tested. */
object EditNames {
    /** "Interview.mp3" → "Interview (edited)"; an already-edited name is not edited twice. */
    fun suggest(original: String): String {
        val base = original.substringBeforeLast('.', original).trim().ifBlank { "Audio" }
        return if (base.endsWith("(edited)")) base else "$base (edited)"
    }

    fun formatLine(f: OutFormat): String = when (f) {
        OutFormat.Mp3 -> "Plays everywhere."
        OutFormat.M4a -> "AAC: a little smaller than MP3 at the same quality."
        OutFormat.Opus -> "Smallest for speech; most players handle it."
        OutFormat.Wav -> "Uncompressed and exact. Large."
    }
}
