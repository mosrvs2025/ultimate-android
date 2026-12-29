package app.ultimate.studio

import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.AssistChip
import app.ultimate.core.alive.CircularProgressIndicator
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.glassFill
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

/** The clip's look and colours for a thumbnail. The preview and export use the same numbers in the real effects. */
internal fun gradeFilter(c: StudioClip): ColorFilter? {
    val g = Grade.of(c)
    if (g.plain && g.contrast == 0f && c.brightness == 0f) return null
    // Contrast turns about the middle, as the real effect does; then the look; then exposure.
    val k = (1f + g.contrast) / (1.0001f - g.contrast)
    val rows = g.rows(); val out = FloatArray(20)
    for (i in 0..2) {
        for (j in 0..2) out[i * 5 + j] = rows[i][j] * k
        out[i * 5 + 4] = 255f * (rows[i].take(3).sum() * 0.5f * (1f - k) + rows[i][3] + c.brightness)
    }
    out[18] = 1f
    return ColorFilter.colorMatrix(ColorMatrix(out))
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun <T> Chips(options: List<T>, chosen: T, label: (T) -> String, onPick: (T) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { o -> FilterChip(o == chosen, { onPick(o) }, { Text(label(o)) }) }
}

/** A slider that follows the finger and is saved once, when it lets go: one drag is one step to undo. */
@Composable
private fun OnceSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String, onDone: (Float) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(76.dp), style = MaterialTheme.typography.labelLarge)
        Slider(v, { v = it }, Modifier.weight(1f), onValueChangeFinished = { onDone(v) }, valueRange = range)
        Text(show(v), Modifier.width(48.dp).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
    }
}

private fun signed(v: Float) = (v * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }

@Composable
internal fun FiltersPanel(c: StudioClip, onChange: ((StudioClip) -> StudioClip) -> Unit, onAll: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(c.uri, c.startMs) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(c.uri, c.startMs) { thumb = FrameCache.frame(context, c.uri, c.startMs, 240) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(Look.entries) { look ->
            val on = c.look == look
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onChange { it.copy(look = look, lookAmount = 1f) } }) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).border(if (on) 2.dp else 0.dp, if (on) Accent else Color.Transparent, RoundedCornerShape(10.dp)).glassFill(MaterialTheme.colorScheme.surfaceVariant)) {
                    thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = gradeFilter(c.copy(look = look, lookAmount = 1f))) }
                }
                Spacer(Modifier.height(4.dp))
                Text(look.label, style = MaterialTheme.typography.labelSmall, color = if (on) Accent else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    if (c.look != Look.Natural) OnceSlider("Strength", c.lookAmount, 0f..1f, { "${(it * 100).roundToInt()}%" }) { v -> onChange { it.copy(lookAmount = v) } }
    TextButton(onAll) { Text(if (c.look == Look.Natural) "Take filters off every clip" else "Use ${c.look.label} on every clip") }
}

@Composable
internal fun AdjustPanel(c: StudioClip, onChange: ((StudioClip) -> StudioClip) -> Unit) {
    OnceSlider("Brightness", c.brightness * 2f, -1f..1f, ::signed) { v -> onChange { it.copy(brightness = v / 2f) } }
    OnceSlider("Contrast", c.contrast * 2f, -1f..1f, ::signed) { v -> onChange { it.copy(contrast = v / 2f) } }
    OnceSlider("Colour", c.saturation, -1f..1f, ::signed) { v -> onChange { it.copy(saturation = v) } }
    OnceSlider("Warmth", c.warmth, -1f..1f, ::signed) { v -> onChange { it.copy(warmth = v) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ onChange { it.copy(rotation = (it.rotation + 90) % 360) } }) { Icon(Icons.Rounded.Rotate90DegreesCw, null); Spacer(Modifier.width(6.dp)); Text("Turn") }
        TextButton({ onChange { it.copy(brightness = 0f, contrast = 0f, saturation = 0f, warmth = 0f, rotation = 0) } }) { Text("Reset") }
    }
}

@Composable
internal fun MovePanel(c: StudioClip, onPick: (Motion) -> Unit) {
    Chips(Motion.entries, c.motion, Motion::label, onPick)
    Hint("A slow camera move over the whole clip. Choosing one plays it.")
}

