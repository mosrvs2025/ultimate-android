package app.ultimate.audio.ui

import app.ultimate.core.glassFill
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import app.ultimate.core.RecentResults
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Share
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import androidx.compose.material3.CardDefaults
import app.ultimate.core.alive.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.FilterChip
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.RangeSlider
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Surface
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.audio.engine.AudioJob
import app.ultimate.audio.engine.AudioQueue
import app.ultimate.audio.engine.AudioStatus
import app.ultimate.audio.engine.PickedVideo
import app.ultimate.audio.engine.OpusSupport
import app.ultimate.audio.model.AudioPlanner
import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.AudioSource
import app.ultimate.audio.model.OutFormat
import app.ultimate.audio.model.SoundCheck
import app.ultimate.audio.model.SplitPlan
import app.ultimate.core.AudioPlayerBar
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.clickable
import app.ultimate.core.pressScale
import app.ultimate.core.appear
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.Movie
import app.ultimate.core.BackBar
import app.ultimate.core.JobLog
import app.ultimate.core.Terminal
import app.ultimate.core.SuccessCheck
import app.ultimate.core.ToolLaunch
import app.ultimate.core.VideoThumb
import app.ultimate.core.Waveform
import app.ultimate.core.formatBytes
import app.ultimate.core.formatDuration
import app.ultimate.core.rememberNotificationConsent
import app.ultimate.core.shareFiles
import java.util.Locale
import kotlin.math.roundToInt
import app.ultimate.core.GooeySwitch
import app.ultimate.core.GooeyProgress
import app.ultimate.core.GooeyTabs

@Composable
fun AudioScreen(c: AudioController, onExit: () -> Unit, launch: ToolLaunch, tool: app.ultimate.core.Tool) {
    val queue by c.queue.collectAsStateWithLifecycle()
    val picked by c.picked.collectAsStateWithLifecycle()
    val probing by c.probing.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val preview by c.preview.collectAsStateWithLifecycle()
    val checked by c.check.collectAsStateWithLifecycle()
    val withConsent = rememberNotificationConsent()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { c.add(it) }
    val onPick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    // Audio files are not in the photo picker, so they come from the document picker.
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { c.add(it) }
    val onPickAudio = { audioPicker.launch(arrayOf("audio/*")) }

    LaunchedEffect(launch) {
        if (!launch.consumed) {
            launch.consumed = true
            if (launch.uris.isNotEmpty()) c.add(launch.uris)
        }
    }

    when {
        queue.jobs.isNotEmpty() -> RunScreen(queue, c.log, onCancel = c::cancel, onDone = c::dismissResults, onRename = c::rename)
        picked.isNotEmpty() || probing > 0 -> ConfigureScreen(
            picked, probing > 0, settings, onChange = c::update, onAdd = onPick, onAddAudio = onPickAudio, onRemove = c::remove, onMoveUp = c::moveUp,
            preview = preview, onPreview = c::renderPreview, onBack = c::clear, onStart = { withConsent { c.start() } },
            checked = checked, onCheck = c::checkSound, onUseSuggestion = c::useSuggestion,
        )
        else -> HomeScreen(tool, onPick, onPickAudio, onExit, onTemplate = { t -> c.applyTemplate(t); if (t.audioFiles) onPickAudio() else onPick() })
    }
}

// ───────────────────────────── Home ─────────────────────────────

