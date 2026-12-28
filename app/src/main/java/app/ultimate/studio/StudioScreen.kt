package app.ultimate.studio

import app.ultimate.core.orSay
import app.ultimate.orb.Fresh
import app.ultimate.core.glassFill
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.rounded.Layers
import app.ultimate.core.relativeTime
import app.ultimate.core.alive.FilledTonalButton
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Edit
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.LastPage
import androidx.compose.material.icons.rounded.FirstPage
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import app.ultimate.core.alive.Button
import androidx.compose.material3.ButtonDefaults
import app.ultimate.core.alive.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import app.ultimate.core.alive.FilledIconButton
import app.ultimate.core.alive.FilterChip
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.Terminal
import app.ultimate.core.formatBytes
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import app.ultimate.core.GooeyProgress

internal val Accent = Color(0xFFFFC46B)
private val ClipBorder = Color.White
private val MusicColor = Color(0xFF2E7D5B)
private val TextColor = Color(0xFF7E57C2)
private val StudioColors = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF2B1D00), secondary = Color(0xFFA5D5C9),
    background = Color(0xFF0B0B0D), surface = Color(0xFF141417), surfaceVariant = Color(0xFF232328), surfaceContainer = Color(0xFF1A1A1F),
    onBackground = Color(0xFFF2F2F4), onSurface = Color(0xFFF2F2F4), onSurfaceVariant = Color(0xFFA7A7B0), outline = Color(0xFF4A4A52),
)

/** The tool open above the toolbar. */
private enum class Panel(val title: String) { Speed("Speed"), Volume("Volume"), Filters("Filters"), Adjust("Adjust"), Move("Camera move"), Join("Between clips"), Text("Text"), Stickers("Stickers"), Captions("Captions"), Audio("Music"), Format("Format") }