@Composable
internal fun JoinPanel(c: StudioClip, onPick: (Join) -> Unit, onAll: () -> Unit) {
    Chips(Join.entries, c.join, Join::label, onPick)
    Hint("How the clip before gives way to this one. Choosing one plays it. The film stays the same length.")
    TextButton(onAll) { Text("Use ${c.join.label} on every cut") }
}

@Composable
internal fun CaptionsPanel(c: StudioClip, manager: StudioManager, onChange: ((StudioClip) -> StudioClip) -> Unit) {
    val captioning by manager.captioning.collectAsStateWithLifecycle()
    val project by manager.project.collectAsStateWithLifecycle()
    val busy = captioning
    if (busy != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
        Text(busy, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(manager::cancelCaptions) { Text("Stop") }
    } else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({ manager.autoCaption(listOf(c.id)) }) { Icon(Icons.Rounded.ClosedCaption, null); Spacer(Modifier.width(6.dp)); Text(if (c.captions.isEmpty()) "Write captions" else "Write them again") }
        val spoken = project.clips.filter { !it.still }
        if (spoken.size > 1) OutlinedButton({ manager.autoCaption(spoken.map { it.id }) }) { Text("Every clip") }
        if (c.captions.isNotEmpty()) TextButton({ onChange { it.copy(captions = emptyList()) } }) { Text("Clear") }
    }
    if (c.captions.isEmpty()) Hint("Listens to this clip on your phone and puts what is said on the picture, in time.")
    else Hint("${c.captions.size} captions · \"${c.captions.first().text.take(40)}…\"")
    // Titles made before text could be put anywhere stay editable here.
    if (c.title.isNotBlank()) {
        var draft by remember(c.id) { mutableStateOf(c.title) }
        LaunchedEffect(draft) { delay(500); if (draft != c.title) onChange { it.copy(title = draft) } }
        OutlinedTextField(draft, { draft = it.take(200) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("This clip's title") }, maxLines = 3)
        Chips(listOf(1, 0, 2), c.titlePosition, { listOf("Middle", "Top", "Bottom")[it] }) { v -> onChange { it.copy(titlePosition = v) } }
    }
    if (c.captions.isNotEmpty() || c.title.isNotBlank()) {
        Spacer(Modifier.height(8.dp))
        Chips(CaptionStyle.entries, c.captionStyle, CaptionStyle::label) { v -> onChange { it.copy(captionStyle = v) } }
        Swatches(c.captionColor) { v -> onChange { it.copy(captionColor = v) } }
        if (project.clips.size > 1) TextButton({ manager.edit { p -> p.copy(clips = p.clips.map { it.copy(captionStyle = c.captionStyle, captionColor = c.captionColor) }) } }) { Text("Use this style on every clip") }
    }
}

@Composable
private fun Swatches(chosen: Int, onPick: (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
    (CAPTION_COLORS + 0x111111).forEach { col ->
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF000000 or col.toLong())).border(if (chosen == col) 3.dp else 1.dp, if (chosen == col) Accent else MaterialTheme.colorScheme.outline, CircleShape).clickable { onPick(col) })
    }
}

/** Words being typed: for a new text when [id] is null, or in place of what a text says now. */
data class TextEntry(val id: String?, val text: String)

@Composable
internal fun TextEntryBar(entry: TextEntry, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    // Typed right over the film, just above the keyboard, so the picture the words are for stays in sight.
    var text by remember(entry) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(entry.text, androidx.compose.ui.text.TextRange(entry.text.length))) }
    val focus = remember { FocusRequester() }; val done = { if (text.text.isNotBlank()) onDone(text.text.trim()) }
    LaunchedEffect(entry) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClickLabel = "Cancel", onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
        Row(Modifier.fillMaxWidth().imePadding().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).pointerInput(Unit) { detectTapGestures {} }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(text, { v -> if (v.text.length <= 200) text = v }, Modifier.weight(1f).focusRequester(focus), placeholder = { Text("What should it say?") }, maxLines = 4, shape = RoundedCornerShape(16.dp))
            Button(done, enabled = text.text.isNotBlank()) { Text(if (entry.id == null) "Add" else "Save") }
        }
    }
}