@Composable
private fun HomeScreen(tool: app.ultimate.core.Tool, onPick: () -> Unit, onPickAudio: () -> Unit, onExit: () -> Unit, onTemplate: (app.ultimate.audio.model.AudioTemplate) -> Unit) {
    BackHandler(onBack = onExit)
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val demo = remember(phase) {
        List(40) { i -> (0.25f + 0.65f * kotlin.math.abs(kotlin.math.sin((i / 4.5f) + phase * 6.28f)) * (0.5f + 0.5f * kotlin.math.sin(i / 9f))).coerceIn(0.05f, 1f) }
    }
    val hasRecents = tool.library.collectAsStateWithLifecycle().value.isNotEmpty()
    Scaffold(topBar = { BackBar(onExit) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!hasRecents) Spacer(Modifier.height(48.dp))
            Waveform(demo, Modifier.fillMaxWidth().height(if (hasRecents) 64.dp else 96.dp), bars = 40, played = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Video to audio", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Pull the sound out of videos, or cut, convert, speed up and join audio files. MP3, M4A or WAV.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onPick, Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(10.dp))
                Text("Choose videos", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onPickAudio, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(20.dp)) {
                Icon(Icons.Rounded.MusicNote, null)
                Spacer(Modifier.width(10.dp))
                Text("Choose audio files", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(20.dp))
            RecentResults(tool, "Recent conversions", onOpenOwn = {}, limit = 6)
            Spacer(Modifier.height(12.dp))
            Text("Quick starts", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            val seen = remember { mutableSetOf<Any>() }
            app.ultimate.audio.model.AudioTemplates.all.forEachIndexed { i, t ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).appear(t.title, seen, i).pressScale(0.97f).clip(RoundedCornerShape(18.dp))
                        .glassFill(MaterialTheme.colorScheme.surfaceContainerLow).clickable { onTemplate(t) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (t.audioFiles) Icons.Rounded.MusicNote else Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(t.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ─────────────────────────── Configure ──────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigureScreen(
    picked: List<PickedVideo>,
    probing: Boolean,
    settings: AudioSettings,
    onChange: ((AudioSettings) -> AudioSettings) -> Unit,
    onAdd: () -> Unit,
    onAddAudio: () -> Unit,
    onRemove: (Uri) -> Unit,
    onMoveUp: (Uri) -> Unit,
    preview: AudioController.Preview,
    onPreview: () -> Unit,
    onBack: () -> Unit,
    onStart: () -> Unit,
    checked: AudioController.Check = AudioController.Check(),
    onCheck: () -> Unit = {},
    onUseSuggestion: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val usable = picked.filter { it.audio != null }
    // The preview follows every change by itself, a moment after the last one, so the waveform always shows the sound as set.
    val soundKey = listOf(settings.pitch, settings.bassDb, settings.trebleDb, settings.highCutHz, settings.fadeInMs, settings.fadeOutMs, settings.normalize, settings.speed, settings.trimStartMs, settings.trimEndMs, settings.mono, settings.format, settings.kbps, settings.vbr, settings.shortenPauses, settings.clean)
    LaunchedEffect(soundKey, usable.size == 1, usable.firstOrNull()?.uri) {
        if (usable.size != 1) return@LaunchedEffect
        kotlinx.coroutines.delay(if (preview.edited == null) 0 else 700)
        onPreview()
    }
    val single = usable.size == 1
    val joining = settings.join && usable.size > 1
    val effective = (if (single) settings else settings.copy(trimStartMs = 0, trimEndMs = -1)).copy(join = joining)
    // What the quick listen heard about this file, if it was checked.
    val heard = checked.result?.takeIf { single && checked.uri == usable[0].uri }
    fun estimate(st: AudioSettings) = usable.sumOf { AudioPlanner.estimateBytes(it.audio!!, st) }.let { b -> if (st.shortenPauses && heard != null) (b * (1 - heard.pauseShare)).toLong() else b }
    val total = estimate(effective)
    val anyCopyable = usable.any { AudioPlanner.copies(it.audio!!, effective) }
    // Splitting turns each file into several; joining makes one.
    val fileCount = if (joining) 1 else usable.sumOf { AudioPlanner.parts(it.audio!!, effective).size }
    val variable = effective.format == OutFormat.Mp3 && effective.vbr >= 0 && !anyCopyable

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (picked.size == 1) "1 file" else "${picked.size} files") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton(onAddAudio) { Icon(Icons.Rounded.MusicNote, "Add audio files") }
                    IconButton(onAdd) { Icon(Icons.Rounded.Add, "Add videos") }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button(
                    onClick = onStart, enabled = usable.isNotEmpty() && !probing,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp), shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        when {
                            probing -> "Reading files…"
                            usable.isEmpty() -> "No audio to convert"
                            joining -> "Join ${usable.size} into one ${settings.format.label}"
                            usable.size == 1 && fileCount > 1 -> "Convert to ${settings.format.label} in $fileCount parts"
                            usable.size == 1 -> "Convert to ${settings.format.label}"
                            else -> "Convert ${usable.size} files"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { EstimateCard(total, fileCount, variable) }
            if (single) item { SmallestCard(checked.takeIf { it.uri == usable[0].uri } ?: AudioController.Check(), heard?.let { estimate(SoundCheck.suggest(it, effective, OpusSupport.available)) }, total, heard?.let { SoundCheck.suggest(it, settings, OpusSupport.available) == settings } == true, onCheck, onUseSuggestion) }
            item { FormatSection(settings, anyCopyable, onChange) }
            if (app.ultimate.audio.engine.HushNets.able()) item { CleanRow(settings, onChange) }
            item { PausesRow(settings, heard, onChange) }
            if (usable.isNotEmpty() && !joining) item { SplitSection(settings, if (single) usable[0].audio else null, onChange) }
            item { SpeedSection(settings, onChange) }
            item { SoundSection(settings, onChange) }
            if (single) item { PreviewCard(preview, settings, onPreview) }
            if (single) item { TrimSection(usable[0].audio!!, settings, onChange) }
            if (usable.size > 1) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Join into one file", style = MaterialTheme.typography.bodyLarge)
                        Text("Plays them back to back, in the order below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GooeySwitch(settings.join, { v -> onChange { it.copy(join = v) } })
                }
            }
            itemsIndexed(picked, key = { _, v -> v.uri.toString() }) { i, v ->
                VideoRow(v, effective, onRemove = { onRemove(v.uri) }, onMoveUp = if (joining && i > 0) ({ onMoveUp(v.uri) }) else null)
            }
            if (probing) item { Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) } }
        }
    }
}

@Composable
private fun EstimateCard(bytes: Long, count: Int, variable: Boolean = false) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.fillMaxWidth().padding(24.dp)) {
            Text("Estimated result", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                if (count == 0) "…" else "≈ ${formatBytes(bytes)}",
                style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                (if (count > 1) "across $count files" else "Saved to Music/Ultimate") + if (variable) ". A typical figure: the size follows the sound." else "",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** "Smallest that still sounds right": a quick listen to the file, then one tap to use the suggested setting. */
@Composable
private fun SmallestCard(c: AudioController.Check, suggestedBytes: Long?, nowBytes: Long, inUse: Boolean, onCheck: () -> Unit, onUse: () -> Unit) {
    Card(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Smallest that still sounds right", style = MaterialTheme.typography.titleMedium)
            val r = c.result
            when {
                c.running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Sub("Listening to a few stretches of the file…")
                }
                r == null -> {
                    Sub(c.error ?: "Listens to a few short stretches of this file (a few seconds) and suggests a size: Opus for talking, MP3 for music, and mono when both channels carry the same sound. You can hear it in the preview before you convert.")
                    OutlinedButton(onCheck) { Text("Check this file") }
                }
                else -> {
                    Text(SoundCheck.describe(r), style = MaterialTheme.typography.bodyMedium)
                    val pick = if (r.speech) (if (OpusSupport.available) "Opus" else "MP3, small") else "MP3, high quality"
                    val saving = suggestedBytes?.takeIf { nowBytes > 0 }?.let { ((1 - it.toDouble() / nowBytes) * 100).toInt() }
                    Sub("Suggested: $pick${if (!r.stereo || r.sameChannels) ", mono" else ""} · about ${suggestedBytes?.let { formatBytes(it) } ?: "…"}" +
                        (if (saving != null && saving > 0) " ($saving% smaller than now)" else ""))
                    if (inUse) Sub("That's what is set now.") else Button(onUse) { Text("Use this") }
                }
            }
        }
    }
}

@Composable
private fun CleanRow(settings: AudioSettings, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Take out wind and noise", style = MaterialTheme.typography.bodyLarge)
            Sub("Keeps the voices and turns down wind, hum and rattle. Not for music: it would take that out too. Done on this phone. Your original isn't changed.")
        }
        GooeySwitch(settings.clean, { v -> onChange { it.copy(clean = v) } })
    }
}