private const val ON_A_CUT = "The playhead is on a cut already. Move it into a clip first."
private const val MIN_DP_PER_SECOND = 10f
private const val MAX_DP_PER_SECOND = 480f
private val TILE = 52.dp
internal val LAYER_ROW = 26.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(manager: StudioManager, onExit: () -> Unit, launched: Boolean = false) {
    val project by manager.project.collectAsStateWithLifecycle()
    val loading by manager.loading.collectAsStateWithLifecycle()
    val work by manager.work.collectAsStateWithLifecycle()
    val error by manager.error.collectAsStateWithLifecycle()
    val status by manager.status.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val context = LocalContext.current

    var playhead by rememberSaveable { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var showExport by remember { mutableStateOf(false) }
    var layerSel by rememberSaveable { mutableStateOf<String?>(null) }
    var dpPerSecond by rememberSaveable { mutableFloatStateOf(64f) }
    val pxPerMs = with(density) { dpPerSecond.dp.toPx() } / 1000f
    // A fresh visit starts at the list of films, instead of silently showing leftovers from before. Something sent here, or a film being exported, opens straight in the editor.
    var home by rememberSaveable { mutableStateOf(!launched && !manager.work.value.active) }
    var peek by remember { mutableStateOf<Long?>(null) }
    var typing by remember { mutableStateOf<TextEntry?>(null) }
    var renaming by remember { mutableStateOf(false) }
    val exportsNow by manager.exports.collectAsStateWithLifecycle()
    var finished by remember { mutableStateOf<StudioExport?>(null) }
    var wasWorking by remember { mutableStateOf(false) }
    LaunchedEffect(work.active) {
        if (work.active) wasWorking = true
        else if (wasWorking) { wasWorking = false; finished = exportsNow.firstOrNull()?.takeIf { System.currentTimeMillis() - it.createdAt < 60_000 } }
    }

    val busy = loading || work.active
    val selected = project.clips.firstOrNull { it.id == selection }
    val underPlayhead = Timeline.locate(project, playhead)
    // Android's own photo picker: a grid of the person's videos and photos, no permission needed. New clips go to the cut nearest the playhead.
    var addAt by rememberSaveable { mutableStateOf<Long?>(null) }
    val videos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { manager.addVideos(it, addAt) }
    val fresh = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { if (it.isNotEmpty()) { playhead = 0; selection = null; layerSel = null; panel = null; home = false; Fresh.did(context, "film"); manager.startWith(it) } }
    val music = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(manager::addMusic) }
    val any = androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
    val addVideos = { at: Long? -> playing = false; addAt = at; videos.launch(any) }
    if (home) {
        BackHandler { onExit() }
        MaterialTheme(colorScheme = StudioColors) {
            StudioHome(manager, busy, onExit, onNew = { fresh.launch(any) }, onOpen = { p -> manager.open(p); playhead = 0; selection = null; layerSel = null; panel = null; home = false })
        }
        return
    }

    // Keep state consistent with edits: the playhead stays inside the film, and a removed clip is no longer selected.
    LaunchedEffect(project.durationMs) { if (playhead > project.durationMs) playhead = project.durationMs }
    LaunchedEffect(project.clips.map { it.id }) { if (project.clips.none { it.id == selection }) { selection = null; if (panel != Panel.Audio && panel != Panel.Format && panel != Panel.Text && panel != Panel.Stickers) panel = null } }
    LaunchedEffect(work.active) { if (work.active) { playing = false; showExport = true } }
    if (renaming) {
        var text by remember { mutableStateOf(project.name) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renaming = false }, title = { Text("Name this film") },
            text = { androidx.compose.material3.OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton({ manager.rename(text); renaming = false }, enabled = text.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } },
        )
    }
    finished?.let { e ->
        val ctx = LocalContext.current
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { finished = null },
            icon = { Icon(Icons.Rounded.Movie, null) },
            title = { Text("Export finished") },
            text = { Text("${e.name}\n${formatBytes(e.bytes)} · ${e.width}×${e.height} · ${clock(e.durationMs)}\nSaved in Movies/Ultimate Studio.") },
            confirmButton = { TextButton({ finished = null; runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(e.uri), "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.orSay(ctx) }) { Text("Play") } },
            dismissButton = { Row {
                TextButton({ runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(e.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share video")) }.orSay(ctx) }) { Text("Share") }
                TextButton({ finished = null }) { Text("Done") }
            } },
        )
    }

    fun stop() { playing = false }
    /** Leaves the editor: back to the list of films, or out if a video was sent here from somewhere else. */
    fun leave() { stop(); if (launched) onExit() else home = true }
    fun split() {
        stop()
        // Splits the clip the playhead is on, selected or not, so there is nothing to line up first.
        if (manager.splitAt(playhead)) haptics.performHapticFeedback(HapticFeedbackType.LongPress) else manager.error.value = ON_A_CUT
    }
    fun pickLayer(id: String?) { layerSel = id; project.layers.firstOrNull { it.id == id }?.let { panel = if (it.kind == LayerKind.Text) Panel.Text else Panel.Stickers } }
    fun change(id: String, f: (StudioClip) -> StudioClip) = manager.updateClip(id, f)
    /** Tools that act on one clip use the selected clip, or the one under the playhead. */
    fun target(): StudioClip? = selected ?: underPlayhead?.first

    BackHandler {
        when {
            panel != null -> { panel = null; layerSel = null }
            selection != null -> selection = null
            else -> leave()
        }
    }

    val tool = @Composable { m: Modifier ->
        val clip = target()
        ToolPanel(panel?.title.orEmpty(), m, onDone = { panel = null; layerSel = null }) {
            when (panel) {
                Panel.Speed -> clip?.let { c -> SpeedPanel(c) { v -> stop(); change(c.id) { it.copy(speed = v) } } }
                Panel.Volume -> clip?.let { c -> VolumePanel(c, { v -> change(c.id) { it.copy(volume = v) } }) { on -> if (on) app.ultimate.orb.Fresh.did(context, "clean"); change(c.id) { it.copy(clean = on) } } }
                Panel.Filters -> clip?.let { c -> FiltersPanel(c, onChange = { f -> change(c.id, f) }, onAll = { manager.edit { p -> p.copy(clips = p.clips.map { it.copy(look = c.look, lookAmount = c.lookAmount) }) } }) }
                Panel.Adjust -> clip?.let { c -> AdjustPanel(c) { f -> stop(); change(c.id, f) } }
                Panel.Move -> clip?.let { c -> MovePanel(c) { m -> change(c.id) { it.copy(motion = m) }; playhead = Timeline.offset(project, c.id); playing = true } }
                Panel.Join -> clip?.let { c -> JoinPanel(c, onPick = { j ->
                    if (j != Join.Cut) Fresh.did(context, "transition")
                    change(c.id) { it.copy(join = j) }
                    // Play through the cut, so the choice is seen and not imagined.
                    playhead = (Timeline.offset(project, c.id) - 900).coerceAtLeast(0); playing = true
                }, onAll = { manager.edit { p -> p.copy(clips = p.clips.mapIndexed { i, x -> if (i == 0) x else x.copy(join = c.join) }) } }) }
                Panel.Text, Panel.Stickers -> LayersPanel(project, playhead, layerSel, if (panel == Panel.Text) LayerKind.Text else LayerKind.Sticker, manager, onSelect = { layerSel = it }, onType = { typing = it })
                Panel.Captions -> clip?.let { c -> CaptionsPanel(c, manager) { f -> change(c.id, f) } }
                Panel.Audio -> AudioPanel(project, playhead, manager, busy, onPick = { stop(); music.launch(arrayOf("audio/*", "video/*")) })
                Panel.Format -> FormatPanel(project, busy, manager)
                null -> Unit
            }
        }
    }

    MaterialTheme(colorScheme = StudioColors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                TopBar(project.name, status, busy, onRename = { stop(); renaming = true }, onClose = { leave() }, onExport = { stop(); showExport = true }, canExport = project.clips.isNotEmpty())
                if (loading) GooeyProgress(Modifier.fillMaxWidth().height(2.dp))

                // Preview: always on screen, at the canvas shape. On an unfolded screen the open tool sits beside it, so the picture never shrinks.
                val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
                Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                    val ratio = project.shape.ratio
                    Box(
                        Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f).clip(RoundedCornerShape(8.dp))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = project.clips.isNotEmpty() && !busy) { playing = !playing },
                    ) {
                        if (work.active) {
                            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(progress = { (work.percent ?: 0) / 100f })
                                    Text("Rendering · ${work.percent ?: 0}%", color = Color.White)
                                }
                            }
                        } else {
                            StudioPreview(
                                project, peek ?: playhead, playing,
                                onPlayhead = { playhead = it },
                                onEnded = { playing = false; playhead = project.durationMs },
                                onError = { manager.error.value = it; playing = false },
                                modifier = Modifier.fillMaxSize(),
                            )
                            // Text and stickers on top of the picture: drag the selected one to move it.
                            LayersOnPreview(
                                project, peek ?: playhead, playing, layerSel, onPick = { stop(); pickLayer(it) },
                                onChange = { l -> manager.updateLayer(l.id) { l } }, onEdit = { l -> if (l.kind == LayerKind.Text) typing = TextEntry(l.id, l.text) },
                                onNothing = { if (layerSel != null) { layerSel = null; if (panel == Panel.Text || panel == Panel.Stickers) panel = null } else playing = !playing },
                            )
                        }
                    }
                }

                if (wide && panel != null) tool(Modifier.width(340.dp).fillMaxHeight().padding(end = 12.dp, bottom = 6.dp))
                }

                Transport(
                    playhead, project.durationMs, playing, enabled = project.clips.isNotEmpty() && !busy,
                    onPlay = { if (playhead >= project.durationMs - 50) playhead = 0; playing = !playing },
                    canUndo = manager.canUndo && !busy, canRedo = manager.canRedo && !busy,
                    onUndo = { stop(); manager.undo() }, onRedo = { stop(); manager.redo() },
                )

                TimelineView(
                    project = project, playheadMs = playhead, playing = playing, pxPerMs = pxPerMs, selection = selection, enabled = !busy,
                    onScrub = { ms ->
                        playing = false
                        // Snap to clip edges when close, with a tick, so cuts can be found by feel.
                        val snapMs = (12.dp.value * density.density / pxPerMs).toLong()
                        val edge = Timeline.boundaries(project).firstOrNull { abs(it - ms) <= snapMs }
                        if (edge != null && edge != playhead) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        playhead = (edge ?: ms).coerceIn(0, project.durationMs)
                    },
                    onSelect = { id ->
                        selection = if (selection == id) null else id
                        if (selection != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (panel != null && selection == null) panel = null
                    },
                    onTrim = { updated -> stop(); peek = null; change(updated.id) { updated } },
                    // While an edge is dragged the picture shows it, but the strip stays put under the finger.
                    onPeek = { ms -> playing = false; peek = ms?.coerceIn(0, project.durationMs) },
                    onReorder = { id, index -> stop(); manager.moveTo(id, index); haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onZoom = { z -> dpPerSecond = (dpPerSecond * z).coerceIn(MIN_DP_PER_SECOND, MAX_DP_PER_SECOND) },
                    onAddVideos = { addVideos(null) },
                    onMusic = { panel = Panel.Audio },
                    onText = { id -> selection = id; panel = Panel.Captions },
                    onJoin = { id -> stop(); selection = id; panel = Panel.Join },
                    layerSel = layerSel, onLayer = { id -> stop(); if (layerSel == id) typing = project.layers.firstOrNull { it.id == id && it.kind == LayerKind.Text }?.let { TextEntry(it.id, it.text) } else pickLayer(id) },
                    onLayerTime = { l -> stop(); manager.updateLayer(l.id) { l } },
                    onAddLayer = { stop(); typing = TextEntry(null, "") },
                )

                if (!wide) AnimatedVisibility(panel != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { tool(Modifier.heightIn(max = 300.dp)) }

                error?.let { message ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            IconButton({ manager.error.value = null }) { Icon(Icons.Rounded.Close, "Dismiss", tint = MaterialTheme.colorScheme.onErrorContainer) }
                        }
                    }
                }

                // A short, dismissible guide the first few times, so nothing has to be discovered by accident.
                val tipPrefs = remember { context.getSharedPreferences("studio", android.content.Context.MODE_PRIVATE) }
                var tipOpen by remember { mutableStateOf(!tipPrefs.getBoolean("tips-seen", false)) }
                if (tipOpen && project.clips.isNotEmpty() && panel == null && selection == null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF26323A)).padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tap a clip to edit it · Tap the square on a cut for a transition · Drag text on the picture, pinch to size and turn it · Hold a clip to move it", Modifier.weight(1f), color = Color.White, fontSize = 12.sp)
                    TextButton({ tipOpen = false; tipPrefs.edit().putBoolean("tips-seen", true).apply() }) { Text("Got it") }
                }

                // Bottom toolbar: project tools, or clip tools while a clip is selected.
                val clipTools = selected != null
                Toolbar {
                    if (clipTools) {
                        val c = selected!!
                        ToolButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", !busy) { selection = null; panel = null }
                        ToolButton(Icons.Rounded.ContentCut, "Split", !busy) { split() }
                        ToolButton(Icons.Rounded.FirstPage, "Cut before", !busy) { stop(); manager.trimAt(playhead, before = true)?.let { playhead = it; haptics.performHapticFeedback(HapticFeedbackType.LongPress) } ?: run { manager.error.value = ON_A_CUT } }
                        ToolButton(Icons.Rounded.LastPage, "Cut after", !busy) { stop(); manager.trimAt(playhead, before = false)?.let { playhead = it; haptics.performHapticFeedback(HapticFeedbackType.LongPress) } ?: run { manager.error.value = ON_A_CUT } }
                        ToolButton(Icons.Rounded.Delete, "Delete", !busy) { stop(); manager.edit { p -> p.copy(clips = p.clips.filterNot { it.id == c.id }) }; selection = null; panel = null }
                        // A still has no sound and no speed, so those tools aren't offered for one.
                        if (!c.still) {
                            ToolButton(Icons.Rounded.Speed, "Speed", !busy, panel == Panel.Speed) { panel = Panel.Speed }
                            ToolButton(if (c.volume == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, "Volume", !busy, panel == Panel.Volume) { panel = Panel.Volume }
                        }
                        ToolButton(Icons.Rounded.Palette, "Filters", !busy, panel == Panel.Filters) { panel = Panel.Filters }
                        ToolButton(Icons.Rounded.Tune, "Adjust", !busy, panel == Panel.Adjust) { panel = Panel.Adjust }
                        ToolButton(Icons.Rounded.ZoomIn, "Move", !busy, panel == Panel.Move) { panel = Panel.Move }
                        if (project.clips.first().id != c.id) ToolButton(Icons.Rounded.Compare, "Transition", !busy, panel == Panel.Join) { panel = Panel.Join }
                        if (!c.still) {
                            ToolButton(Icons.Rounded.AutoFixHigh, "Cut pauses", !busy) { stop(); manager.cutSilence(c.id) }
                            ToolButton(Icons.Rounded.ClosedCaption, "Captions", !busy, panel == Panel.Captions) { panel = Panel.Captions }
                            ToolButton(Icons.Rounded.AcUnit, "Freeze", !busy) { stop(); manager.freeze(playhead) }
                        }
                        ToolButton(Icons.Rounded.ContentCopy, "Duplicate", !busy) {
                            stop(); manager.edit { p -> p.copy(clips = p.clips.flatMap { if (it.id == c.id) listOf(it, it.copy(id = UUID.randomUUID().toString(), join = Join.Cut)) else listOf(it) }) }
                        }
                        ToolButton(Icons.Rounded.ChevronLeft, "Move left", !busy && project.clips.first().id != c.id) { stop(); manager.move(c.id, -1) }
                        ToolButton(Icons.Rounded.ChevronRight, "Move right", !busy && project.clips.last().id != c.id) { stop(); manager.move(c.id, 1) }
                    } else {
                        val some = !busy && project.clips.isNotEmpty()
                        ToolButton(Icons.Rounded.Add, "Add here", !busy) { addVideos(playhead) }
                        ToolButton(Icons.Rounded.ContentCut, "Split", some) { split() }
                        ToolButton(Icons.Rounded.TextFields, "Text", some, panel == Panel.Text) { stop(); layerSel = null; if (project.layers.none { it.kind == LayerKind.Text }) typing = TextEntry(null, "") else panel = Panel.Text }
                        ToolButton(Icons.Rounded.EmojiEmotions, "Stickers", some, panel == Panel.Stickers) { stop(); layerSel = null; panel = Panel.Stickers }
                        ToolButton(Icons.Rounded.MusicNote, "Music", !busy, panel == Panel.Audio) { panel = Panel.Audio }
                        ToolButton(Icons.Rounded.ClosedCaption, "Captions", some && target()?.still != true, panel == Panel.Captions) { selection = target()?.id; panel = Panel.Captions }
                        ToolButton(Icons.Rounded.Palette, "Filters", some, panel == Panel.Filters) { selection = target()?.id; panel = Panel.Filters }
                        ToolButton(Icons.Rounded.Tune, "Adjust", some, panel == Panel.Adjust) { selection = target()?.id; panel = Panel.Adjust }
                        ToolButton(Icons.Rounded.AspectRatio, "Format", !busy, panel == Panel.Format) { panel = Panel.Format }
                    }
                }
            }
        }

        if (showExport) ExportSheet(project, manager, onDismiss = { showExport = false })
        typing?.let { entry ->
            TextEntryBar(entry, onDismiss = { typing = null }) { text ->
                if (entry.id == null) manager.addLayer(LayerKind.Text, text, playhead)?.let { layerSel = it; panel = Panel.Text } else manager.updateLayer(entry.id) { it.copy(text = text) }
                typing = null
            }
        }
    }
}

