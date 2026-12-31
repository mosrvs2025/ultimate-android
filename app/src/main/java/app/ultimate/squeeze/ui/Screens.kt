package app.ultimate.squeeze.ui

import app.ultimate.core.glassFill
import androidx.compose.material.icons.rounded.Edit
import kotlinx.coroutines.launch
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import app.ultimate.core.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import app.ultimate.core.RecentResults
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import app.ultimate.UltimateApp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VisibilityOff
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import androidx.compose.material3.CardDefaults
import app.ultimate.core.alive.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.ultimate.squeeze.model.Planner
import app.ultimate.squeeze.model.CropShape
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.squeeze.engine.Item
import app.ultimate.squeeze.engine.QueueState
import app.ultimate.squeeze.engine.Status
import app.ultimate.squeeze.model.Codec
import app.ultimate.squeeze.model.LibraryEntry
import app.ultimate.squeeze.model.CodecChoice
import app.ultimate.squeeze.model.Mode
import app.ultimate.squeeze.model.Plan
import app.ultimate.squeeze.model.Preset
import app.ultimate.squeeze.model.Settings
import app.ultimate.squeeze.model.SizeTargets
import app.ultimate.squeeze.model.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun SqueezeScreen(c: SqueezeController, onExit: () -> Unit, launch: ToolLaunch, tool: app.ultimate.core.Tool) {
    val queue by c.queue.collectAsStateWithLifecycle()
    val entries by c.entries.collectAsStateWithLifecycle()
    val probing by c.isProbing.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val library by c.library.collectAsStateWithLifecycle()
    val detailId by c.detailId.collectAsStateWithLifecycle()
    val detail = library.firstOrNull { it.id == detailId }
    val withConsent = rememberNotificationConsent()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { c.add(it) }
    val onPick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }

    LaunchedEffect(launch) {
        if (!launch.consumed) {
            launch.consumed = true
            if (launch.uris.isNotEmpty()) c.add(launch.uris)
            if (launch.source == "discord") c.update { it.copy(mode = Mode.TargetSize, targetMb = app.ultimate.squeeze.model.SizeTargets.DISCORD_MB) }
            launch.openItemId?.let { c.openDetail(it, fromLibrary = true) }
        }
    }

    when {
        detail != null -> DetailScreen(
            entry = detail, beforeFile = c.frameFile(detail.id, before = true), afterFile = c.frameFile(detail.id, before = false), clipFile = c.clipFile(detail.id),
            onBack = { c.closeDetail(onExit) }, onRemove = { deleteFile -> c.removeFromLibrary(detail.id, deleteFile) },
        )
        entries.isNotEmpty() || probing -> ConfigureScreen(
            adding = queue.active, entries = entries, probing = probing, settings = settings, hevc = c.capabilities.hevc, av1 = c.capabilities.av1,
            onChange = c::update, onAdd = onPick, onRemove = c::remove, onBack = c::clear, onStart = { withConsent { c.start() } },
        )
        queue.jobs.isNotEmpty() -> RunScreen(queue, library, c, onAdd = onPick, onCancel = c::cancel, onDone = c::dismissResults, onOpen = { c.openDetail(it) })
        else -> HomeScreen(tool, onPick, onExit, onOpen = { c.openDetail(it.id) })
    }
}

// ───────────────────────────── Home ─────────────────────────────