@Composable
private fun PausesRow(settings: AudioSettings, heard: SoundCheck.Result?, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Shorten long pauses", style = MaterialTheme.typography.bodyLarge)
            Sub("Pauses over 1.5 seconds become 0.7 seconds, so meetings, lectures and voice notes get shorter and smaller. Not for music. Your original isn't changed." +
                (heard?.let { if (it.pauseShare >= 0.02) " This file: about ${Math.round(it.pauseShare * 100)}% long pauses." else " This file has few long pauses." } ?: ""))
        }
        GooeySwitch(settings.shortenPauses, { v -> onChange { it.copy(shortenPauses = v) } })
    }
}

@Composable
private fun FormatSection(settings: AudioSettings, anyCopyable: Boolean, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val formats = remember { OutFormat.entries.filter { it != OutFormat.Opus || OpusSupport.available } }
        GooeyTabs(formats.map { it.label }, formats.indexOf(settings.format).coerceAtLeast(0), { i ->
            onChange { s ->
                val f = formats[i]
                // Each format has its own steps: a number from another one is moved to one that exists here.
                s.copy(format = f, kbps = if (f == OutFormat.Opus) AudioPlanner.opusKbps(if (s.format == OutFormat.Opus) s.kbps else 32) else if (s.kbps in AudioPlanner.MP3_BITRATES) s.kbps else 128)
            }
        })
        Text(settings.format.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (settings.format == OutFormat.M4a && anyCopyable) {
            Text(
                "AAC audio will be copied untouched, so the quality setting does not apply to it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (settings.format == OutFormat.Mp3) {
            Text("Smart size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioPlanner.SMART.forEach { lv ->
                    FilterChip(selected = settings.vbr == lv.vbr, onClick = { onChange { it.copy(vbr = lv.vbr) } }, label = { Text(lv.label) })
                }
            }
            AudioPlanner.SMART.firstOrNull { it.vbr == settings.vbr }?.let {
                Text(
                    it.blurb + " The encoder spends only what each moment needs, so quiet stretches cost almost nothing.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (settings.format != OutFormat.Wav) {
            Text(if (settings.format == OutFormat.Mp3) "Or a fixed rate" else "Quality", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (settings.format == OutFormat.Opus) AudioPlanner.OPUS_BITRATES else AudioPlanner.MP3_BITRATES).forEach { k ->
                    FilterChip(selected = settings.kbps == k && (settings.format != OutFormat.Mp3 || settings.vbr < 0), onClick = { onChange { it.copy(kbps = k, vbr = -1) } }, label = { Text("$k kbps") })
                }
            }
            if (settings.format != OutFormat.Mp3 || settings.vbr < 0) Text(
                (if (settings.format == OutFormat.Opus) AudioPlanner.opusLabel(settings.kbps) else AudioPlanner.bitrateLabel(settings.kbps)).let { if (it.isEmpty()) "" else "$it quality" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (settings.format == OutFormat.Opus) Text(
            "For speech, 16 to 32 kbps in mono is plenty. Music wants 64 or more.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mono", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if ((settings.format == OutFormat.Mp3 && settings.vbr >= 0) || settings.format == OutFormat.Opus) "Voice and calls sound the same and take about half the space."
                        else "A fixed rate takes the same space in mono, so lower the kbps as well, or pick a Smart size.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                GooeySwitch(settings.mono, { v -> onChange { it.copy(mono = v) } })
            }
        }
    }
}

@Composable
private fun SpeedSection(settings: AudioSettings, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Speed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioPlanner.SPEEDS.forEach { x ->
                FilterChip(selected = settings.speed == x, onClick = { onChange { it.copy(speed = x) } }, label = { Text(if (x == 1f) "Normal" else "${x}×") })
            }
        }
        if (settings.speed != 1f) {
            Text(
                "Pitch stays the same, so voices don't sound like chipmunks.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Pitch, tone, fades and level. Plain editing controls; each one is off until changed. */
@Composable
private fun SoundSection(settings: AudioSettings, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sound", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (settings.shaped) TextButton({ onChange { it.copy(pitch = 0, bassDb = 0f, trebleDb = 0f, highCutHz = 0, fadeInMs = 0, fadeOutMs = 0, normalize = false) } }) { Text("Reset") }
            }
            fun signed(v: Number, unit: String) = if (v.toFloat() == 0f) "0" else "${if (v.toFloat() > 0) "+" else ""}$v $unit"
            Text("Pitch  ${signed(settings.pitch, "semitones")}", style = MaterialTheme.typography.bodyMedium)
            Slider(settings.pitch.toFloat(), { v -> onChange { it.copy(pitch = v.roundToInt()) } }, valueRange = -6f..6f, steps = 11)
            Text("Bass  ${signed(settings.bassDb.roundToInt(), "dB")}", style = MaterialTheme.typography.bodyMedium)
            Slider(settings.bassDb, { v -> onChange { it.copy(bassDb = v.roundToInt().toFloat()) } }, valueRange = -12f..12f, steps = 23)
            Text("Treble  ${signed(settings.trebleDb.roundToInt(), "dB")}", style = MaterialTheme.typography.bodyMedium)
            Slider(settings.trebleDb, { v -> onChange { it.copy(trebleDb = v.roundToInt().toFloat()) } }, valueRange = -12f..12f, steps = 23)
            Text("High cut", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioPlanner.HIGH_CUTS.forEach { (hz, label) ->
                    FilterChip(selected = settings.highCutHz == hz, onClick = { onChange { it.copy(highCutHz = hz) } }, label = { Text(label) })
                }
            }
            Text("Fade in", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioPlanner.FADES.forEach { (ms, label) -> FilterChip(selected = settings.fadeInMs == ms, onClick = { onChange { it.copy(fadeInMs = ms) } }, label = { Text(label) }) }
            }
            Text("Fade out", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioPlanner.FADES.forEach { (ms, label) -> FilterChip(selected = settings.fadeOutMs == ms, onClick = { onChange { it.copy(fadeOutMs = ms) } }, label = { Text(label) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Normalize", style = MaterialTheme.typography.bodyLarge)
                    Text("Brings the loudest moment up (or down) to just under full scale.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GooeySwitch(settings.normalize, { v -> onChange { it.copy(normalize = v) } })
            }
        }
    }
}

/** Renders 20 seconds from the trim start both ways so the edit can be heard before saving. */
@Composable
private fun PreviewCard(preview: AudioController.Preview, settings: AudioSettings, onPreview: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Preview", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        if (settings.shaped || settings.speed != 1f) "Updates as you change the sound. Flip between original and edited while it plays." else "20 seconds from the start. \"Edited\" is made with the size you chose, so you hear exactly what the compression does.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.animation.AnimatedVisibility(preview.rendering) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) }
            }
            preview.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            if (preview.original != null && preview.edited != null) {
                val dim by androidx.compose.animation.core.animateFloatAsState(if (preview.rendering) 0.55f else 1f, label = "rendering")
                Box(Modifier.graphicsLayer { alpha = dim }) {
                    app.ultimate.core.AbPlayer(preview.original, preview.edited, preview.originalPeaks, preview.editedPeaks, "Original", "Edited")
                }
            } else if (preview.error == null) {
                Text("Listening to your file…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** Cuts a long recording into parts of equal length (the last may be shorter), each saved as its own file. */
@Composable
private fun SplitSection(settings: AudioSettings, single: AudioSource?, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Split into parts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = settings.splitMin == 0, onClick = { onChange { it.copy(splitMin = 0) } }, label = { Text("Off") })
                SplitPlan.CHOICES.forEach { m -> FilterChip(selected = settings.splitMin == m, onClick = { onChange { it.copy(splitMin = m) } }, label = { Text(SplitPlan.minutesLabel(m)) }) }
            }
            if (settings.splitMin == 0) Sub("Turn a long recording into several files, say an 8-hour one into eight 1-hour parts.")
            else {
                val parts = single?.let { AudioPlanner.parts(it, settings) }
                Text(
                    when {
                        parts == null -> "Every file is cut into parts of ${SplitPlan.minutesLabel(settings.splitMin)}. Shorter files stay whole."
                        parts.size < 2 -> "This file is not much longer than ${SplitPlan.minutesLabel(settings.splitMin)}, so it stays one file."
                        else -> "${parts.size} parts of about ${SplitPlan.minutesLabel(settings.splitMin)}, named like \"${SplitPlan.partName("name", 0, parts.size)}\"."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Sub("Measured on the original recording, before any speed change. A short leftover joins the last part. Trim first to split only a section.")
                if (settings.normalize || settings.fadeInMs > 0 || settings.fadeOutMs > 0) Text(
                    "Normalize and fades are applied to each part separately.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cut at quiet moments", style = MaterialTheme.typography.bodyLarge)
                        Text("Ends each part in a pause, within 30 seconds of the planned cut, so no word is chopped in half.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GooeySwitch(settings.splitQuiet, { v -> onChange { it.copy(splitQuiet = v) } })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimSection(src: AudioSource, settings: AudioSettings, onChange: ((AudioSettings) -> AudioSettings) -> Unit) {
    val end = if (settings.trimEndMs > 0) minOf(settings.trimEndMs, src.durationMs) else src.durationMs
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Trim", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            RangeSlider(
                value = settings.trimStartMs.toFloat()..end.toFloat(),
                onValueChange = { r -> onChange { it.copy(trimStartMs = r.start.toLong(), trimEndMs = if (r.endInclusive >= src.durationMs - 50) -1 else r.endInclusive.toLong()) } },
                valueRange = 0f..src.durationMs.toFloat(),
            )
            Text(
                "Keep ${formatDuration(settings.trimStartMs)} – ${formatDuration(end)}  (${formatDuration(end - settings.trimStartMs)})",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VideoRow(video: PickedVideo, settings: AudioSettings, onRemove: () -> Unit, onMoveUp: (() -> Unit)? = null) {
    val src = video.audio
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        VideoThumb(video.uri, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)), src?.durationMs ?: 0)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(video.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (src == null) {
                Text("No audio track", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(sourceSummary(src), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (settings.join) "→ part of the joined file · ${formatDuration(AudioPlanner.outputMs(src, settings))}"
                    else "→ ${settings.format.label}${if (AudioPlanner.copies(src, settings)) " (copied)" else ""} · ≈ ${formatBytes(AudioPlanner.estimateBytes(src, settings))}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        onMoveUp?.let { IconButton(it) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") } }
        IconButton(onRemove) { Icon(Icons.Rounded.Close, "Remove") }
    }
}

private fun sourceSummary(s: AudioSource): String {
    val codec = when (s.mime.lowercase()) {
        "audio/mp4a-latm" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        else -> s.mime.substringAfter('/').uppercase()
    }
    val layout = when (s.channels) { 1 -> "mono"; 2 -> "stereo"; else -> "${s.channels} ch" }
    return "$codec · ${String.format(Locale.US, "%.1f", s.sampleRate / 1000f)} kHz · $layout · ${formatDuration(s.durationMs)}"
}

// ───────────────────────────── Run ──────────────────────────────

@Composable
private fun RunScreen(queue: AudioQueue, log: JobLog, onCancel: () -> Unit, onDone: () -> Unit, onRename: (app.ultimate.audio.engine.AudioEntry, String, (Result<String>) -> Unit) -> Unit) {
    val context = LocalContext.current
    var renaming by remember { mutableStateOf<app.ultimate.audio.engine.AudioEntry?>(null) }
    var renameError by remember { mutableStateOf<String?>(null) }
    renaming?.let { entry ->
        app.ultimate.core.RenameDialog(entry.displayName, renameError, onDismiss = { renaming = null; renameError = null }) { typed ->
            onRename(entry, typed) { r -> r.onSuccess { renaming = null; renameError = null }.onFailure { renameError = it.message } }
        }
    }
    val view = LocalView.current
    BackHandler(enabled = !queue.active, onBack = onDone)
    val done = queue.done
    LaunchedEffect(queue.active) {
        if (!queue.active && done.isNotEmpty()) {
            view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
        }
    }

    Scaffold(
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (queue.active) {
                        OutlinedButton(onCancel, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp)) { Text("Cancel") }
                    } else {
                        if (done.isNotEmpty()) {
                            FilledTonalButton({ shareFiles(context, done.map { Uri.parse(it.uri) }) }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                                Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text(if (done.size == 1) "Share" else "Share all")
                            }
                        }
                        Button(onDone, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp)) { Text("Done", style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { RunHero(queue) { renaming = it } }
            item {
                val lines by log.lines.collectAsStateWithLifecycle()
                Terminal(lines, live = queue.active)
            }
            items(queue.jobs, key = { it.id }) { RunRow(it) { e -> renaming = e } }
        }
    }
}

@Composable
private fun RunHero(queue: AudioQueue, onRename: (app.ultimate.audio.engine.AudioEntry) -> Unit) {
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val total = queue.jobs.size.coerceAtLeast(1)
    val finished = queue.jobs.count { it.status !is AudioStatus.Queued && it.status !is AudioStatus.Running }
    val running = queue.jobs.firstOrNull { it.status is AudioStatus.Running }?.status as? AudioStatus.Running
    val overall = ((finished + (running?.progress ?: 0f)) / total).coerceIn(0f, 1f)

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                queue.active -> {
                    Text("Extracting sound", style = MaterialTheme.typography.labelLarge, color = onContainer)
                    Text("${(overall * 100).roundToInt()}%", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = onContainer)
                    Spacer(Modifier.height(12.dp))
                    Waveform(
                        running?.peaks.orEmpty(), Modifier.fillMaxWidth().height(80.dp), bars = 160,
                        played = MaterialTheme.colorScheme.primary, rest = MaterialTheme.colorScheme.primary,
                        ghost = onContainer.copy(alpha = 0.15f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "File ${minOf(finished + 1, total)} of $total" + (running?.speedX?.let { String.format(Locale.US, " · %.1f× real time", it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = onContainer,
                    )
                    Text("You can leave the app. It keeps working.", style = MaterialTheme.typography.bodySmall, color = onContainer.copy(alpha = 0.8f))
                }
                queue.done.isEmpty() -> {
                    Icon(Icons.Rounded.Error, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
                    Text("Nothing was converted", style = MaterialTheme.typography.titleLarge, color = onContainer)
                }
                else -> {
                    SuccessCheck(88.dp, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (queue.done.size == 1) queue.done.first().displayName else "${queue.done.size} audio files",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = onContainer, textAlign = TextAlign.Center,
                    )
                    Text("${formatBytes(queue.done.sumOf { it.bytes })} in Music/Ultimate", style = MaterialTheme.typography.titleSmall, color = onContainer)
                    if (queue.done.size == 1) {
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton({ onRename(queue.done.first()) }, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Rename")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunRow(job: AudioJob, onRename: (app.ultimate.audio.engine.AudioEntry) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VideoThumb(job.uri, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), job.source.durationMs)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text((job.status as? AudioStatus.Done)?.entry?.displayName ?: job.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                when (val s = job.status) {
                    AudioStatus.Queued -> Sub("Waiting")
                    is AudioStatus.Running -> {
                        GooeyProgress(progress = { s.progress }, Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)), live = false)
                        Sub("${(s.progress * 100).roundToInt()}%")
                    }
                    is AudioStatus.Done -> {
                        val e = s.entry
                        Text(
                            "${e.format.label} · ${formatBytes(e.bytes)} · ${formatDuration(e.durationMs)}",
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                        )
                    }
                    is AudioStatus.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    AudioStatus.Cancelled -> Sub("Cancelled")
                }
            }
            (job.status as? AudioStatus.Done)?.let { d ->
                val ctx = LocalContext.current
                // Straight into the editor with the new file, to trim or fade it.
                IconButton({
                    (ctx.applicationContext as? app.ultimate.UltimateApp)?.let { a ->
                        a.tools.firstOrNull { it.id == "audioedit" }?.let { t -> a.shell.open(t, app.ultimate.core.ToolLaunch(openItemId = d.entry.id)) }
                    }
                }) { Icon(Icons.Rounded.ContentCut, "Edit ${d.entry.displayName} in the audio editor") }
                IconButton({ onRename(d.entry) }) { Icon(Icons.Rounded.Edit, "Rename ${d.entry.displayName}") }
            }
        }
        (job.status as? AudioStatus.Done)?.let { AudioPlayerBar(Uri.parse(it.entry.uri), it.entry.peaks, Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun Sub(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