// ───────────────────────────────── chrome ─────────────────────────────────

@Composable
private fun TopBar(name: String, status: String, busy: Boolean, onRename: () -> Unit, onClose: () -> Unit, onExport: () -> Unit, canExport: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Icons.Rounded.Close, "Close this film") }
        Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled = !busy) { onRename() }.padding(horizontal = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.Edit, "Rename the film", Modifier.padding(start = 6.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Button(onExport, enabled = canExport, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 18.dp), modifier = Modifier.height(36.dp).padding(end = 8.dp)) {
            Text("Export", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Transport(at: Long, total: Long, playing: Boolean, enabled: Boolean, onPlay: () -> Unit, canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${clock(at)} / ${clock(total)}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledIconButton(onPlay, enabled = enabled, modifier = Modifier.size(44.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(28.dp))
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            IconButton(onUndo, enabled = canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo") }
            IconButton(onRedo, enabled = canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, "Redo") }
        }
    }
}

@Composable
private fun Toolbar(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp)) { content() }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.outline
        active -> Accent
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        Modifier.width(64.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToolPanel(title: String, modifier: Modifier, onDone: () -> Unit, content: @Composable () -> Unit) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                IconButton(onDone) { Icon(Icons.Rounded.Check, "Done", tint = Accent) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { content(); Spacer(Modifier.height(8.dp)) }
        }
    }
}

