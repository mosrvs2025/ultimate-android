package app.ultimate.audio.edit

import android.net.Uri
import app.ultimate.UltimateApp
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.AudioEntry
import app.ultimate.audio.engine.AudioProbe
import app.ultimate.audio.model.OutFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** How a file is read for editing: how many parts at once, and the wave shown while it is read. Pure, so it is tested. */
object EditLoad {
    const val COLUMNS = 96
    /** Files shorter than this are read in one go: splitting a short file saves little. */
    const val SPLIT_FROM_MS = 90_000L

    /**
     * Only formats whose seeking lands exactly where the timestamps say are read in parts: an MP3 without a frame index seeks by
     * estimate, so its parts could overlap or leave gaps where they join. Those are read in one go (still quick).
     */
    private val EXACT_SEEK = setOf("audio/mp4a-latm", "audio/flac", "audio/raw")

    fun parts(durationMs: Long, cores: Int, mime: String): Int =
        if (durationMs < SPLIT_FROM_MS || mime.lowercase() !in EXACT_SEEK) 1 else (cores / 2).coerceIn(2, 4)

    /**
     * [columns] heights (0..1) across the whole file, from each part's peaks so far (one peak per 10 ms, from the part's start).
     * Columns not yet read are 0.
     */
    /**
     * Decodes [src] into a working copy in [dir], in [parts] side by side (each on its own decoder), calling [onProgress] about
     * every 70 ms with the wave so far and how much of the file (ms) has been read.
     */
    suspend fun read(
        converter: AudioConverter, uri: Uri, src: app.ultimate.audio.model.AudioSource, dir: File, maxCh: Int, parts: Int,
        onProgress: (wave: FloatArray, doneMs: Long) -> Unit,
    ): PcmCache = kotlinx.coroutines.coroutineScope {
        val bounds = LongArray(parts + 1) { src.durationMs * it / parts }
        val builders = List(parts) { PcmCache.Builder(File(dir, "part-$it-${UUID.randomUUID()}.pcm"), maxCh) }
        val fractions = FloatArray(parts)
        fun publish() {
            val doneMs = (0 until parts).sumOf { ((bounds[it + 1] - bounds[it]) * fractions[it]).toLong() }
            onProgress(wave(builders.map { it.peaksSoFar() }, bounds, COLUMNS), doneMs)
        }
        val ticker = launch(Dispatchers.Default) { while (true) { publish(); kotlinx.coroutines.delay(70) } }
        try {
            builders.mapIndexed { i, b ->
                launch(Dispatchers.IO) {
                    converter.decodeAll(uri, src, { f -> fractions[i] = f }, bounds[i], if (i == parts - 1) -1 else bounds[i + 1]) { pcm, n, r, ch -> b.add(pcm, n, r, ch) }
                    fractions[i] = 1f
                }
            }.forEach { it.join() }
        } catch (e: Throwable) {
            builders.forEach { it.abandon() }
            throw e
        } finally {
            ticker.cancel()
        }
        publish()
        withContext(Dispatchers.IO) {
            if (parts == 1) builders[0].build() else PcmCache.merge(builders.map { it.part() }, File(dir, "${UUID.randomUUID()}.pcm"))
        }
    }

    fun wave(parts: List<FloatArray>, boundsMs: LongArray, columns: Int): FloatArray {
        val total = boundsMs.last().coerceAtLeast(1)
        val out = FloatArray(columns)
        for (col in 0 until columns) {
            val a = total * col / columns; val b = maxOf(a + 1, total * (col + 1) / columns)
            var m = 0f
            for (i in parts.indices) {
                val s = boundsMs[i]; val e = boundsMs[i + 1]
                if (b <= s || a >= e) continue
                val p = parts[i]
                val from = ((maxOf(a, s) - s) / 10).toInt(); val to = ((minOf(b, e) - s + 9) / 10).toInt().coerceAtMost(p.size)
                for (k in from until to) if (p[k] > m) m = p[k]
            }
            out[col] = m
        }
        return out
    }
}

/** Everything the editor screen shows, in one value. */
data class EditorState(
    val phase: Phase = Phase.Empty,
    val name: String = "",
    val edit: Edit = Edit(emptyList()),
    /** The part picked by dragging, in output frames; null when nothing is picked. */
    val selection: Span? = null,
    val playhead: Long = 0,
    val playing: Boolean = false,
    val loop: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    /** A short line about the last change ("Faded in 3.0 s"), shown briefly. */
    val toast: String? = null,
    val save: SaveState = SaveState.Idle,
    val rate: Int = 44100,
    val channels: Int = 2,
) {
    sealed interface Phase {
        data object Empty : Phase
        /** [wave] is the sound read so far, column by column (zeros where not yet read); [speed] how many times faster than real time. */
        data class Loading(val fraction: Float, val wave: FloatArray = FloatArray(0), val speed: Float? = null, val parts: Int = 1) : Phase
        data object Ready : Phase
        data class Failed(val message: String) : Phase
    }

    sealed interface SaveState {
        data object Idle : SaveState
        data class Saving(val fraction: Float) : SaveState
        data class Done(val entry: AudioEntry) : SaveState
        data class Failed(val message: String) : SaveState
    }
}

