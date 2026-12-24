package app.ultimate.recorder

import app.ultimate.core.glassFill
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.AudioProbe
import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.OutFormat
import app.ultimate.core.JobLog
import app.ultimate.core.formatBytes
import app.ultimate.core.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private val RED = Color(0xFFE53935)

/**
 * Everything the list of recordings can do with them: play one inline, rename, share the file as it is or as an MP3, save a copy
 * anywhere through Android's file picker, join several into one, favourite, and delete with Undo. Nothing leaves the phone unless
 * you share it.
 */
@Stable
class RecordingActions(private val context: Context, private val m: RecorderManager, private val scope: CoroutineScope, val snack: SnackbarHostState) {
    var selected by mutableStateOf(emptySet<String>())
    /** Deleted from view but not yet from storage, so Undo is instant. */
    var pending by mutableStateOf(emptySet<String>())
    /** A long job (convert, join) and how far it is. */
    var busy by mutableStateOf<Pair<String, Float>?>(null)
    var sheet by mutableStateOf<String?>(null)
    var renaming by mutableStateOf<String?>(null)
    private var job: Job? = null
    internal var askDelete: (List<Recording>) -> Unit = {}

    val selecting get() = selected.isNotEmpty()
    fun toggle(id: String) { selected = RecordingListMath.toggle(selected, id) }
    fun clear() { selected = emptySet() }
    private fun chosen(): List<Recording> = m.recordings.value.filter { it.id in selected }

