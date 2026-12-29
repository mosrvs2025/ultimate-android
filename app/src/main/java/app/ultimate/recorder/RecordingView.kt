package app.ultimate.recorder

import app.ultimate.core.orSay
import app.ultimate.core.alive.Button
import app.ultimate.core.glassFill
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import app.ultimate.core.alive.AssistChip
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import app.ultimate.core.alive.FilledIconButton
import app.ultimate.core.alive.FilterChip
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.core.ToolBackButton
import app.ultimate.core.copyText
import app.ultimate.core.formatDuration
import app.ultimate.speech.Line
import app.ultimate.speech.Transcriber
import app.ultimate.audio.engine.AudioConverter
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import app.ultimate.speech.TranscriptDoc
import app.ultimate.speech.TranscriptEdit
import app.ultimate.speech.TranscriptExport
import app.ultimate.speech.TranscriptFormat
import app.ultimate.voices.VOICES_NOTE
import app.ultimate.voices.VoicesRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Colours for speaker labels, readable on light and dark. They mark who talks. A name is only ever one the person gave. */
internal val SPEAKER_COLOURS = listOf(Color(0xFF3DDCD0), Color(0xFFFFB347), Color(0xFF9D8CFF), Color(0xFFFF7EB3), Color(0xFF7BE495), Color(0xFF4FC3F7), Color(0xFFFF8A65), Color(0xFFE6EE9C))
private val RED = Color(0xFFE53935)