/** What the person can do to the sound; each makes one undo step. */
enum class EditAction(val label: String, val needsSelection: Boolean) {
    Trim("Keep", true), Delete("Delete", true), FadeIn("Fade in", false), FadeOut("Fade out", false),
    Louder("Louder", false), Quieter("Quieter", false), Silence("Silence", true), Duplicate("Repeat", true),
    Normalize("Even out", false), RemovePauses("Cut pauses", false),
}

class EditorController(private val app: UltimateApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val converter by lazy { AudioConverter(app) }
    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private var cache: PcmCache? = null
    private var player: EditPlayer? = null
    private var history: EditHistory? = null
    private var loadJob: Job? = null
    private var saveJob: Job? = null
    private var toastJob: Job? = null
    private var openedUri: Uri? = null

    val peaks: FloatArray get() = cache?.peaks ?: FloatArray(0)
    val block: Int get() = cache?.block ?: 1

    /** Opens [uri] (an audio file, or a video for its sound). Opening the same file again keeps the edit as it is. */
    fun open(uri: Uri, nameHint: String? = null) {
        if (uri == openedUri && _state.value.phase !is EditorState.Phase.Failed) return
        close()
        openedUri = uri
        _state.value = EditorState(phase = EditorState.Phase.Loading(0f), name = nameHint ?: "")
        loadJob = scope.launch {
            try {
                val picked = withContext(Dispatchers.IO) { AudioProbe.probe(app, uri) }
                val src = picked.audio ?: throw java.io.IOException("This file has no sound to edit")
                _state.update { it.copy(name = nameHint ?: picked.name) }
                val dir = File(app.cacheDir, "edit").apply { mkdirs(); listFiles()?.forEach { f -> f.delete() } }
                // Two channels at most; past an hour, one, so the working copy stays a sensible size.
                val maxCh = if (src.durationMs > 60 * 60_000L) 1 else 2
                val c = try { read(uri, src, dir, maxCh, EditLoad.parts(src.durationMs, Runtime.getRuntime().availableProcessors(), src.mime)) }
                    catch (e: CancellationException) { throw e }
                    // Some phones can't run several decoders at once: read it in one go instead.
                    catch (e: Throwable) { if (EditLoad.parts(src.durationMs, Runtime.getRuntime().availableProcessors(), src.mime) > 1) read(uri, src, dir, maxCh, 1) else throw e }
                cache = c
                val h = EditHistory(Edit.whole(c.frames)); history = h
                player = EditPlayer(c).also { p -> p.setEdit(h.current); p.onEnd = { scope.launch { _state.update { s -> s.copy(playing = false, playhead = if (s.loop) s.playhead else p.position) } } } }
                _state.update { it.copy(phase = EditorState.Phase.Ready, edit = h.current, rate = c.rate, channels = c.channels) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                openedUri = null
                _state.update { it.copy(phase = EditorState.Phase.Failed(e.message?.take(160) ?: "Couldn't open this file")) }
            }
        }
    }

    private suspend fun read(uri: Uri, src: app.ultimate.audio.model.AudioSource, dir: File, maxCh: Int, parts: Int): PcmCache {
        val started = android.os.SystemClock.elapsedRealtime()
        return EditLoad.read(converter, uri, src, dir, maxCh, parts) { wave, doneMs ->
            val elapsed = android.os.SystemClock.elapsedRealtime() - started
            val speed = if (elapsed > 400 && doneMs > 0) doneMs.toFloat() / elapsed else null
            _state.update { s -> s.copy(phase = EditorState.Phase.Loading((doneMs.toFloat() / src.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f), wave, speed, parts)) }
        }
    }

    /** Opens a result from the library. */
    fun openEntry(id: String): Boolean {
        val e = app.audioStore.entries.value.firstOrNull { it.id == id } ?: return false
        open(Uri.parse(e.uri), e.displayName)
        return true
    }

    /** Closes the file and throws away the working copy (never the file itself). */
    fun close() {
        loadJob?.cancel(); saveJob?.cancel()
        player?.release(); player = null
        cache?.close(); cache = null
        history = null; openedUri = null; savedEdit = null
        _state.value = EditorState()
    }

    // ── selection and playhead ──

    fun select(span: Span?) {
        val len = _state.value.edit.length
        val s = span?.clamp(len)?.takeIf { it.frames > 0 }
        _state.update { it.copy(selection = s) }
    }

    fun selectAll() = select(Span(0, _state.value.edit.length))

    fun seek(frame: Long) {
        val f = frame.coerceIn(0, _state.value.edit.length)
        val p = player
        if (p != null && p.playing) {
            p.play(f, loopSpan())
            // Playing a pick stops at its end; a seek outside the pick plays on to the end instead.
            stopJob?.cancel()
            _state.value.selection?.let { sel -> if (!_state.value.loop && f in sel.start until sel.end) playUntil(sel.end) }
        }
        _state.update { it.copy(playhead = f) }
    }

    /** The heard position while playing, read by the screen every frame. */
    fun livePosition(): Long = player?.takeIf { it.playing }?.position ?: _state.value.playhead

    // ── transport ──

    fun togglePlay() {
        val p = player ?: return
        val s = _state.value
        if (p.playing) {
            stopJob?.cancel()
            val at = p.pause()
            _state.update { it.copy(playing = false, playhead = at.coerceIn(0, it.edit.length)) }
        } else {
            val sel = s.selection
            // Play the picked part when there is one (from its start unless the playhead is inside it), else from the playhead.
            val from = when {
                sel != null && s.playhead in sel.start until sel.end -> s.playhead
                sel != null -> sel.start
                s.playhead >= s.edit.length -> 0
                else -> s.playhead
            }
            p.play(from, loopSpan() ?: sel?.let { if (s.loop) it else null })
            if (sel != null && !s.loop) playUntil(sel.end)
            _state.update { it.copy(playing = true, playhead = from) }
        }
    }

    /** Stops at [end] (the end of the picked part) when not looping. */
    private var stopJob: Job? = null
    private fun playUntil(end: Long) {
        stopJob?.cancel()
        stopJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(15)
                val p = player ?: break
                if (!p.playing) break
                if (p.position >= end) { p.pause(); _state.update { it.copy(playing = false, playhead = end) }; break }
            }
        }
    }

    private fun loopSpan(): Span? = _state.value.let { s -> if (s.loop) s.selection ?: Span(0, s.edit.length) else null }

    fun toggleLoop() {
        _state.update { it.copy(loop = !it.loop) }
        val p = player ?: return
        if (p.playing) { val at = p.pause(); p.play(at, loopSpan()); _state.update { it.copy(playing = true) } }
    }

    fun skipToStart() = seek(_state.value.selection?.start ?: 0)

    fun nudge(ms: Long) {
        val s = _state.value
        seek(livePosition() + ms * s.rate / 1000)
    }

    // ── edits ──

    fun can(action: EditAction): Boolean {
        val s = _state.value
        if (s.phase != EditorState.Phase.Ready) return false
        val sel = s.selection
        return when (action) {
            EditAction.Trim -> sel != null && sel.frames < s.edit.length
            EditAction.Delete -> sel != null && sel.frames < s.edit.length
            else -> !action.needsSelection || sel != null
        }
    }

    fun apply(action: EditAction) {
        val h = history ?: return
        val c = cache ?: return
        if (!can(action)) return
        val s = _state.value
        val e = s.edit
        val sel = s.selection
        val whole = Span(0, e.length)
        val fadeLen = minOf(3L * c.rate, e.length / 3)
        var newSel: Span? = sel
        var head = s.playhead
        var note: String
        val out = when (action) {
            EditAction.Trim -> { newSel = null; head = 0; note = "Kept ${EditTime.of(sel!!.frames, c.rate)}"; EditOps.trim(e, sel) }
            EditAction.Delete -> { newSel = null; head = sel!!.start; note = "Deleted ${EditTime.of(sel.frames, c.rate)}"; EditOps.delete(e, sel) }
            EditAction.FadeIn -> { val sp = sel ?: Span(0, fadeLen); note = "Faded in over ${EditTime.of(sp.frames, c.rate)}"; EditOps.fadeIn(e, sp) }
            EditAction.FadeOut -> { val sp = sel ?: Span(e.length - fadeLen, e.length); note = "Faded out over ${EditTime.of(sp.frames, c.rate)}"; EditOps.fadeOut(e, sp) }
            EditAction.Louder -> { note = if (sel == null) "Everything 3 dB louder" else "3 dB louder"; EditOps.gain(e, sel ?: whole, DB3) }
            EditAction.Quieter -> { note = if (sel == null) "Everything 3 dB quieter" else "3 dB quieter"; EditOps.gain(e, sel ?: whole, 1f / DB3) }
            EditAction.Silence -> { note = "Silenced ${EditTime.of(sel!!.frames, c.rate)}"; EditOps.silence(e, sel) }
            EditAction.Duplicate -> { newSel = Span(sel!!.end, sel.end + sel.frames); note = "Repeated ${EditTime.of(sel.frames, c.rate)}"; EditOps.duplicate(e, sel) }
            EditAction.Normalize -> { note = "Evened out: loudest moment just under the top"; EditOps.normalize(e, c.peaks, c.block) }
            EditAction.RemovePauses -> {
                val r = EditOps.removePauses(e, c.peaks, c.block, c.rate, EditOps.quietLevel(c.peaks))
                newSel = null; head = 0
                note = if (r.length == e.length) "No long pauses found" else "Cut ${EditTime.of(e.length - r.length, c.rate)} of pauses"
                r
            }
        }
        if (out == e) { flash(if (action == EditAction.RemovePauses) note else "Nothing to change"); return }
        h.push(out, action.label)
        commit(out, newSel, head)
        flash(note)
    }

    fun undo() { val h = history ?: return; val label = h.undoLabel; commit(h.undo(), null, null); label?.let { flash("Undid $it") } }
    fun redo() { val h = history ?: return; val label = h.redoLabel; commit(h.redo(), null, null); label?.let { flash("Redid $it") } }

    /** The edit as last saved, so closing only asks when there is something new to lose. */
    private var savedEdit: Edit? = null

    /** True when the sound has been changed since it was opened or last saved. */
    fun dirty(): Boolean {
        val c = cache ?: return false
        val e = _state.value.edit
        return e != Edit.whole(c.frames) && e != savedEdit
    }

    /** Back to the file as it was opened (one undo step, so it can be taken back too). */
    fun revert() {
        val h = history ?: return; val c = cache ?: return
        val first = Edit.whole(c.frames)
        if (h.current == first) return
        h.push(first, "Start over"); commit(first, null, 0); flash("Back to the original")
    }

    private fun commit(e: Edit, sel: Span?, head: Long?) {
        val h = history ?: return
        player?.setEdit(e)
        _state.update {
            it.copy(
                edit = e, selection = sel?.clamp(e.length)?.takeIf { s -> s.frames > 0 }, playhead = (head ?: it.playhead).coerceIn(0, e.length),
                canUndo = h.canUndo, canRedo = h.canRedo, undoLabel = h.undoLabel, redoLabel = h.redoLabel,
            )
        }
    }

    private fun flash(text: String) {
        toastJob?.cancel()
        _state.update { it.copy(toast = text) }
        toastJob = scope.launch { kotlinx.coroutines.delay(2200); _state.update { it.copy(toast = null) } }
    }

    // ── saving ──

    /** Saves the edit as a new file; the opened file is left exactly as it was. */
    fun save(name: String, format: OutFormat, kbps: Int) {
        val c = cache ?: return
        val e = _state.value.edit
        if (_state.value.save is EditorState.SaveState.Saving) return
        player?.let { if (it.playing) { val at = it.pause(); _state.update { s -> s.copy(playing = false, playhead = at) } } }
        _state.update { it.copy(save = EditorState.SaveState.Saving(0f)) }
        saveJob = scope.launch {
            try {
                val base = AudioConverter.baseName(name.ifBlank { _state.value.name })
                val out = converter.savePcm(base, format, kbps, -1, c.rate, c.channels, e.length, { f -> _state.update { s -> s.copy(save = EditorState.SaveState.Saving(f)) } }) { emit ->
                    val chunk = 8192
                    val buf = ShortArray(chunk * c.channels); val scratch = ShortArray(chunk * c.channels)
                    var pos = 0L
                    while (pos < e.length) {
                        kotlinx.coroutines.yield()
                        val n = EditRender.render(e, pos, minOf(chunk.toLong(), e.length - pos).toInt(), c.channels, buf, scratch) { src, k, into -> c.read(src, k, into) }
                        if (n <= 0) break
                        emit(buf, n * c.channels); pos += n
                    }
                }
                val entry = AudioEntry(
                    UUID.randomUUID().toString(), System.currentTimeMillis(), _state.value.name, out.displayName, out.uri.toString(), out.bytes,
                    out.durationMs, out.format, out.bitrate, out.sampleRate, out.channels, out.peaks, edited = true,
                )
                app.audioStore.add(entry)
                savedEdit = e
                _state.update { it.copy(save = EditorState.SaveState.Done(entry)) }
            } catch (ex: CancellationException) {
                _state.update { it.copy(save = EditorState.SaveState.Idle) }
                throw ex
            } catch (ex: Throwable) {
                _state.update { it.copy(save = EditorState.SaveState.Failed(ex.message?.take(160) ?: "Couldn't save")) }
            }
        }
    }

    fun cancelSave() { saveJob?.cancel() }
    fun dismissSave() { _state.update { it.copy(save = EditorState.SaveState.Idle) } }

    /** Called when the screen goes away: stops the sound, keeps the edit. */
    fun pause() { player?.let { if (it.playing) { val at = it.pause(); _state.update { s -> s.copy(playing = false, playhead = at) } } } }

    companion object {
        /** 3 dB as a factor. */
        const val DB3 = 1.4125376f
    }
}