/** Add, choose and style text or stickers. Where they sit is changed on the picture, and when they show on the timeline. */
@Composable
internal fun LayersPanel(project: StudioProject, playhead: Long, selected: String?, kind: LayerKind, manager: StudioManager, onSelect: (String?) -> Unit, onType: (TextEntry) -> Unit) {
    val sel = project.layers.firstOrNull { it.id == selected && (it.kind == LayerKind.Text) == (kind == LayerKind.Text) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sel == null || kind == LayerKind.Sticker) {
            if (kind == LayerKind.Text) FilledTonalButton({ onType(TextEntry(null, "")) }) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("New text") }
            else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) manager.addPicture(u, playhead)?.let(onSelect) }
                FilledTonalButton({ pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Picture") }
                Layers.STICKERS.forEach { s -> Box(Modifier.size(48.dp).clip(CircleShape).glassFill(MaterialTheme.colorScheme.surfaceVariant).clickable { manager.addLayer(LayerKind.Sticker, s, playhead)?.let(onSelect) }, contentAlignment = Alignment.Center) { Text(s, fontSize = 26.sp) } }
            }
        }
        if (sel == null) {
            project.layers.filter { (it.kind == LayerKind.Text) == (kind == LayerKind.Text) }.sortedBy { it.startMs }.forEach { l ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelect(l.id) }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${clock(l.startMs)}–${clock(l.endMs)}", style = MaterialTheme.typography.labelMedium)
                }
            }
            return@Column
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (kind == LayerKind.Text) FilledTonalButton({ onType(TextEntry(sel.id, sel.text)) }) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Change words") }
            OutlinedButton({
                manager.addLayer(sel.kind, sel.text, playhead)?.let { id -> manager.updateLayer(id) { sel.copy(id = id, startMs = it.startMs, endMs = it.endMs, fx = (sel.fx + 0.06f).coerceAtMost(1f), fy = (sel.fy + 0.06f).coerceAtMost(1f)) }; onSelect(id) }
            }) { Text("Copy") }
            TextButton({ manager.removeLayer(sel.id); onSelect(null) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
        fun set(f: (StudioLayer) -> StudioLayer) = manager.updateLayer(sel.id, f)
        if (kind == LayerKind.Text) { Chips(LayerStyle.entries, sel.style, LayerStyle::label) { v -> set { it.copy(style = v) } }; Swatches(sel.color) { v -> set { it.copy(color = v) } } }
        Text("How it comes and goes", style = MaterialTheme.typography.labelLarge)
        Chips(LayerAnim.entries, sel.anim, LayerAnim::label) { v -> set { it.copy(anim = v) } }
        OnceSlider("Size", sel.size, 0.4f..4f, { "${(it * 100).roundToInt()}%" }) { v -> set { it.copy(size = v) } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Top" to 0.18f, "Middle" to 0.5f, "Bottom" to 0.82f).forEach { (n, y) -> AssistChip({ set { it.copy(fx = 0.5f, fy = y, angle = 0f) } }, { Text(n) }) }
            AssistChip({ set { it.copy(startMs = 0, endMs = project.durationMs) } }, { Text("Whole film") })
            AssistChip({ Timeline.locate(project, playhead)?.first?.let { c -> val s = Timeline.offset(project, c.id); set { it.copy(startMs = s, endMs = s + c.durationMs) } } }, { Text("This clip") })
        }
        Hint("On the picture: drag to move, pinch to size and turn. On the timeline: drag the bar, or its ends.")
    }
}