// ───────────────────────────────── timeline ─────────────────────────────────

/**
 * Filmstrip timeline with a fixed playhead in the middle. Scrolling moves the film under the playhead (and seeks); while playing the
 * strip follows playback. Pinch with two fingers to zoom. Tap a clip to select it; drag its white handles to trim.
 */
@Composable
private fun TimelineView(
    project: StudioProject,
    playheadMs: Long,
    playing: Boolean,
    pxPerMs: Float,
    selection: String?,
    enabled: Boolean,
    onScrub: (Long) -> Unit,
    onSelect: (String) -> Unit,
    onTrim: (StudioClip) -> Unit,
    onReorder: (String, Int) -> Unit,
    onZoom: (Float) -> Unit,
    onAddVideos: () -> Unit,
    onMusic: () -> Unit,
    onText: (String) -> Unit,
    layerSel: String? = null,
    onLayer: (String) -> Unit = {},
    onAddLayer: () -> Unit = {},
    onLayerTime: (StudioLayer) -> Unit = {},
    onJoin: (String) -> Unit = {},
    onPeek: (Long?) -> Unit = {},
) {
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    var programmatic by remember { mutableStateOf(false) }
    // A trim in progress, shown live and committed (as one undo step) when the finger lifts.
    var draft by remember { mutableStateOf<StudioClip?>(null) }
    val clips = project.clips.map { c -> if (draft?.id == c.id) draft!! else c }
    // A clip lifted by a long press, being dragged to a new place.
    var lifted by remember { mutableStateOf<Lift?>(null) }
    var boxX by remember { mutableFloatStateOf(0f) }
    val total = clips.sumOf { it.durationMs }
    // Dragging a clip's left edge: everything before it shifts by what was taken off, so the edge stays under the finger.
    val shiftPx = draft?.let { d -> project.clips.firstOrNull { it.id == d.id }?.takeIf { it.startMs != d.startMs }?.let { (it.durationMs - d.durationMs) * pxPerMs } } ?: 0f
    val rows = remember(project.layers) { Layers.rows(project) }
    val rowCount = ((rows.values.maxOrNull() ?: 0) + 1).coerceAtMost(3)
    val titled = clips.any { it.title.isNotBlank() }

    LaunchedEffect(playheadMs, pxPerMs, total) {
        val target = (playheadMs * pxPerMs).roundToInt()
        if (scroll.value != target && (!scroll.isScrollInProgress || programmatic || playing)) {
            programmatic = true
            scroll.scrollTo(target)
            programmatic = false
        }
    }
    LaunchedEffect(scroll, pxPerMs) {
        snapshotFlow { scroll.value }.collect { v -> if (!programmatic && scroll.isScrollInProgress) onScrub((v / pxPerMs).toLong()) }
    }
    // When a scroll or fling ends, settle the strip exactly under the (possibly snapped) playhead.
    val settledPlayhead by androidx.compose.runtime.rememberUpdatedState(playheadMs)
    LaunchedEffect(scroll, pxPerMs) {
        snapshotFlow { scroll.isScrollInProgress }.collect { moving ->
            val target = (settledPlayhead * pxPerMs).roundToInt()
            if (!moving && !programmatic && scroll.value != target) { programmatic = true; scroll.scrollTo(target); programmatic = false }
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().height(126.dp + LAYER_ROW * rowCount + if (titled) 26.dp else 0.dp).background(MaterialTheme.colorScheme.background)
            .onGloballyPositioned { boxX = it.positionInRoot().x }
            .pointerInput(Unit) {
                // Two fingers zoom; one finger is left to the scroll and the trim handles.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) onZoom(zoom)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val half = maxWidth / 2
        if (project.clips.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                OutlinedButton(onAddVideos, enabled = enabled, shape = RoundedCornerShape(14.dp), modifier = Modifier.height(64.dp)) {
                    Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Add videos or photos")
                }
            }
            return@BoxWithConstraints
        }
        Row(Modifier.fillMaxSize().horizontalScroll(scroll, enabled = enabled && draft == null && lifted == null)) {
            Spacer(Modifier.width(half))
            Column(Modifier.graphicsLayer { translationX = shiftPx }) {
                Ruler(total, pxPerMs)
                Spacer(Modifier.height(6.dp))
                Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    clips.forEach { c -> androidx.compose.runtime.key(c.id) {
                        ClipStrip(
                            c, pxPerMs, selected = c.id == selection, enabled = enabled,
                            onTap = { onSelect(c.id) },
                            onDrag = { d ->
                                draft = d
                                // Show the frame at the edge being dragged, on the clock of the timeline as it was when the trim began.
                                project.clips.firstOrNull { it.id == d.id }?.let { orig ->
                                    val edge = if (d.startMs != orig.startMs) d.startMs else d.endMs
                                    val into = ((edge - orig.startMs) / orig.speed).toLong().coerceIn(0, (orig.durationMs - 1).coerceAtLeast(0))
                                    onPeek(Timeline.offset(project, d.id) + into)
                                }
                            },
                            onDragEnd = { onPeek(null); draft?.let(onTrim); draft = null },
                            onLift = { rootX -> lifted = Lift(c.id, clips.indexOfFirst { it.id == c.id }, rootX - boxX) },
                            onLiftMove = { dx -> lifted = lifted?.let { it.copy(dx = it.dx + dx) } },
                            onLiftEnd = { drop ->
                                val l = lifted
                                lifted = null
                                if (drop && l != null) {
                                    val to = Timeline.reorderSlot(l.start, l.dx + l.shift, with(density) { REORDER_TILE.toPx() }, clips.size)
                                    if (to != l.start) onReorder(l.id, to)
                                }
                            },
                        )
                    } }
                    Spacer(Modifier.width(10.dp))
                    FilledIconButton(onAddVideos, enabled = enabled, modifier = Modifier.size(40.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
                        Icon(Icons.Rounded.Add, "Add at the end")
                    }
                }
                // A square on every cut: tap it to choose how one clip gives way to the next.
                if (draft == null) { var at = 0L; clips.forEachIndexed { i, c ->
                    if (i > 0) {
                        val x = with(density) { (at * pxPerMs).toDp() }; val on = c.join != Join.Cut
                        Box(Modifier.offset(x = x - 16.dp, y = (TILE - 32.dp) / 2).size(32.dp).clickable(remember { MutableInteractionSource() }, null, enabled = enabled) { onJoin(c.id) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)).background(if (on) Accent else Color.White), contentAlignment = Alignment.Center) {
                                Icon(if (on) Icons.Rounded.Compare else Icons.Rounded.Add, if (on) "Transition: ${c.join.label}" else "Add a transition", Modifier.size(14.dp), tint = Color.Black)
                            }
                        }
                    }
                    at += c.durationMs
                } }
                }
                if (titled) Spacer(Modifier.height(6.dp))
                // Titles sit under the clip they belong to.
                if (titled) Row {
                    clips.forEach { c ->
                        val w = with(density) { (c.durationMs * pxPerMs).coerceAtLeast(0f).toDp() }
                        Box(Modifier.width(w).height(20.dp).padding(end = 2.dp)) {
                            // A clip trimmed very short leaves no room for its title: text laid out in almost no width crashes.
                            if (c.title.isNotBlank() && w >= 28.dp) {
                                Text(
                                    "T  ${c.title.lineSequence().first()}", color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).background(TextColor).clickable(enabled = enabled) { onText(c.id) }.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                // The layers track: each text or sticker is a bar under the clips. Tap one, then drag it to move it or its ends to change when it shows.
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(with(density) { (total * pxPerMs).toDp() }).height(LAYER_ROW * rowCount)) {
                    if (project.layers.isEmpty()) {
                        Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).height(24.dp).clip(RoundedCornerShape(6.dp)).glassFill(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = enabled, onClick = onAddLayer).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.TextFields, null, Modifier.size(14.dp)); Spacer(Modifier.width(6.dp)); Text("Add text", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    val stops = remember(project.clips, playheadMs) { Timeline.boundaries(project) + playheadMs }
                    // The chosen bar is drawn last, so its handles are never under a neighbour.
                    project.layers.sortedBy { it.id == layerSel }.forEach { l -> androidx.compose.runtime.key(l.id) {
                        LayerBar(l, pxPerMs, total, stops, (rows[l.id] ?: 0).coerceAtMost(rowCount - 1), selected = l.id == layerSel, enabled = enabled, onTap = { onLayer(l.id) }, onTime = onLayerTime)
                    } }
                }
                Spacer(Modifier.height(4.dp))
                MusicTrack(project.music, with(density) { (total * pxPerMs).toDp() }, enabled, onMusic)
            }
            Spacer(Modifier.width(half))
        }
        // The playhead never moves; the film moves under it.
        Box(Modifier.align(Alignment.TopCenter).offset(y = 18.dp).width(2.dp).fillMaxHeight().background(Color.White))
        Box(Modifier.align(Alignment.TopCenter).offset(y = 12.dp).size(10.dp).clip(CircleShape).background(Color.White))
        lifted?.let { l -> ReorderOverlay(clips, l, constraints.maxWidth.toFloat()) { lifted = it } }
    }
}

private val REORDER_TILE = 60.dp

/** A clip being moved: where it started, where the finger went down (in timeline pixels), how far it has moved, and any auto-scroll. */
private data class Lift(val id: String, val start: Int, val anchorX: Float, val dx: Float = 0f, val shift: Float = 0f)

/**
 * While reordering, every clip becomes an equal square so long and short clips are equally easy to move. The lifted clip follows the
 * finger; the others slide apart to show where it will land; holding near an edge scrolls the row.
 */
@Composable
private fun ReorderOverlay(clips: List<StudioClip>, lift: Lift, widthPx: Float, update: (Lift) -> Unit) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val tile = with(density) { REORDER_TILE.toPx() }
    val edge = with(density) { 56.dp.toPx() }
    val current by androidx.compose.runtime.rememberUpdatedState(lift)
    val target = Timeline.reorderSlot(lift.start, lift.dx + lift.shift, tile, clips.size)
    LaunchedEffect(target) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(220)
            val l = current
            val finger = l.anchorX + l.dx
            val slot = Timeline.reorderSlot(l.start, l.dx + l.shift, tile, clips.size)
            when {
                finger < edge && slot > 0 -> update(l.copy(shift = l.shift - tile))
                finger > widthPx - edge && slot < clips.lastIndex -> update(l.copy(shift = l.shift + tile))
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f))) {
        val others = clips.filter { it.id != lift.id }
        others.forEachIndexed { k, c ->
            val slot = if (k < target) k else k + 1
            val x by androidx.compose.animation.core.animateFloatAsState(lift.anchorX - tile / 2 + (slot - lift.start) * tile - lift.shift, label = "slot")
            ReorderTile(c, Modifier.offset { IntOffset(x.roundToInt(), 0) }.align(Alignment.CenterStart), lifted = false)
        }
        clips.firstOrNull { it.id == lift.id }?.let { c ->
            ReorderTile(c, Modifier.offset { IntOffset((lift.anchorX - tile / 2 + lift.dx).roundToInt(), 0) }.align(Alignment.CenterStart), lifted = true)
        }
        Text(
            "Drag to move · release to drop", Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun ReorderTile(c: StudioClip, modifier: Modifier, lifted: Boolean) {
    val scale by androidx.compose.animation.core.animateFloatAsState(if (lifted) 1.15f else 0.92f, label = "lift")
    Box(
        modifier.size(REORDER_TILE).graphicsLayer { scaleX = scale; scaleY = scale; shadowElevation = if (lifted) 16f else 0f }
            .clip(RoundedCornerShape(8.dp)).border(if (lifted) 2.dp else 0.dp, if (lifted) Accent else Color.Transparent, RoundedCornerShape(8.dp)),
    ) {
        FrameTile(c.uri, c.startMs, c, REORDER_TILE)
    }
}

@Composable
private fun Ruler(totalMs: Long, pxPerMs: Float) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val width = with(density) { (totalMs * pxPerMs).coerceAtLeast(1f).toDp() }
    Canvas(Modifier.width(width).height(18.dp)) {
        // Pick a tick spacing that leaves room for labels at this zoom.
        val stepMs = listOf(250L, 500L, 1000L, 2000L, 5000L, 10_000L, 30_000L, 60_000L).first { it * pxPerMs >= 48.dp.toPx() / 2 }
        var t = 0L
        var i = 0
        while (t <= totalMs) {
            val x = t * pxPerMs
            val major = i % 2 == 0
            drawLine(labelColor.copy(alpha = if (major) 0.7f else 0.35f), Offset(x, size.height - if (major) 7.dp.toPx() else 4.dp.toPx()), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            if (major) {
                // Measure without limits, and only draw a label that fits: near the end there may be no room at all.
                val label = measurer.measure(rulerLabel(t), TextStyle(color = labelColor, fontSize = 9.sp))
                val lx = x + 3.dp.toPx()
                if (lx + label.size.width <= size.width) drawText(label, topLeft = Offset(lx, 0f))
            }
            t += stepMs
            i++
        }
    }
}

@Composable
private fun ClipStrip(
    c: StudioClip, pxPerMs: Float, selected: Boolean, enabled: Boolean, onTap: () -> Unit, onDrag: (StudioClip) -> Unit, onDragEnd: () -> Unit,
    onLift: (Float) -> Unit, onLiftMove: (Float) -> Unit, onLiftEnd: (Boolean) -> Unit,
) {
    var rootX by remember { mutableFloatStateOf(0f) }
    val lift by androidx.compose.runtime.rememberUpdatedState(onLift)
    val move by androidx.compose.runtime.rememberUpdatedState(onLiftMove)
    val end by androidx.compose.runtime.rememberUpdatedState(onLiftEnd)
    val density = LocalDensity.current
    val widthPx = (c.durationMs * pxPerMs).coerceAtLeast(1f)
    val width = with(density) { widthPx.toDp() }
    val tilePx = with(density) { TILE.toPx() }
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.width(width).height(TILE).clip(shape)
            .border(if (selected) 2.dp else 0.5.dp, if (selected) ClipBorder else Color.Black, shape)
            .onGloballyPositioned { rootX = it.positionInRoot().x }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { at -> lift(rootX + at.x) },
                    onDragEnd = { end(true) },
                    onDragCancel = { end(false) },
                ) { change, amount -> change.consume(); move(amount.x) }
            }
            .clickable(enabled = enabled, onClick = onTap),
    ) {
        // Filmstrip: one frame per tile, taken from where that tile sits in the source.
        Row {
            val tiles = ceil(widthPx / tilePx).toInt().coerceAtLeast(1)
            repeat(tiles) { i ->
                val sourceMs = c.startMs + ((i * tilePx / pxPerMs) * c.speed).toLong()
                FrameTile(c.uri, sourceMs.coerceAtMost(c.endMs), c)
            }
        }
        Row(Modifier.align(Alignment.BottomStart).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (c.speed != 1f) Badge("${fmtSpeed(c.speed)}×")
            if (c.still) Badge("photo") else if (c.volume == 0f) Badge("muted")
            if (c.motion != Motion.None && !c.still) Badge("moves")
            if (selected) Badge(clock(c.durationMs))
        }
        if (selected && enabled) {
            // Trims are measured from the clip as it was when the finger went down, so they do not compound while dragging.
            var base by remember { mutableStateOf<StudioClip?>(null) }
            TrimHandle(Modifier.align(Alignment.CenterStart), onStart = { base = c }, onEnd = { base = null; onDragEnd() }) { dx ->
                val b = base ?: c
                onDrag(Timeline.trimStart(b, b.startMs + (dx / pxPerMs * b.speed).toLong()))
            }
            TrimHandle(Modifier.align(Alignment.CenterEnd), atEnd = true, onStart = { base = c }, onEnd = { base = null; onDragEnd() }) { dx ->
                val b = base ?: c
                onDrag(Timeline.trimEnd(b, b.endMs + (dx / pxPerMs * b.speed).toLong()))
            }
        }
    }
}