@Composable
private fun HomeScreen(tool: app.ultimate.core.Tool, onPick: () -> Unit, onExit: () -> Unit, onOpen: (app.ultimate.core.LibraryItem) -> Unit) {
    BackHandler(onBack = onExit)
    val recents by tool.library.collectAsStateWithLifecycle()
    Scaffold(topBar = { BackBar(onExit) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (recents.isEmpty()) Spacer(Modifier.height(72.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Compress, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Squeeze", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Shrink videos to a fraction of the size.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onPick, Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(10.dp))
                Text("Choose videos", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(20.dp))
            if (recents.isEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Fact(Icons.Rounded.Block, "No ads")
                    Fact(Icons.Rounded.CloudOff, "Works offline")
                    Fact(Icons.Rounded.VisibilityOff, "No tracking")
                }
            } else {
                RecentResults(tool, "Recent squeezes", onOpenOwn = onOpen, limit = 6)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Fact(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─────────────────────────── Configure ──────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigureScreen(
    adding: Boolean,
    entries: List<Entry>,
    probing: Boolean,
    settings: Settings,
    hevc: Boolean,
    av1: Boolean,
    onChange: ((Settings) -> Settings) -> Unit,
    onAdd: () -> Unit,
    onRemove: (Uri) -> Unit,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val ready = entries.filter { it.plan != null }
    val before = ready.sumOf { it.probed.source!!.sizeBytes }
    val after = ready.sumOf { it.plan!!.estimatedBytes }
    val toEncode = ready.count { it.plan!!.skipReason == null }
    var advanced by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (entries.size == 1) "1 video" else "${entries.size} videos") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = { IconButton(onAdd) { Icon(Icons.Rounded.Add, "Add videos") } },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button(
                    onClick = onStart,
                    enabled = toEncode > 0 && !probing,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).height(52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        when {
                            probing -> "Reading videos…"
                            toEncode == 0 -> "Nothing to compress"
                            adding -> "Add to queue ($toEncode)"
                            toEncode == 1 -> if (settings.edits) "Save video" else "Compress video"
                            else -> if (settings.edits) "Save $toEncode videos" else "Compress $toEncode videos"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { EstimateCard(before, after, ready.isNotEmpty(), settings.mode == Mode.Preset && settings.preset == Preset.Smart) }
            item { ModeSection(settings, entries, onChange) }
            item { EditSection(settings, onChange) }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth().animateContentSize(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("Advanced", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        IconButton({ advanced = !advanced }) { Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "Toggle advanced") }
                    }
                    AnimatedVisibility(advanced) { AdvancedSection(settings, hevc, av1, onChange) }
                }
            }
            items(entries, key = { it.probed.uri.toString() }) { VideoRow(it, settings.mode == Mode.Preset && settings.preset == Preset.Smart, onRemove = { onRemove(it.probed.uri) }) }
            if (probing) item { Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) } }
        }
    }
}

@Composable
private fun EstimateCard(before: Long, after: Long, show: Boolean, smart: Boolean) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.fillMaxWidth().padding(24.dp)) {
            Text("Estimated result", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(4.dp))
            if (!show) {
                Text("…", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                return@Column
            }
            Column {
                Text((if (smart) "Under " else "≈ ") + formatBytes(after), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("from ${formatBytes(before)}", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(14.dp))
            GooeyProgress(
                progress = { if (before > 0) (after.toFloat() / before).coerceIn(0.02f, 1f) else 1f },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f),
                live = false,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (after > before) "About ${((after - before) * 100.0 / before.coerceAtLeast(1L)).roundToInt()}% larger than the original. Real size varies with how busy the footage is."
                else if (smart) "Saves at least about ${percentSaved(before, after)}%. How much more depends on the video, and it finds that out first."
                else "Saves about ${percentSaved(before, after)}%. Real size varies with how busy the footage is.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun ModeSection(settings: Settings, entries: List<Entry>, onChange: ((Settings) -> Settings) -> Unit) {
    data class Choice(val label: String, val mode: Mode, val preset: Preset?)
    val choices = listOf(
        Choice("Smart", Mode.Preset, Preset.Smart),
        Choice("Balanced", Mode.Preset, Preset.Balanced),
        Choice("Small", Mode.Preset, Preset.Small),
        Choice("Tiny", Mode.Preset, Preset.Tiny),
        Choice("Target size", Mode.TargetSize, null),
        Choice("Manual", Mode.Exact, null),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val picked = choices.indexOfFirst { c -> if (c.preset == null) settings.mode == c.mode else settings.mode == Mode.Preset && settings.preset == c.preset }
        GooeyTabs(choices.map { it.label }, picked, { i -> val c = choices[i]; onChange { s -> if (c.preset != null) s.copy(mode = Mode.Preset, preset = c.preset) else s.copy(mode = c.mode) } }, scrollable = choices.size > 4)
        when (settings.mode) {
            Mode.Preset -> Text(settings.preset.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Mode.TargetSize -> TargetSizeControls(settings, entries, onChange)
            Mode.Exact -> ExactControls(settings, onChange)
        }
    }
}

@Composable
private fun TargetSizeControls(settings: Settings, entries: List<Entry>, onChange: ((Settings) -> Settings) -> Unit) {
    val largestMb = max(2, ((entries.maxOfOrNull { it.probed.sizeBytes } ?: 100_000_000L) / 1_000_000L).toInt())
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Aim for a file under ${settings.targetMb} MB", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = settings.targetMb.toFloat().coerceIn(1f, largestMb.toFloat()),
            onValueChange = { v -> onChange { it.copy(targetMb = v.roundToInt().coerceAtLeast(1)) } },
            valueRange = 1f..largestMb.toFloat(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SizeTargets.chips.forEach { (mb, label) ->
                FilterChip(selected = settings.targetMb == mb, onClick = { onChange { it.copy(targetMb = mb) } }, label = { Text(label) })
            }
        }
        Text(
            "Squeeze lowers frame rate and resolution as needed so the picture stays clean instead of blocky.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Exact bitrate and resolution, for when a platform or player demands specific numbers. */
@Composable
private fun ExactControls(settings: Settings, onChange: ((Settings) -> Settings) -> Unit) {
    var kbpsText by remember { mutableStateOf(settings.exactKbps.toString()) }
    var sideText by remember { mutableStateOf(settings.exactShortSide?.takeIf { it !in Planner.EXACT_SIDES }?.toString().orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("Video bitrate · more kbps keeps more detail")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = kbpsText, singleLine = true, modifier = Modifier.width(140.dp), suffix = { Text("kbps") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                onValueChange = { t -> kbpsText = t.filter(Char::isDigit).take(6); kbpsText.toIntOrNull()?.let { v -> onChange { it.copy(exactKbps = v.coerceIn(Planner.MIN_EXACT_KBPS, Planner.MAX_EXACT_KBPS)) } } },
            )
            Spacer(Modifier.width(8.dp))
            ChipRow {
                listOf(1000, 2500, 5000, 8000).forEach { k ->
                    FilterChip(selected = settings.exactKbps == k, onClick = { kbpsText = k.toString(); onChange { it.copy(exactKbps = k) } }, label = { Text("${k / 1000.0}".removeSuffix(".0") + "M") })
                }
            }
        }
        Label("Resolution (short side)")
        ChipRow {
            FilterChip(selected = settings.exactShortSide == null, onClick = { sideText = ""; onChange { it.copy(exactShortSide = null) } }, label = { Text("Original") })
            Planner.EXACT_SIDES.forEach { side ->
                FilterChip(selected = settings.exactShortSide == side, onClick = { sideText = ""; onChange { it.copy(exactShortSide = side) } }, label = { Text("${side}p") })
            }
        }
        OutlinedTextField(
            value = sideText, singleLine = true, modifier = Modifier.width(200.dp), label = { Text("Custom") }, suffix = { Text("px") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            onValueChange = { t -> sideText = t.filter(Char::isDigit).take(4); sideText.toIntOrNull()?.takeIf { it in 96..4320 }?.let { v -> onChange { it.copy(exactShortSide = v / 2 * 2) } } },
        )
        TextButton({ onChange { it.copy(mode = Mode.Preset, preset = Preset.Balanced) } }) {
            Text("Return to Balanced")
        }
        Text(
            "Higher bitrates can make files larger. Resolution sets the shorter edge. Use Target size for an upload limit.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Crop and speed: edits that are wanted even when the file does not get smaller. */
@Composable
private fun EditSection(settings: Settings, onChange: ((Settings) -> Settings) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("Crop")
            ChipRow {
                CropShape.entries.forEach { c -> FilterChip(selected = settings.crop == c, onClick = { onChange { it.copy(crop = c, cropOffset = 0f) } }, label = { Text(c.label) }) }
            }
            if (settings.crop != CropShape.Original) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Start", style = MaterialTheme.typography.labelMedium)
                    Slider(settings.cropOffset, { v -> onChange { it.copy(cropOffset = v) } }, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = -1f..1f)
                    Text("End", style = MaterialTheme.typography.labelMedium)
                }
            }
            Label("Speed")
            ChipRow {
                Planner.SPEEDS.forEach { x ->
                    FilterChip(selected = settings.speed == x, onClick = { onChange { it.copy(speed = x) } }, label = { Text(if (x == 1f) "Normal" else "${x}×".replace(".0×", "×")) })
                }
            }
            Text(
                if (settings.crop != CropShape.Original || settings.speed != 1f) "Slide the crop towards the start or end of the frame (left/right, or top/bottom). Sound keeps its pitch when the speed changes."
                else "To add music or put several clips into one video, use Studio.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdvancedSection(settings: Settings, hevc: Boolean, av1: Boolean, onChange: ((Settings) -> Settings) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider()
        Label("Output format")
        ChipRow {
            CodecChoice.entries.filter { it != CodecChoice.Hevc || hevc }.filter { it != CodecChoice.Av1 || av1 }.forEach { c ->
                FilterChip(selected = settings.codec == c, onClick = { onChange { it.copy(codec = c) } }, label = { Text(c.label) })
            }
        }
        Text(
            "Every result is an MP4, from any video this phone can play (MOV, MKV, WebM, 3GP…). H.264 plays everywhere. " +
                if (hevc) "Auto uses HEVC: about 30% smaller at the same quality." else "This phone has no hardware HEVC encoder, so Squeeze uses H.264.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Label("Maximum resolution")
        ChipRow {
            listOf<Pair<String, Int?>>("Original" to null, "1080p" to 1080, "720p" to 720, "480p" to 480).forEach { (l, v) ->
                FilterChip(selected = settings.maxShortSide == v, onClick = { onChange { it.copy(maxShortSide = v) } }, label = { Text(l) })
            }
        }
        Label("Maximum frame rate")
        ChipRow {
            listOf<Pair<String, Int?>>("Original" to null, "30 fps" to 30, "24 fps" to 24).forEach { (l, v) ->
                FilterChip(selected = settings.maxFps == v, onClick = { onChange { it.copy(maxFps = v) } }, label = { Text(l) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Remove audio", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            GooeySwitch(settings.muteAudio, { v -> onChange { it.copy(muteAudio = v) } })
        }
        if (!settings.muteAudio) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Keep original sound", style = MaterialTheme.typography.bodyLarge)
                    Text("Off: sound recorded far bigger than it needs (most phones use about 256 kbps) is made 128 kbps stereo AAC, which sounds the same to nearly everyone and about halves it. On: the sound is copied exactly.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GooeySwitch(settings.keepOriginalSound, { v -> onChange { it.copy(keepOriginalSound = v) } })
            }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ChipRow(content: @Composable () -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun VideoRow(entry: Entry, smart: Boolean, onRemove: () -> Unit) {
    val src = entry.probed.source
    val plan = entry.plan
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        VideoThumb(entry.probed.uri, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)), src?.durationMs ?: 0)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.probed.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (src == null || plan == null) {
                Text("Can't read this video", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(sourceSummary(src), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (plan.skipReason != null) {
                    Text(plan.skipReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                } else {
                    Text(
                        (if (smart) "Under " else "≈ ") + "${formatBytes(plan.estimatedBytes)}  ·  −${percentSaved(src.sizeBytes, plan.estimatedBytes)}%",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                    )
                    Text(planSummary(plan), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    plan.warning?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        IconButton(onRemove) { Icon(Icons.Rounded.Close, "Remove") }
    }
}

private fun sourceSummary(s: Source) = "${s.shortSide}p · ${s.fps.roundToInt()} fps · ${formatDuration(s.durationMs)} · ${formatBytes(s.sizeBytes)}"

private fun planSummary(p: Plan) = buildString {
    append(p.codec.label).append(" · ").append(p.shortSide).append("p")
    p.fps?.let { append(" · ").append(it).append(" fps") }
    append(" · ").append(formatMbps(p.videoBitrate))
}

// ───────────────────────────── Run ──────────────────────────────

@Composable
private fun RunScreen(queue: QueueState, library: List<LibraryEntry>, vm: SqueezeController, onAdd: () -> Unit, onCancel: () -> Unit, onDone: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    BackHandler(enabled = !queue.active, onBack = onDone)
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 420
    val firstDone = queue.jobs.firstNotNullOfOrNull { job -> (job.status as? Status.Done)?.libraryId?.let { id -> library.firstOrNull { it.id == id } } }
    // Once for each lot that got done, not each time this page is opened again.
    val celebrate = !queue.active && androidx.compose.runtime.remember(queue.active) { Cheered.first(queue.jobs.filter { it.status is Status.Done }.map { it.id }) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var renaming by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<LibraryEntry?>(null) }
    app.ultimate.core.RenameHost(renaming, { it.name }, { e, typed, cb -> scope.launch { cb(vm.renameResult(e.id, typed)) } }) { renaming = null }

    Scaffold(
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = if (compact) 6.dp else 16.dp)) {
                    if (queue.active) {
                        // Quiet, so it is not pressed by accident, and plainly a stop.
                        // Adding more is the likely thing to do while it works, so it has the bigger share, by the thumb.
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(onCancel, Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(26.dp),
                                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.error)) { Text("Stop all", maxLines = 1) }
                            Button(onAdd, Modifier.weight(1.6f).height(52.dp), shape = RoundedCornerShape(26.dp)) { Text("Add videos", maxLines = 1) }
                        }
                    } else {
                        Button(onDone, Modifier.fillMaxWidth().height(if (compact) 48.dp else 56.dp), shape = RoundedCornerShape(18.dp)) { Text("Done", style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(if (compact) 10.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)) {
                if (!queue.active && queue.jobs.any { it.status is Status.Failed || it.status is Status.Cancelled }) item {
                    Button(vm::retry, Modifier.fillMaxWidth()) { Text("Retry failed or cancelled videos") }
                }
                item { if (queue.active) ProgressHero(queue) else DoneHero(queue, celebrate) }
                item {
                    val lines by vm.log.lines.collectAsStateWithLifecycle()
                    Terminal(lines, live = queue.active, startExpanded = queue.active && !compact)
                }
                if (!queue.active) {
                    firstDone?.let { entry ->
                        item {
                            Column {
                                val sourceRate = entry.before.fps
                                val outputRate = entry.after.fps
                                if (sourceRate > 0 && outputRate > 0) {
                                    Sub("Frame rate · ${sourceRate.roundToInt()} → ${outputRate.roundToInt()} fps")
                                    if (outputRate + 1 < sourceRate) {
                                        Sub("The smaller copy shows fewer frames per second. Fast motion may look less smooth.")
                                    }
                                }
                                CompareBlock(
                                    entry, beforeFile = vm.frameFile(entry.id, before = true), afterFile = vm.frameFile(entry.id, before = false),
                                    clipFile = vm.clipFile(entry.id), modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    item { FunFacts(queue) }
                }
                items(queue.jobs, key = { it.id }) { ResultRow(it, context, onOpen, library) { e -> renaming = e } }
            }
            if (celebrate) Confetti(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ResultRow(job: Item, context: android.content.Context, onOpen: (String) -> Unit, library: List<LibraryEntry>, onRename: (LibraryEntry) -> Unit) {
    val libraryId = (job.status as? Status.Done)?.libraryId
    val entry = libraryId?.let { id -> library.firstOrNull { it.id == id } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if (libraryId != null) Modifier.clickable { onOpen(libraryId) } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoThumb(job.uri, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)), job.source.durationMs)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(entry?.name ?: job.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                when (val s = job.status) {
                    Status.Queued -> Sub("Waiting")
                    // The big card above already shows this one's progress; saying it twice just made two bars fight.
                    is Status.Running -> Sub("Squeezing now")
                    is Status.Done -> {
                        Text(
                            "${formatBytes(job.source.sizeBytes)} → ${formatBytes(s.outputBytes)}  (−${percentSaved(job.source.sizeBytes, s.outputBytes)}%)",
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        )
                        if (s.libraryId != null) Sub("Tap to compare and see stats")
                    }
                    is Status.Skipped -> Sub(s.reason)
                    is Status.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Status.Cancelled -> Sub("Cancelled")
                }
            }
            when (job.status) {
                is Status.Failed -> Icon(Icons.Rounded.Error, null, tint = MaterialTheme.colorScheme.error)
                is Status.Skipped -> Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.outline)
                else -> {}
            }
        }
        val result = job.status as? Status.Done
        if (result != null) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    if (entry != null) IconButton({ onRename(entry) }) { Icon(Icons.Rounded.Edit, "Rename ${entry.name}") }
                    IconButton({ context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(result.output, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }) { Icon(Icons.Rounded.PlayArrow, "Play") }
                    sendToComputer(context)?.let { go -> IconButton({ go(result.output) }) { Icon(Icons.Rounded.Computer, "Send to your computer") } }
                    IconButton({
                        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, result.output).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Share video"))
                    }) { Icon(Icons.Rounded.Share, "Share") }
            }
            OriginalActions(job, result)
        }
    }
}

/** Sends a file to the computer through the app's own computer link, when this edition has it; null (so no button) when it doesn't. */
private fun sendToComputer(context: android.content.Context): ((android.net.Uri) -> Unit)? {
    val host = context.applicationContext as? UltimateApp ?: return null
    val tool = host.tools.firstOrNull { it.id == "send" } ?: return null
    return { uri -> host.shell.open(tool, ToolLaunch(uris = listOf(uri))) }
}

@Composable
private fun Sub(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)


/** After a squeeze: watch the two side by side, then free the space by deleting the original. */
@Composable
private fun OriginalActions(job: Item, s: Status.Done) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var watching by remember { mutableStateOf(false) }
    OriginalsState.deleted.size                                    // reading this makes the row notice a deletion made from the big card
    val gone = !Originals.exists(context, job.uri, job.source.sizeBytes)
    val delete = rememberDeleteOriginal { ok ->
        android.widget.Toast.makeText(context, if (ok) "Original removed. Check Trash for storage use." else "The original was kept", android.widget.Toast.LENGTH_SHORT).show()
    }
    ResultActions(
        gone = gone,
        canDelete = !gone && Originals.canDelete(context, job.uri, job.source.sizeBytes),
        compare = { watching = true },
        remove = { delete(job.uri, job.source.sizeBytes) },
    )
    if (watching) WatchBoth(job.uri, s.output, "Original · ${formatBytes(job.source.sizeBytes)}", "Squeezed · ${formatBytes(s.outputBytes)}") { watching = false }
}

@Composable
internal fun ResultActions(gone: Boolean, canDelete: Boolean, compare: () -> Unit, remove: () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 340.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        val actions: @Composable (Modifier) -> Unit = { button ->
            FilledTonalButton(compare, modifier = button, enabled = !gone) {
                Text("Compare")
            }
            when {
                gone -> Sub("Original unavailable")
                canDelete -> TextButton(remove, modifier = button) {
                    Text("Delete original", color = MaterialTheme.colorScheme.error)
                }
                else -> Sub("Use Gallery or Files to delete this original.")
            }
        }
        if (stacked || !canDelete) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { actions(Modifier.fillMaxWidth()) }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions(Modifier.weight(1f))
            }
        }
    }
}