/** One text or sticker on the timeline. Once chosen it can be dragged, and its ends pulled; it catches on cuts and on the playhead. Saved once, on letting go. */
@Composable
internal fun LayerBar(l: StudioLayer, pxPerMs: Float, total: Long, stops: List<Long>, row: Int, selected: Boolean, enabled: Boolean, onTap: () -> Unit, onTime: (StudioLayer) -> Unit) {
    val density = LocalDensity.current; val haptics = LocalHapticFeedback.current
    var draft by remember(l) { mutableStateOf<StudioLayer?>(null) }
    val now = draft ?: l
    val snapMs = with(density) { 8.dp.toPx() } / pxPerMs
    val currentStops by rememberUpdatedState(stops); val scale by rememberUpdatedState(pxPerMs); val base by rememberUpdatedState(l); val done by rememberUpdatedState(onTime)
    var caught by remember { mutableStateOf<Long?>(null) }
    fun snap(ms: Long): Long? = currentStops.minByOrNull { abs(it - ms) }?.takeIf { abs(it - ms) <= snapMs }
    fun feel(at: Long?) { if (at != null && at != caught) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); caught = at }
    fun Modifier.pull(part: Int) = pointerInput(part, selected, enabled) {
        if (!enabled || !selected) return@pointerInput
        var moved = 0f
        detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragCancel = { draft = null; caught = null }, onDragEnd = { draft?.let(done); caught = null }) { change, dx ->
            change.consume(); moved += dx
            val b = base; val by = (moved / scale).roundToLong()
            draft = when (part) {
                -1 -> { val at = b.startMs + by; val s = snap(at); feel(s); b.copy(startMs = (s ?: at).coerceIn(0, b.endMs - Layers.MIN_MS)) }
                1 -> { val at = b.endMs + by; val s = snap(at); feel(s); b.copy(endMs = (s ?: at).coerceIn(b.startMs + Layers.MIN_MS, total.coerceAtLeast(b.startMs + Layers.MIN_MS))) }
                else -> {
                    val at = b.startMs + by; val head = snap(at); val tail = snap(at + b.durationMs); feel(head ?: tail)
                    Layers.moveTo(b, head ?: tail?.minus(b.durationMs) ?: at, total)
                }
            }
        }
    }
    val x = with(density) { (now.startMs * pxPerMs).toDp() }; val w = with(density) { (now.durationMs * pxPerMs).toDp() }.coerceAtLeast(18.dp)
    val y = LAYER_ROW * row
    Box(
        Modifier.offset(x, y).width(w).height(LAYER_ROW - 2.dp).clip(RoundedCornerShape(5.dp)).background(if (selected) Accent else if (l.kind == LayerKind.Text) LayerColor else Color(0xFF7E57C2))
            .clickable(enabled = enabled, onClick = onTap).pull(0).padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(l.label, color = if (selected) Color.Black else Color.White, fontSize = 11.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
    // The handles sit outside the bar, so even a very short one can be caught by an end.
    if (selected) listOf(-1 to x - 20.dp, 1 to x + w).forEach { (part, hx) ->
        Box(Modifier.offset(hx, y).size(20.dp, LAYER_ROW - 2.dp).pull(part), contentAlignment = if (part < 0) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.width(10.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Color.White), contentAlignment = Alignment.Center) { Box(Modifier.size(2.dp, 10.dp).background(Color.Black)) }
        }
    }
}

/**
 * Text and stickers over the picture at their place in the frame. Drag one to move it (it catches on the middle lines); with one chosen,
 * two fingers anywhere on the picture size and turn it; tap it twice to change the words. Each touch is saved once, on letting go.
 */