@Composable
private fun TrimHandle(modifier: Modifier, atEnd: Boolean = false, onStart: () -> Unit, onEnd: () -> Unit, onDelta: (Float) -> Unit) {
    var accumulated by remember { mutableFloatStateOf(0f) }
    val start by androidx.compose.runtime.rememberUpdatedState(onStart)
    val end by androidx.compose.runtime.rememberUpdatedState(onEnd)
    val delta by androidx.compose.runtime.rememberUpdatedState(onDelta)
    // A wide touch area around a narrow visible handle, so the edge is easy to catch.
    Box(
        modifier.width(28.dp).fillMaxHeight()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { accumulated = 0f; start() },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                ) { change, dx ->
                    change.consume()
                    accumulated += dx
                    delta(accumulated)
                }
            },
        contentAlignment = if (atEnd) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.width(14.dp).fillMaxHeight().background(ClipBorder), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).height(18.dp).background(Color.Black.copy(alpha = 0.6f)))
        }
    }
}

@Composable
internal fun FrameTile(uri: String, atMs: Long, clip: StudioClip?, size: androidx.compose.ui.unit.Dp = TILE) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    var bitmap by remember(uri, atMs) { mutableStateOf(FrameCache.peek(uri, atMs)) }
    LaunchedEffect(uri, atMs) { if (bitmap == null) bitmap = FrameCache.frame(context, uri, atMs, sizePx) }
    Box(Modifier.size(size).background(Color(0xFF2A2A30))) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = clip?.let(::gradeFilter)) }
    }
}