/**
 * One recording: play it on its waveform (tap or drag to jump, bookmarks marked), change the speed, keep its bookmarks, tags and
 * favourite, and turn it into a transcript that follows the playback, line by line. Lines can be corrected, split, joined and given a
 * speaker you name; the recording itself is never changed. Everything happens on the phone.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordingView(m: RecorderManager, id: String, autoTranscribe: Boolean = false, onAutoTranscribe: () -> Unit = {}, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val all by m.recordings.collectAsStateWithLifecycle()
    val rec = all.firstOrNull { it.id == id } ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val context = LocalContext.current
    val ult = context.applicationContext as UltimateApp
    val scope = rememberCoroutineScope()

    // ---- playback
    var playing by remember { mutableStateOf(false) }
    // A clip being chosen: its edges in ms, and whether playback loops inside it.
    var clip by remember(rec.uri) { mutableStateOf<Pair<Long, Long>?>(null) }
    var clipNote by remember { mutableStateOf<String?>(null) }
    var savingClip by remember { mutableStateOf(false) }
    // Prepared off the main thread, so a long recording never freezes the screen while it opens.
    var player by remember(rec.uri) { mutableStateOf<MediaPlayer?>(null) }
    var unplayable by remember(rec.uri) { mutableStateOf(false) }
    DisposableEffect(rec.uri) {
        val p = MediaPlayer()
        runCatching {
            p.setDataSource(context, Uri.parse(rec.uri))
            p.setOnPreparedListener { player = it }
            p.setOnErrorListener { _, _, _ -> unplayable = true; true }
            p.setOnCompletionListener { playing = false }
            p.prepareAsync()
        }.onFailure { unplayable = true }
        onDispose { player = null; runCatching { p.release() } }
    }
    var position by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    val duration = (player?.duration?.toLong()?.takeIf { it > 0 } ?: rec.durationMs).coerceAtLeast(1)
    LaunchedEffect(playing) {
        while (playing && isActive) {
            position = runCatching { player?.currentPosition?.toLong() }.getOrNull() ?: position
            clip?.let { (a, b) -> ClipMath.loop(position, a, b)?.let { back -> runCatching { player?.seekTo(back.toInt()) }; position = back } }
            if (player?.isPlaying != true) playing = false
            delay(50)
        }
    }
    fun seek(ms: Long) { val t = ms.coerceIn(0, duration); runCatching { player?.seekTo(t.toInt()) }; position = t }
    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) { p.pause(); playing = false } else { runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }; p.start(); playing = true }
    }

    // ---- transcript
    var doc by remember(rec.uri) { mutableStateOf<TranscriptDoc?>(null) }
    var loaded by remember(rec.uri) { mutableStateOf(false) }
    LaunchedEffect(rec.uri) { doc = ult.transcripts.doc(rec.uri); loaded = true }
    var progress by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    fun save(d: TranscriptDoc) { doc = d; scope.launch { ult.transcripts.save(d) } }
    fun transcribe() {
        val reason = Transcriber(context).unavailableReason()
        if (reason != null) { problem = reason; return }
        problem = null; progress = 0f
        val base = TranscriptDoc(rec.uri, emptyList(), engine = "Android on-device recogniser", language = java.util.Locale.getDefault().toLanguageTag(), createdAt = System.currentTimeMillis(), durationMs = duration, complete = false)
        doc = base
        job = scope.launch {
            val got = mutableListOf<Line>()
            var savedAt = 0
            try {
                Transcriber(context).transcribeLines(Uri.parse(rec.uri), onLine = { l ->
                    got += l; doc = base.copy(lines = got.toList(), coveredMs = l.endMs)
                    // Saved as it goes, so stopping (or the phone killing the app) keeps what was already heard.
                    if (got.size - savedAt >= 15) { savedAt = got.size; val d = doc!!; scope.launch { ult.transcripts.save(d) } }
                }) { progress = it }
                save(base.copy(lines = got.toList(), coveredMs = duration, complete = true))
                ult.insights.count("recorder.transcribe")
            } catch (e: kotlinx.coroutines.CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable) { ult.transcripts.save(base.copy(lines = got.toList(), coveredMs = got.lastOrNull()?.endMs ?: 0, complete = false)) }
                throw e
            } catch (e: Exception) {
                problem = e.message ?: "Transcribing stopped."
                if (got.isNotEmpty()) save(base.copy(lines = got.toList(), coveredMs = got.last().endMs, complete = false)) else doc = null
                ult.insights.problem("Recorder transcribe", e.message ?: "failed")
            } finally { progress = null; job = null }
        }
    }

    // "Get transcript" on the home screen: start right away, unless there already is one.
    LaunchedEffect(autoTranscribe, loaded) { if (autoTranscribe && loaded) { onAutoTranscribe(); if (doc == null && job == null) transcribe() } }

    var editing by remember { mutableStateOf<Int?>(null) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var exportOpen by remember { mutableStateOf(false) }
    var renamingFile by remember { mutableStateOf(false) }
    val current = doc?.let { TranscriptEdit.lineAt(it.lines, position) }
    val list = rememberLazyListState()
    val header = 1 // items before the transcript lines
    LaunchedEffect(current, playing) { if (playing && current != null && query.isBlank()) runCatching { list.animateScrollToItem(header + current, -200) } }

    Scaffold(topBar = {
        TopAppBar(title = { Text(rec.name, maxLines = 1) }, navigationIcon = { ToolBackButton(onBack) }, actions = {
            IconButton({ scope.launch { m.edit(rec.id) { it.copy(favorite = !it.favorite) } } }) { Icon(if (rec.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (rec.favorite) "Remove from favourites" else "Add to favourites") }
            IconButton({ shareRecording(context, rec) }) { Icon(Icons.Rounded.Share, "Share recording") }
            IconButton({ renamingFile = true }) { Icon(Icons.Rounded.DriveFileRenameOutline, "Rename recording") }
        })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (unplayable) Text("This recording can't be played: the file may have been moved or deleted.", color = MaterialTheme.colorScheme.error)
                    val sel = clip
                    Waveform(rec.peaks, position.toFloat() / duration, rec.bookmarks.map { it.toFloat() / duration }, doc, duration, Modifier.fillMaxWidth().height(96.dp),
                        selection = sel?.let { it.first.toFloat() / duration to it.second.toFloat() / duration },
                        onDragSelection = { f, startOfDrag -> clip = clip?.let { (a, b) -> val ms = (f * duration).toLong(); ClipMath.drag(a, b, ms, if (startOfDrag != null) ClipMath.nearerIsStart((startOfDrag * duration).toLong(), a, b) else ClipMath.nearerIsStart(ms, a, b), duration) } }) { seek((it * duration).toLong()) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDuration(position), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.weight(1f))
                        Text(formatDuration(duration), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ seek(position - 10_000) }) { Icon(Icons.Rounded.Replay10, "Back 10 seconds") }
                        FilledIconButton(::toggle, Modifier.size(64.dp), enabled = player != null) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(36.dp)) }
                        IconButton({ seek(position + 10_000) }) { Icon(Icons.Rounded.Forward10, "Forward 10 seconds") }
                        IconButton({ scope.launch { m.edit(rec.id) { it.copy(bookmarks = RecorderMath.bookmark(it.bookmarks, position)) } } }) { Icon(Icons.Rounded.Bookmark, "Bookmark this moment") }
                    }
                    // ---- clip: choose a stretch, hear it loop, save it as its own recording
                    if (sel == null) OutlinedButton({ clip = ClipMath.initial(position, duration); clipNote = null }, enabled = player != null && duration > ClipMath.MIN_MS) { Text("Make a clip") }
                    else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Clip ${formatDuration(sel.first)} – ${formatDuration(sel.second)} (${formatDuration(sel.second - sel.first)})", style = MaterialTheme.typography.titleSmall)
                        Text("Drag on the waveform to move the nearer edge. While it plays, it loops inside the clip.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ clip = sel.copy(first = position.coerceAtMost(sel.second - ClipMath.MIN_MS).coerceAtLeast(0)) }) { Text("Start here") }
                            TextButton({ clip = sel.copy(second = position.coerceIn(sel.first + ClipMath.MIN_MS, duration)) }) { Text("End here") }
                            TextButton({ seek(sel.first); if (!playing) toggle() }) { Text("Play clip") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({
                                savingClip = true
                                scope.launch {
                                    m.saveClip(rec, sel.first, sel.second).onSuccess { clipNote = "Saved as “${it.name}”. The original is unchanged."; clip = null }.onFailure { clipNote = it.message }
                                    savingClip = false
                                }
                            }, enabled = !savingClip) { Text(if (savingClip) "Saving…" else "Save clip") }
                            OutlinedButton({ clip = null }) { Text("Cancel") }
                        }
                    }
                    clipNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                            FilterChip(speed == v, { speed = v; player?.let { p -> if (p.isPlaying) runCatching { p.playbackParams = p.playbackParams.setSpeed(v) } } }, { Text(if (v == 1f) "1×" else "$v×") })
                        }
                    }
                    SoundTools(m, rec, position)
                    if (rec.bookmarks.isNotEmpty()) {
                        Text("Bookmarks", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rec.bookmarks.forEach { b ->
                                AssistChip({ seek(b) }, { Text(formatDuration(b)) }, trailingIcon = { Text("✕", Modifier.clickable { scope.launch { m.edit(rec.id) { it.copy(bookmarks = it.bookmarks - b) } } }.semantics { contentDescription = "Remove bookmark" }) })
                            }
                        }
                    }
                    Tags(rec.tags) { t -> scope.launch { m.edit(rec.id) { it.copy(tags = t) } } }

                    // ---- transcript header
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Transcript", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        doc?.takeIf { progress == null && it.lines.isNotEmpty() }?.let { d ->
                            Box {
                                TextButton({ exportOpen = true }) { Text("Export") }
                                DropdownMenu(exportOpen, { exportOpen = false }) {
                                    DropdownMenuItem({ Text("Copy text") }, { exportOpen = false; copyText(context, "Transcript", TranscriptExport.write(d, TranscriptFormat.Txt)) })
                                    TranscriptFormat.entries.forEach { f -> DropdownMenuItem({ Text(f.label) }, { exportOpen = false; scope.launch { share(context, rec.name, d, f) } }) }
                                }
                            }
                        }
                    }
                    val d = doc
                    when {
                        !loaded -> Unit
                        progress != null -> {
                            Text("Listening on the phone… ${((progress ?: 0f) * 100).toInt()}% · ${d?.lines?.size ?: 0} lines so far", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator({ progress ?: 0f }, Modifier.fillMaxWidth())
                            OutlinedButton({ job?.cancel() }) { Text("Stop (keeps what's done)") }
                        }
                        d == null || d.lines.isEmpty() && d.complete -> {
                            if (d != null) Text("No speech was found in this recording.", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(::transcribe, enabled = player != null) { Text(if (d == null) "Transcribe on the phone" else "Try again") }
                            Text("Uses Android's on-device speech recognition, in pieces, so recordings of any length are transcribed in full. Nothing is sent anywhere.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> {
                            if (!d.complete) {
                                Text("Transcribed up to ${formatDuration(d.coveredMs)} of ${formatDuration(d.durationMs)}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                OutlinedButton(::transcribe) { Text("Transcribe all again") }
                            }
                            if (d.complete) VoicesRow(d, ::save)
                            Speakers(d, onAdd = { val (n, _) = TranscriptEdit.addSpeaker(d); save(n) }, onRename = { renaming = it })
                            NotesPanel(d) { ms -> seek(ms); if (!playing) toggle() }
                            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Find in transcript") })
                            Text("Tap a line to play from there. Tap its speaker to change who said it. $VOICES_NOTE", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            val d = doc
            if (d != null && progress == null) {
                val hits = if (query.isBlank()) null else TranscriptEdit.search(d, query).toSet()
                itemsIndexed(d.lines, key = { i, l -> "${l.startMs}-$i" }) { i, l ->
                    if (hits == null || i in hits) LineRow(d, i, l, i == current, onSeek = { seek(l.startMs); if (!playing) toggle() },
                        onSpeaker = { save(TranscriptEdit.setSpeaker(d, i, nextSpeaker(d, l.speaker))) }, onEdit = { editing = i })
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    editing?.let { i -> doc?.let { d -> d.lines.getOrNull(i)?.let { l -> EditLine(d, i, l, onDone = { editing = null }, onSave = { save(it); editing = null }) } } }
    if (renamingFile) NameDialog("Rename recording", rec.name, onDone = { renamingFile = false }) { typed -> scope.launch { m.rename(rec.id, typed).onFailure { problem = it.message }; renamingFile = false } }
    renaming?.let { sp -> doc?.let { d -> NameDialog("Name this speaker", d.speakers.getOrNull(sp).orEmpty(), onDone = { renaming = null }) { save(TranscriptEdit.renameSpeaker(d, sp, it)); renaming = null } } }
}

/** The speaker after [current] in the list, then none, so one tap cycles through them. With no speakers yet, the first is made. */
private fun nextSpeaker(d: TranscriptDoc, current: Int?): Int? = when {
    d.speakers.isEmpty() -> null
    current == null -> 0
    current + 1 < d.speakers.size -> current + 1
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Speakers(d: TranscriptDoc, onAdd: () -> Unit, onRename: (Int) -> Unit) {
    val time = TranscriptEdit.speakingTime(d)
    val total = time.values.sum().coerceAtLeast(1)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        d.speakers.forEachIndexed { i, name ->
            val t = time[i] ?: 0
            AssistChip({ onRename(i) }, { Text("$name · ${formatDuration(t)}" + if (t > 0) " (${t * 100 / total}%)" else "") },
                leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(SPEAKER_COLOURS[i % SPEAKER_COLOURS.size])) })
        }
        AssistChip(onAdd, { Text(if (d.speakers.isEmpty()) "Add speakers" else "+ Speaker") })
    }
}