    fun share(list: List<Recording>) {
        if (list.isEmpty()) return
        val uris = list.map { Uri.parse(it.uri) }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]).putExtra(Intent.EXTRA_SUBJECT, list[0].name)
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.setType("audio/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(list[0].name, uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
        runCatching { context.startActivity(Intent.createChooser(send, if (uris.size == 1) "Share recording" else "Share ${uris.size} recordings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { say("No app here can take audio files.") }
    }
    fun shareSelected() = share(chosen())

    /** Makes an MP3 or WAV of each recording (saved in Music/Ultimate), then shares them if [thenShare]. */
    fun convert(list: List<Recording>, format: OutFormat, thenShare: Boolean) = run("Making ${format.label}") { progress ->
        val conv = AudioConverter(context)
        val out = list.mapIndexed { i, r ->
            val source = withContext(Dispatchers.IO) { AudioProbe.probe(context, Uri.parse(r.uri)).audio } ?: error("${r.name} can't be read")
            val s = AudioSettings(format = format, kbps = if (format == OutFormat.Mp3) (if (source.channels == 1) 128 else 192) else 192, mono = source.channels == 1)
            conv.convert(listOf(app.ultimate.audio.engine.ConvertInput(Uri.parse(r.uri), r.name, source)), s, JobLog()) { f, _ -> progress((i + f) / list.size) }
        }
        if (thenShare) {
            val uris = out.map { it.uri }
            val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            send.setType(format.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri(out[0].displayName, uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
            context.startActivity(Intent.createChooser(send, "Share ${format.label}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            say("Also saved in Music/Ultimate.")
        } else say(if (out.size == 1) "Saved ${out[0].displayName} in Music/Ultimate." else "Saved ${out.size} ${format.label} files in Music/Ultimate.")
    }

    /** Joins the chosen recordings, oldest first, into one new recording; the originals stay as they are. */
    fun join(list: List<Recording>) = run("Joining ${list.size} recordings") { progress ->
        val order = RecordingListMath.joinOrder(list)
        val inputs = withContext(Dispatchers.IO) {
            order.map { r -> app.ultimate.audio.engine.ConvertInput(Uri.parse(r.uri), r.name, AudioProbe.probe(context, Uri.parse(r.uri)).audio ?: error("${r.name} can't be read")) }
        }
        val mono = inputs.all { it.source.channels == 1 }
        val kbps = (inputs.maxOf { it.source.bitrate } / 1000).coerceIn(64, 192)
        val c = AudioConverter(context).convert(inputs, AudioSettings(format = OutFormat.M4a, kbps = kbps, mono = mono), JobLog()) { f, _ -> progress(f) }
        m.adopt(c.uri.toString(), RecordingListMath.joinedName(order), c.durationMs, c.bytes, c.peaks, order.first().preset)
        clear()
        say("Joined into “${RecordingListMath.joinedName(order)}”.")
    }

    fun favourite(list: List<Recording>) {
        val on = list.any { !it.favorite }
        scope.launch { list.forEach { r -> m.edit(r.id) { it.copy(favorite = on) } } }
    }

    /**
     * Hides the recordings at once and deletes the files when the Undo moment passes (or the screen closes). If Android won't let
     * Ultimate delete a file it no longer owns (after a reinstall), Android's own prompt asks you.
     */
    fun delete(list: List<Recording>) {
        if (list.isEmpty()) return
        val ids = list.map { it.id }.toSet()
        pending = pending + ids
        clear(); sheet = null
        scope.launch {
            var undone = false
            try {
                undone = snack.showSnackbar(if (list.size == 1) "Deleted “${list[0].name}”" else "Deleted ${list.size} recordings", "Undo", withDismissAction = false, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
            } finally {
                withContext(NonCancellable) {
                    if (undone) pending = pending - ids
                    else {
                        val failed = list.filterNot { m.remove(it.id, deleteFile = true) }
                        pending = pending - (ids - failed.map { it.id }.toSet())
                        if (failed.isNotEmpty()) askDelete(failed)
                    }
                }
            }
        }
    }
    fun deleteSelected() = delete(chosen())
    internal fun restore(list: List<Recording>) { pending = pending - list.map { it.id }.toSet() }

    fun rename(id: String, typed: String) = scope.launch {
        m.rename(id, typed).onFailure { say(it.message ?: "Couldn't rename it.") }
        renaming = null
    }

    fun copyTo(r: Recording, target: Uri) = run("Saving a copy") { progress ->
        withContext(Dispatchers.IO) {
            val total = r.bytes.coerceAtLeast(1)
            context.contentResolver.openInputStream(Uri.parse(r.uri))!!.use { input ->
                context.contentResolver.openOutputStream(target, "w")!!.use { out ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; progress(done.toFloat() / total) }
                }
            }
        }
        say("Saved a copy of “${r.name}”.")
    }

    fun cancel() { job?.cancel() }

    private fun run(label: String, work: suspend (progress: (Float) -> Unit) -> Unit) {
        if (job?.isActive == true) { say("One thing at a time: ${busy?.first ?: "busy"}…"); return }
        busy = label to 0f
        job = scope.launch {
            try { work { f -> busy = label to f.coerceIn(0f, 1f) } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { say(e.message ?: "$label didn't work.") }
            finally { busy = null; job = null }
        }
    }

    private fun say(text: String) { scope.launch { snack.showSnackbar(text, withDismissAction = true) } }
}

@Composable
fun rememberRecordingActions(m: RecorderManager, snack: SnackbarHostState): RecordingActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val a = remember(m) { RecordingActions(context.applicationContext, m, scope, snack) }
    var asking by remember { mutableStateOf<List<Recording>>(emptyList()) }
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val list = asking; asking = emptyList()
        scope.launch { if (res.resultCode == Activity.RESULT_OK) list.forEach { m.forget(it.id) }; a.restore(list) }
    }
    a.askDelete = { list ->
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            asking = list
            prompt.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(context.contentResolver, list.map { Uri.parse(it.uri) }).intentSender).build())
        }.onFailure { a.restore(list) } else a.restore(list)
    }
    return a
}

/** One player for the whole list, so tapping play on another recording stops the first. */
@Stable
class InlinePlayer(private val context: Context) {
    var playingId by mutableStateOf<String?>(null); private set
    var position by mutableLongStateOf(0L); private set
    private var player: MediaPlayer? = null

    fun toggle(r: Recording) {
        if (playingId == r.id) { stop(); return }
        stop()
        val p = MediaPlayer()
        runCatching {
            p.setDataSource(context, Uri.parse(r.uri))
            p.setOnPreparedListener { it.start() }
            p.setOnCompletionListener { stop() }
            p.setOnErrorListener { _, _, _ -> stop(); true }
            p.prepareAsync()
            player = p; playingId = r.id; position = 0
        }.onFailure { runCatching { p.release() } }
    }

    fun tick() { position = runCatching { player?.takeIf { it.isPlaying }?.currentPosition?.toLong() }.getOrNull() ?: position }

    fun stop() { player?.let { runCatching { it.release() } }; player = null; playingId = null; position = 0 }
}

@Composable
fun rememberInlinePlayer(): InlinePlayer {
    val context = LocalContext.current
    val p = remember { InlinePlayer(context.applicationContext) }
    DisposableEffect(p) { onDispose { p.stop() } }
    LaunchedEffect(p.playingId) { while (p.playingId != null && isActive) { p.tick(); delay(80) } }
    return p
}

/** Every recording, searchable by name, tag or what was said, grouped by day, with each one's actions a tap or swipe away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingList(m: RecorderManager, a: RecordingActions, onOpen: (String) -> Unit) {
    val all by m.recordings.collectAsStateWithLifecycle()
    if (all.isEmpty()) return
    val app = LocalContext.current.applicationContext as app.ultimate.UltimateApp
    val transcripts by app.transcripts.all.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var favs by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(RecSort.Newest) }
    val player = rememberInlinePlayer()
    val now = remember(all) { System.currentTimeMillis() }
    val shown = remember(all, query, favs, transcripts, sort, a.pending) {
        RecordingListMath.sort(RecordingListMath.visible(RecorderMath.search(all, query, favs, transcripts), a.pending), sort)
    }
    val groups = remember(shown, sort, now) { RecordingListMath.groups(shown.take(200), sort, now) }
    LaunchedEffect(a.pending, player.playingId) { if (player.playingId in a.pending) player.stop() }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recordings", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("${shown.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search names, tags and what was said") },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(favs, { favs = !favs }, { Text("★ Favourites") })
            RecSort.entries.forEach { s -> FilterChip(sort == s, { sort = s }, { Text(s.label) }) }
        }
        if (shown.isEmpty()) Text("Nothing matches.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (!a.selecting) Text("Swipe right to favourite, left to delete. Hold to choose several.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        groups.forEach { (label, list) ->
            if (label.isNotEmpty()) Text(label, Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            list.forEach { r ->
                key(r.id) {
                    RecordingRow(r, transcripts.containsKey(r.uri), a, player, onOpen)
                }
            }
        }
    }

    // Kept here, not in the sheet: the sheet closes before Android's file picker answers, and the answer must still find its way back.
    var copying by rememberSaveable { mutableStateOf<String?>(null) }
    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        val r = all.firstOrNull { it.id == copying }; copying = null
        if (uri != null && r != null) a.copyTo(r, uri)
    }
    a.sheet?.let { id -> all.firstOrNull { it.id == id }?.let { r -> ActionSheet(r, a, onOpen) { copying = r.id; saveCopy.launch(RecordingListMath.fileName(r.name, "m4a")) } } ?: run { a.sheet = null } }
    a.renaming?.let { id -> all.firstOrNull { it.id == id }?.let { r -> RenameDialog(r.name, { a.renaming = null }) { a.rename(id, it) } } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun RecordingRow(r: Recording, transcribed: Boolean, a: RecordingActions, player: InlinePlayer, onOpen: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); a.favourite(listOf(r)); false }
            SwipeToDismissBoxValue.EndToStart -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); a.delete(listOf(r)); true }
            SwipeToDismissBoxValue.Settled -> true
        }
    }, positionalThreshold = { it * 0.35f })
    val chosen = r.id in a.selected
    val bg by animateColorAsState(if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "chosen")
    SwipeToDismissBox(state, enableDismissFromStartToEnd = !a.selecting, enableDismissFromEndToStart = !a.selecting, backgroundContent = {
        val dir = state.dismissDirection
        val fav = dir == SwipeToDismissBoxValue.StartToEnd
        val armed = state.targetValue != SwipeToDismissBoxValue.Settled
        val colour by animateColorAsState(when { dir == SwipeToDismissBoxValue.Settled -> Color.Transparent; fav -> Color(0xFFFFB300); else -> RED }.copy(alpha = if (armed) 1f else 0.55f), label = "swipe")
        val pop by animateFloatAsState(if (armed) 1.25f else 0.9f, spring(Spring.DampingRatioMediumBouncy), label = "pop")
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(colour).padding(horizontal = 22.dp), contentAlignment = if (fav) Alignment.CenterStart else Alignment.CenterEnd) {
            if (dir != SwipeToDismissBoxValue.Settled) Icon(if (fav) (if (r.favorite) Icons.Rounded.StarBorder else Icons.Rounded.Star) else Icons.Rounded.Delete, null, Modifier.scale(pop), tint = Color.White)
        }
    }) {
        val playing = player.playingId == r.id
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).background(bg)
                .combinedClickable(
                    onClickLabel = if (a.selecting) "Choose" else "Open",
                    onLongClickLabel = "Choose several",
                    onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); a.toggle(r.id) },
                ) { if (a.selecting) a.toggle(r.id) else onOpen(r.id) }
                .padding(vertical = 8.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                if (a.selecting) Icon(if (chosen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (chosen) "Chosen" else "Not chosen",
                    tint = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                else {
                    val f = RecordingListMath.played(if (playing) player.position else 0, r.durationMs)
                    val track = MaterialTheme.colorScheme.surfaceVariant
                    Canvas(Modifier.size(44.dp)) {
                        drawCircle(track)
                        if (playing) drawArc(RED, -90f, 360f * f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                    }
                    IconButton({ player.toggle(r) }, Modifier.size(44.dp)) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Stop" else "Play ${r.name}") }
                }
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text((if (r.favorite) "★ " else "") + r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(buildString {
                    append(formatDuration(if (playing) player.position else r.durationMs))
                    if (playing) append(" / ").append(formatDuration(r.durationMs))
                    append(" · ").append(formatBytes(r.bytes))
                    append(" · ").append(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(r.createdAt)))
                    if (r.bookmarks.isNotEmpty()) append(" · ${r.bookmarks.size} bookmark${if (r.bookmarks.size == 1) "" else "s"}")
                    if (transcribed) append(" · transcript")
                    if (r.tags.isNotEmpty()) append(" · " + r.tags.joinToString(" ") { "#$it" })
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MiniWave(r.peaks, if (playing) RecordingListMath.played(player.position, r.durationMs) else -1f, Modifier.padding(top = 4.dp).fillMaxWidth().height(16.dp))
            }
            if (!a.selecting) IconButton({ a.sheet = r.id }) { Icon(Icons.Rounded.MoreVert, "More for ${r.name}") }
        }
    }
}

@Composable
private fun MiniWave(peaks: List<Float>, played: Float, modifier: Modifier) {
    val idle = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val n = peaks.size.coerceAtLeast(1); val step = size.width / n; val w = (step * 0.7f).coerceAtLeast(1f)
        peaks.forEachIndexed { i, v ->
            val h = v.coerceAtLeast(0.08f) * size.height
            val on = played >= 0 && i.toFloat() / n <= played
            drawRoundRect(if (on) RED else if (played >= 0) idle else RED.copy(alpha = 0.55f), Offset(i * step, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Everything for one recording, in plain words, from its ⋮ button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionSheet(r: Recording, a: RecordingActions, onOpen: (String) -> Unit, onSaveCopy: () -> Unit) {
    fun close() { a.sheet = null }
    ModalBottomSheet(onDismissRequest = ::close) {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(r.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${formatDuration(r.durationMs)} · ${formatBytes(r.bytes)} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.createdAt))}" +
                (if (r.preset.isNotEmpty()) " · ${r.preset}" else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MiniWave(r.peaks, -1f, Modifier.padding(vertical = 12.dp).fillMaxWidth().height(36.dp))
        }
        val c = ListItemDefaults.colors(containerColor = Color.Transparent)
        @Composable fun Action(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String? = null, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) =
            ListItem({ Text(title, color = tint) }, Modifier.clickable(onClick = onClick), supportingContent = sub?.let { { Text(it) } },
                leadingContent = { Icon(icon, null, tint = tint) }, colors = c)
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Action(Icons.Rounded.OpenInFull, "Open", "Play, bookmark, clip and transcribe") { close(); onOpen(r.id) }
            Action(Icons.Rounded.Share, "Share", "The recording as it is (M4A)") { close(); a.share(listOf(r)) }
            Action(Icons.Rounded.AudioFile, "Share as MP3", "Plays everywhere; a copy is kept in Music/Ultimate") { close(); a.convert(listOf(r), OutFormat.Mp3, thenShare = true) }
            Action(Icons.Rounded.SaveAlt, "Save a copy to…", "Downloads, Drive, a USB stick — any folder you pick") { close(); onSaveCopy() }
            Action(Icons.Rounded.AudioFile, "Save as WAV", "Uncompressed, for editing on a computer") { close(); a.convert(listOf(r), OutFormat.Wav, thenShare = false) }
            Action(Icons.Rounded.DriveFileRenameOutline, "Rename") { close(); a.renaming = r.id }
            Action(if (r.favorite) Icons.Rounded.StarBorder else Icons.Rounded.Star, if (r.favorite) "Remove from favourites" else "Add to favourites") { close(); a.favourite(listOf(r)) }
            Action(Icons.Rounded.Delete, "Delete", "You can undo for a few seconds", tint = MaterialTheme.colorScheme.error) { a.delete(listOf(r)) }
        }
      }
    }
}

@Composable
private fun RenameDialog(initial: String, onDone: () -> Unit, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(0, initial.length))) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(onDone, title = { Text("Rename") }, text = {
        OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true)
    }, confirmButton = { TextButton({ onSave(v.text) }, enabled = v.text.isNotBlank() && v.text.trim() != initial) { Text("Rename") } }, dismissButton = { TextButton(onDone) { Text("Cancel") } })
}

/** The bar that rises when several recordings are chosen, and the progress of a long job; both sit above the navigation bar. */
@Composable
fun RecordingBottomBar(a: RecordingActions, m: RecorderManager) {
    val all by m.recordings.collectAsStateWithLifecycle()
    Column(Modifier.navigationBarsPadding()) {
        AnimatedVisibility(a.busy != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val b = a.busy
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${b?.first ?: ""}… ${((b?.second ?: 0f) * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    LinearProgressIndicator({ b?.second ?: 0f }, Modifier.fillMaxWidth().padding(top = 6.dp))
                }
                TextButton(a::cancel) { Text("Cancel") }
            }
        }
        AnimatedVisibility(a.selecting, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val chosen = all.filter { it.id in a.selected }
            var more by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(12.dp).graphicsLayer { shadowElevation = 12f; shape = RoundedCornerShape(24.dp); clip = true }
                .glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(a::clear) { Icon(Icons.Rounded.Close, "Stop choosing") }
                RecordingListMath.summary(chosen).split(" · ", limit = 2).let { parts ->
                    Column(Modifier.weight(1f)) {
                        Text(parts[0], style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        parts.getOrNull(1)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                IconButton(a::shareSelected) { Icon(Icons.Rounded.Share, "Share") }
                IconButton({ a.favourite(chosen) }) { Icon(if (chosen.all { it.favorite }) Icons.Rounded.StarBorder else Icons.Rounded.Star, "Favourite") }
                Box {
                    IconButton({ more = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem({ Text("Join into one recording") }, { more = false; a.join(chosen) }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.CallMerge, null) }, enabled = chosen.size >= 2)
                        DropdownMenuItem({ Text("Share as MP3") }, { more = false; a.convert(chosen, OutFormat.Mp3, thenShare = true) }, leadingIcon = { Icon(Icons.Rounded.AudioFile, null) })
                        DropdownMenuItem({ Text("Choose all") }, { more = false; a.selected = all.filter { it.id !in a.pending }.map { it.id }.toSet() }, leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) })
                    }
                }
                IconButton(a::deleteSelected) { Icon(Icons.Rounded.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