@Composable
private fun Badge(text: String) = Text(
    text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 4.dp, vertical = 1.dp),
)

@Composable
private fun MusicTrack(music: StudioMusic?, width: androidx.compose.ui.unit.Dp, enabled: Boolean, onClick: () -> Unit) {
    if (music == null) {
        Row(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true).clip(RoundedCornerShape(6.dp)).glassFill(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add music", fontSize = 12.sp, maxLines = 1)
        }
    } else {
        Row(
            Modifier.width(width).height(28.dp).clip(RoundedCornerShape(6.dp)).background(MusicColor).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(14.dp), tint = Color.White)
            Spacer(Modifier.width(6.dp))
            Text("${music.name} · ${(music.volume * 100).roundToInt()}%", color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ───────────────────────────────── tool panels ─────────────────────────────────

@Composable
private fun SpeedPanel(c: StudioClip, onCommit: (Float) -> Unit) {
    var v by remember(c.id, c.speed) { mutableFloatStateOf(c.speed) }
    Text("${fmtSpeed(v)}×  ·  ${clock((((c.endMs - c.startMs) / v).toLong()))}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Slider(v, { v = (it * 20).roundToInt() / 20f }, onValueChangeFinished = { onCommit(v) }, valueRange = 0.25f..4f)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f).forEach { s -> FilterChip(c.speed == s, { onCommit(s) }, { Text("${fmtSpeed(s)}×") }) }
    }
    Text("Sound keeps its pitch.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun VolumePanel(c: StudioClip, onCommit: (Float) -> Unit, onClean: (Boolean) -> Unit) {
    var v by remember(c.id, c.volume) { mutableFloatStateOf(c.volume) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onCommit(if (c.volume == 0f) 1f else 0f) }) { Icon(if (v == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, if (v == 0f) "Unmute" else "Mute") }
        Slider(v, { v = it }, Modifier.weight(1f), onValueChangeFinished = { onCommit(v) })
        Text("${(v * 100).roundToInt()}%", Modifier.width(48.dp), style = MaterialTheme.typography.labelLarge)
    }
    if (!c.still && c.volume > 0f && app.ultimate.audio.engine.HushNets.able()) Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Take out wind and noise", style = MaterialTheme.typography.labelLarge)
            Text("Play the clip and switch it to hear the difference. Keeps voices, not music.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        app.ultimate.core.GooeySwitch(c.clean, onClean)
    }
}

@Composable
private fun AudioPanel(project: StudioProject, playhead: Long, manager: StudioManager, busy: Boolean, onPick: () -> Unit) {
    var showBeats by remember { mutableStateOf(false) }
    val m = project.music
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onPick, enabled = !busy) { Icon(Icons.Rounded.MusicNote, null); Spacer(Modifier.width(6.dp)); Text(if (m == null) "Add music" else "Replace") }
        if (m != null) TextButton({ manager.edit { it.copy(music = null) } }, enabled = !busy) { Text("Remove") }
    }
    if (m != null) {
        Text(m.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        var vol by remember(m.volume) { mutableFloatStateOf(m.volume) }
        Text("Music volume ${(vol * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(vol, { vol = it }, onValueChangeFinished = { manager.edit { it.copy(music = m.copy(volume = vol)) } }, enabled = !busy)
        var start by remember(m.startMs) { mutableFloatStateOf(m.startMs.toFloat()) }
        Text("Music starts at ${clock(start.toLong())}", style = MaterialTheme.typography.labelMedium)
        Slider(start, { start = it }, onValueChangeFinished = { manager.edit { it.copy(music = m.copy(startMs = start.toLong())) } }, valueRange = 0f..(m.durationMs - 100).toFloat().coerceAtLeast(1f), enabled = !busy)
        Text("Music loops to the length of the film.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Fade the film's sound", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0L to "No fades", 1_000L to "1 s", 2_000L to "2 s", 4_000L to "4 s").forEach { (ms, label) ->
            FilterChip(project.fadeInMs == ms && project.fadeOutMs == ms, { manager.edit { it.copy(fadeInMs = ms, fadeOutMs = ms) } }, { Text(label) }, enabled = !busy)
        }
    }
    Text("In at the start and out at the end.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton({ showBeats = !showBeats }) { Text(if (showBeats) "Hide beat tools" else "Beat tools") }
    if (showBeats) {
        var bpm by remember(project.bpm) { mutableStateOf(project.bpm.toString()) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(bpm, { bpm = it.filter(Char::isDigit).take(3) }, label = { Text("BPM") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(110.dp))
            OutlinedButton({ bpm.toIntOrNull()?.takeIf { it in 30..300 }?.let { v -> manager.edit { it.copy(bpm = v) } } }, enabled = !busy && bpm.toIntOrNull() in 30..300) { Text("Set") }
            TextButton({ manager.edit { it.copy(beatOffsetMs = playhead) } }, enabled = !busy) { Text("Beat 1 here") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            OutlinedButton({ manager.edit { Timeline.cutToBeats(it, 4) } }, enabled = !busy && project.clips.isNotEmpty()) { Text("Cut every clip to 4 beats") }
        }
        Text("Uses the BPM you enter; it does not detect beats.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun FormatPanel(project: StudioProject, busy: Boolean, manager: StudioManager) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CanvasShape.entries.forEach { shape ->
            val on = project.shape == shape
            Column(
                Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) { manager.edit { it.copy(shape = shape) } }.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(44.dp).aspectRatio(shape.ratio).border(2.dp, if (on) Accent else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(4.dp))
                Text(shape.label, style = MaterialTheme.typography.labelSmall, color = if (on) Accent else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        FilterChip(!project.fillCanvas, { manager.edit { it.copy(fillCanvas = false) } }, { Text("Fit (whole picture)") }, enabled = !busy)
        FilterChip(project.fillCanvas, { manager.edit { it.copy(fillCanvas = true) } }, { Text("Fill (crop edges)") }, enabled = !busy)
    }
}

// ───────────────────────────────── sheets ─────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSheet(project: StudioProject, manager: StudioManager, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val work by manager.work.collectAsStateWithLifecycle()
    val exports by manager.exports.collectAsStateWithLifecycle()
    val log by manager.log.lines.collectAsStateWithLifecycle()
    var details by remember { mutableStateOf(false) }
    val renameScope = androidx.compose.runtime.rememberCoroutineScope()
    var renaming by remember { mutableStateOf<String?>(null) }
    app.ultimate.core.RenameHost(exports.firstOrNull { it.id == renaming }, { it.name }, { e, typed, cb -> renameScope.launch { cb(manager.renameExport(e.id, typed)) } }) { renaming = null }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Export", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                var naming by remember { mutableStateOf(false) }
                if (naming) { var nm by remember { mutableStateOf(project.name) }
                    androidx.compose.material3.AlertDialog(onDismissRequest = { naming = false }, title = { Text("Name this film") },
                        text = { androidx.compose.material3.OutlinedTextField(nm, { nm = it }, singleLine = true, label = { Text("Name") }) },
                        confirmButton = { TextButton({ manager.rename(nm); naming = false }, enabled = nm.isNotBlank()) { Text("Save") } },
                        dismissButton = { TextButton({ naming = false }) { Text("Cancel") } }) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !work.active) { naming = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("File name: ${project.name}", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.Edit, "Rename", Modifier.padding(start = 6.dp).size(16.dp))
                }
                Text("${project.width} × ${project.height} · ${clock(project.durationMs)} · ${project.clips.size} clips · MP4, no watermark", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Text("Made for", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportPreset.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { preset ->
                                val on = preset.matches(project)
                                val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, label = "preset")
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(bg).clickable(enabled = !work.active) { manager.edit { preset.applyTo(it) } }.padding(12.dp),
                                ) {
                                    Text(preset.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(preset.blurb, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    listOf(720 to "720p", 1080 to "1080p HD").forEach { (side, label) -> FilterChip(project.shortSide == side, { manager.edit { it.copy(shortSide = side) } }, { Text(label) }, enabled = !work.active) }
                }
            }
            item {
                if (work.active) {
                    GooeyProgress(progress = { (work.percent ?: 0) / 100f }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rendering · ${work.percent ?: 0}%", Modifier.weight(1f))
                        TextButton(manager::cancelWork) { Text("Cancel") }
                    }
                } else {
                    Button({ manager.export() }, Modifier.fillMaxWidth().height(52.dp), enabled = project.clips.isNotEmpty(), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Movie, null); Spacer(Modifier.width(8.dp)); Text("Export video", fontWeight = FontWeight.Bold)
                    }
                }
                TextButton({ details = !details }) { Text(if (details) "Hide render log" else "Render log") }
                if (details) Terminal(log, work.active, startExpanded = true)
            }
            exports.firstOrNull()?.let { latest -> item { app.ultimate.core.SendTo(Uri.parse(latest.uri), "video/mp4", "studio", onSent = onDismiss) } }
            if (exports.isNotEmpty()) item { Text("Your videos", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            items(exports, key = { it.id }) { e ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${formatBytes(e.bytes)} · ${e.width}×${e.height} · ${clock(e.durationMs)}") },
                    trailingContent = {
                      Row {
                        IconButton({ renaming = e.id }) { Icon(Icons.Rounded.Edit, "Rename ${e.name}") }
                        IconButton({
                            runCatching {
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(e.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share video"))
                            }.onFailure { manager.error.value = it.message }
                        }) { Icon(Icons.Rounded.Share, "Share") }
                      }
                    },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ───────────────────────────────── helpers ─────────────────────────────────

private fun fmtSpeed(s: Float) = if (s == s.toInt().toFloat()) s.toInt().toString() else String.format(Locale.US, "%.2f", s).trimEnd('0')

private fun rulerLabel(ms: Long): String = if (ms % 1000 == 0L) String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60) else String.format(Locale.US, "%.1fs", ms / 1000f)

internal fun clock(ms: Long): String = String.format(Locale.US, "%02d:%02d.%01d", ms / 60000, ms / 1000 % 60, ms % 1000 / 100)

internal val LayerColor = Color(0xFF00897B)