@Composable
private fun LineRow(d: TranscriptDoc, i: Int, l: Line, current: Boolean, onSeek: () -> Unit, onSpeaker: () -> Unit, onEdit: () -> Unit) {
    val colour = l.speaker?.let { SPEAKER_COLOURS[it % SPEAKER_COLOURS.size] }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp))
        .background(if (current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else Color.Transparent)
        .clickable(onClick = onSeek).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(3.dp).height(40.dp).clip(RoundedCornerShape(2.dp)).background(colour ?: MaterialTheme.colorScheme.outlineVariant))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(TranscriptExport.clock(l.startMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(l.speaker?.let { d.speakers.getOrNull(it) } ?: if (d.speakers.isEmpty()) "" else "Who?", style = MaterialTheme.typography.labelMedium, color = colour ?: MaterialTheme.colorScheme.outline,
                    modifier = Modifier.clickable(enabled = d.speakers.isNotEmpty(), onClick = onSpeaker).semantics { contentDescription = "Speaker: tap to change" })
                if (TranscriptEdit.uncertain(l)) Text("unsure", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                if (l.edited) Text("✎ corrected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            Text(l.text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal)
        }
        IconButton(onEdit, Modifier.size(36.dp)) { Icon(Icons.Rounded.Edit, "Correct this line", Modifier.size(18.dp)) }
    }
}

/** Correct a line's words, split it where the cursor is, or join it with the next one. */
@Composable
private fun EditLine(d: TranscriptDoc, i: Int, l: Line, onDone: () -> Unit, onSave: (TranscriptDoc) -> Unit) {
    var value by remember(i) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(l.text)) }
    AlertDialog(onDone, title = { Text("Correct the line at ${TranscriptExport.clock(l.startMs)}") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), minLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ onSave(TranscriptEdit.split(TranscriptEdit.setText(d, i, value.text), i, value.selection.start)) }, enabled = value.selection.start in 1 until value.text.length) { Text("Split at cursor") }
                TextButton({ onSave(TranscriptEdit.mergeNext(TranscriptEdit.setText(d, i, value.text), i)) }, enabled = i < d.lines.lastIndex) { Text("Join with next") }
            }
            Text("The recording is not changed. Corrected lines are marked so they can be told apart from what was recognised.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({ onSave(TranscriptEdit.setText(d, i, value.text)) }) { Text("Save") } }, dismissButton = { TextButton(onDone) { Text("Cancel") } })
}