@Composable
internal fun LayersOnPreview(project: StudioProject, playhead: Long, playing: Boolean, selected: String?, onPick: (String) -> Unit, onChange: (StudioLayer) -> Unit, onEdit: (StudioLayer) -> Unit, onNothing: () -> Unit) {
    val active = Layers.activeAt(project, playhead)
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf<StudioLayer?>(null) }
    val chosen by rememberUpdatedState(project.layers.firstOrNull { it.id == selected })
    val change by rememberUpdatedState(onChange); val nothing by rememberUpdatedState(onNothing)
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { nothing() } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var held: StudioLayer? = null
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.count { it.pressed } >= 2) chosen?.let { c ->
                            val h = held ?: c
                            held = h.copy(size = (h.size * e.calculateZoom()).coerceIn(0.4f, 4f), angle = h.angle + e.calculateRotation())
                            // Nearly level becomes level.
                            draft = held?.let { if (abs(it.angle) < 4f) it.copy(angle = 0f) else it }
                            e.changes.forEach { it.consume() }
                        } else if (held != null) e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.pressed })
                    if (held != null) { draft?.let(change); draft = null }
                }
            },
    ) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // A chosen layer that is not showing at the playhead can still be moved, so it can be placed before it plays.
        (active + project.layers.filter { it.id == selected && it !in active && !playing }).forEach { stored -> key(stored.id) {
            val l = draft?.takeIf { it.id == stored.id } ?: stored
            val on = l.id == selected && !playing
            val latest by rememberUpdatedState(stored); val pick by rememberUpdatedState(onPick); val edit by rememberUpdatedState(onEdit)
            // Still pictures show it settled, so a layer that fades in isn't invisible at the moment it is chosen.
            val pose = if (playing) LayerMoves.at(l, playhead) else LayerPose()
            val px = LayerBitmaps.textPx(w.toInt(), l); val pad = with(LocalDensity.current) { (px * 0.35f).toDp() }; val font = with(LocalDensity.current) { px.toSp() }
            val ink = Color(0xFF000000.toInt() or l.color)
            Box(
                Modifier.offset { IntOffset((l.fx * w).toInt(), ((l.fy + pose.dy) * h).toInt()) }.wrapContentSize(Alignment.TopStart, unbounded = true)
                    .graphicsLayer { translationX = -size.width / 2f; translationY = -size.height / 2f; alpha = pose.alpha * if (stored in active) 1f else 0.4f; scaleX = pose.scale; scaleY = pose.scale; rotationZ = l.angle }
                    .then(if (on) Modifier.border(2.dp, Accent, RoundedCornerShape(6.dp)) else Modifier)
                    .pointerInput(l.id) { detectTapGestures(onDoubleTap = { pick(latest.id); edit(latest) }) { pick(latest.id) } }
                    .pointerInput(l.id, w, h) {
                        var x = 0f; var y = 0f; var lined = false
                        detectDragGestures(onDragStart = { pick(latest.id); x = latest.fx; y = latest.fy }, onDragEnd = { draft?.let(change); draft = null }, onDragCancel = { draft = null }) { c, by ->
                            c.consume()
                            // The drag is measured in the layer's own turned frame; turn it back.
                            val a = Math.toRadians(latest.angle.toDouble()); val dx = (by.x * Math.cos(a) - by.y * Math.sin(a)).toFloat(); val dy = (by.x * Math.sin(a) + by.y * Math.cos(a)).toFloat()
                            x = (x + dx / w).coerceIn(0f, 1f); y = (y + dy / h).coerceIn(0f, 1f)
                            val sx = if (abs(x - 0.5f) < 0.02f) 0.5f else x; val sy = if (abs(y - 0.5f) < 0.015f) 0.5f else y
                            val now = sx == 0.5f || sy == 0.5f
                            if (now && !lined) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lined = now; draft = latest.copy(fx = sx, fy = sy)
                        }
                    }
                    .then(when { l.kind != LayerKind.Text -> Modifier; l.style == LayerStyle.Box -> Modifier.background(Color(0xB3000000), RoundedCornerShape(25)); l.style == LayerStyle.Label -> Modifier.background(ink, RoundedCornerShape(25)); else -> Modifier })
                    .padding(horizontal = if (l.kind == LayerKind.Picture) 0.dp else pad, vertical = if (l.kind == LayerKind.Picture) 0.dp else pad / 2),
            ) {
                val photo = remember(l.text, l.kind) { LayerBitmaps.picture(l)?.let { it to it.asImageBitmap() } }
                if (l.kind == LayerKind.Picture) photo?.let { (b, i) -> val (pw, ph) = LayerBitmaps.pictureSize(w.toInt(), l, b); val d = LocalDensity.current; androidx.compose.foundation.Image(i, "Picture", Modifier.size(with(d) { pw.toDp() }, with(d) { ph.toDp() })) }
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val shade = when (l.style) { LayerStyle.Outline -> Shadow(Color.Black, blurRadius = px * 0.12f); LayerStyle.Glow -> Shadow(ink, blurRadius = px * 0.5f); else -> null }
                    (if (l.kind == LayerKind.Text) l.text.lines().take(4) else listOf(l.text)).forEach { line ->
                        Text(line, fontSize = font, lineHeight = font * 1.15f, fontWeight = if (l.kind == LayerKind.Text) FontWeight.Bold else null,
                            color = if (l.kind != LayerKind.Text) Color.Unspecified else if (l.style == LayerStyle.Label) Color(LayerBitmaps.onLabel(l.color)) else ink,
                            style = TextStyle(shadow = shade.takeIf { l.kind == LayerKind.Text }), maxLines = 1, softWrap = false)
                    }
                }
            }
        } }
        draft?.let { d ->
            if (d.fx == 0.5f) Box(Modifier.align(Alignment.Center).width(1.dp).fillMaxHeight().background(Accent))
            if (d.fy == 0.5f) Box(Modifier.align(Alignment.Center).height(1.dp).fillMaxWidth().background(Accent))
        }
    }
}