@Composable
private fun NameDialog(title: String, initial: String, onDone: () -> Unit, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(onDone, title = { Text(title) }, text = { OutlinedTextField(v, { v = it.take(40) }, singleLine = true) },
        confirmButton = { TextButton({ onSave(v) }, enabled = v.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onDone) { Text("Cancel") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(tags: List<String>, onChange: (List<String>) -> Unit) {
    var typing by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { t -> AssistChip({ onChange(tags - t) }, { Text("#$t  ✕") }) }
    }
    OutlinedTextField(typing, { v -> if (v.endsWith(" ") || v.endsWith(",")) { onChange(tags + v.trimEnd(' ', ',')); typing = "" } else typing = v },
        Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Add a tag (space to add)") },
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (typing.isNotBlank()) { onChange(tags + typing); typing = "" } }),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done))
}

/** The recording's shape: tap or drag to jump, played part coloured, bookmarks as pins, and (with a transcript) speaker colours underneath. */
@Composable
private fun Waveform(
    peaks: List<Float>, played: Float, marks: List<Float>, doc: TranscriptDoc?, duration: Long, modifier: Modifier,
    selection: Pair<Float, Float>? = null, onDragSelection: (Float, Float?) -> Unit = { _, _ -> }, onSeek: (Float) -> Unit,
) {
    val base = MaterialTheme.colorScheme.outlineVariant
    val playedColour = MaterialTheme.colorScheme.primary
    val selColour = MaterialTheme.colorScheme.tertiary
    val selecting by androidx.compose.runtime.rememberUpdatedState(selection != null)
    val seekNow by androidx.compose.runtime.rememberUpdatedState(onSeek)
    val dragNow by androidx.compose.runtime.rememberUpdatedState(onDragSelection)
    Canvas(modifier.semantics { contentDescription = if (selection != null) "Waveform with a clip chosen. Drag to move its nearer edge." else "Waveform. Tap or drag to jump to a moment." }
        .pointerInput(Unit) { detectTapGestures { seekNow((it.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
            var from: Float? = null
            detectHorizontalDragGestures(onDragStart = { from = (it.x / size.width).coerceIn(0f, 1f) }, onDragEnd = { from = null }) { c, _ ->
                val f = (c.position.x / size.width).coerceIn(0f, 1f)
                if (selecting) dragNow(f, from) else seekNow(f)
            }
        }) {
        selection?.let { (a, b) ->
            drawRect(selColour.copy(alpha = 0.18f), Offset(size.width * a, 0f), Size(size.width * (b - a), size.height))
            drawRect(selColour, Offset(size.width * a - 2f, 0f), Size(4f, size.height)); drawRect(selColour, Offset(size.width * b - 2f, 0f), Size(4f, size.height))
        }
        val n = peaks.size.coerceAtLeast(1)
        val slot = size.width / n
        val w = (slot * 0.7f).coerceAtLeast(1f)
        val trackH = size.height - 10f
        peaks.forEachIndexed { i, v ->
            val h = (v.coerceAtLeast(0.04f) * trackH)
            drawRoundRect(if ((i + 0.5f) / n <= played) playedColour else base, Offset(i * slot + (slot - w) / 2, (trackH - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
        doc?.lines?.forEach { l ->
            val c = l.speaker?.let { SPEAKER_COLOURS[it % SPEAKER_COLOURS.size] } ?: return@forEach
            drawRect(c, Offset(size.width * l.startMs / duration, size.height - 6f), Size((size.width * (l.endMs - l.startMs) / duration).coerceAtLeast(1f), 6f))
        }
        marks.forEach { f -> drawRect(RED, Offset(size.width * f - 1f, 0f), Size(2f, trackH)) }
        drawRect(playedColour, Offset(size.width * played - 1f, 0f), Size(2f, trackH))
    }
}

/** Writes the transcript in [f] to a private file and offers it to other apps. Only when you choose; nothing is sent by itself. */
private suspend fun share(context: android.content.Context, name: String, d: TranscriptDoc, f: TranscriptFormat) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "transcripts").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        File(dir, AudioConverter.baseName(name) + "." + f.ext).apply { writeText(TranscriptExport.write(d, f, name)) }
    }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "$name transcript").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share transcript"))
}

/** Offers the recording file itself to another app; only when you tap Share. */
private fun shareRecording(context: android.content.Context, r: Recording) {
    val uri = Uri.parse(r.uri)
    val send = Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, r.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(r.name, uri) }
    runCatching { context.startActivity(Intent.createChooser(send, "Share recording")) }.orSay(context)
}
