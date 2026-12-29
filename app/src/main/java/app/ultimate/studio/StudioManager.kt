package app.ultimate.studio

import app.ultimate.insights.track
import app.ultimate.insights.trackProblem

import app.ultimate.R
import android.content.Context
import android.net.Uri
import app.ultimate.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class StudioManager(private val context: Context, private val hub: WorkHub) : WorkSource {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = StudioStore(context)
    private val history = StudioHistory()
    private val mutableProject = MutableStateFlow(StudioProject())
    val project = mutableProject.asStateFlow()
    val projects = MutableStateFlow<List<StudioProject>>(emptyList())
    val exports = MutableStateFlow<List<StudioExport>>(emptyList())
    val selected = MutableStateFlow<String?>(null)
    val loading = MutableStateFlow(true)
    val error = MutableStateFlow<String?>(null)
    val status = MutableStateFlow("All edits stay on your device")
    val revision = MutableStateFlow(0)
    val canUndo get() = history.canUndo
    val canRedo get() = history.canRedo
    private var saveJob: Job? = null
    private var exportJob: Job? = null
    override val notifyIcon = R.drawable.ic_stat_studio
    override val notifyColor = 0xFFAD1457.toInt()
    override val workId = "studio"
    override val workTitle = "Studio"
    override val log = JobLog()
    private val mutableWork = MutableStateFlow(WorkSnapshot())
    override val work = mutableWork.asStateFlow()
    init { scope.launch {
        try {
            projects.value = store.projects(); exports.value = store.exports()
            projects.value.firstOrNull()?.let { mutableProject.value = it; selected.value = it.clips.firstOrNull()?.id }
        } catch (e: Exception) { error.value = "Could not load Studio: ${e.message}" }
        finally { loading.value = false }
    } }
    /** Progress line while speech is being turned into captions, or null. */
    val captioning = MutableStateFlow<String?>(null)
    private var captionJob: kotlinx.coroutines.Job? = null

    /** Writes timed captions from what is said in [clipIds] (each clip's trimmed part), on the phone. */
    fun autoCaption(clipIds: List<String>) {
        if (captioning.value != null) return
        val transcriber = app.ultimate.speech.Transcriber(context)
        transcriber.unavailableReason()?.let { error.value = it; return }
        captionJob = scope.launch {
            try {
                clipIds.forEachIndexed { i, id ->
                    val clip = project.value.clips.firstOrNull { it.id == id } ?: return@forEachIndexed
                    captioning.value = "Listening to clip ${i + 1} of ${clipIds.size}…"
                    val segments = transcriber.transcribe(android.net.Uri.parse(clip.uri), clip.startMs, clip.endMs) { f ->
                        captioning.value = "Listening to clip ${i + 1} of ${clipIds.size} · ${(f * 100).toInt()}%"
                    }
                    edit { p -> p.copy(clips = p.clips.map { if (it.id == id) it.copy(captions = segments) else it }) }
                }
                status.value = "Captions added. Style them in Text."
                context.track("studio.autocaptions")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { error.value = e.message ?: "Captions couldn't be made"; context.trackProblem("Studio captions", error.value)
            } finally { captioning.value = null }
        }
    }

    fun cancelCaptions() { captionJob?.cancel() }

    fun edit(change: (StudioProject) -> StudioProject) {
        if (loading.value || work.value.active) return
        try {
            val before = project.value; val changed = change(before)
            // Text and stickers stay with the footage they were put on; ones that no longer fit are pulled back inside the film.
            val after = if (changed.clips != before.clips && changed.layers.isNotEmpty()) changed.copy(layers = Follow.layers(before, changed)).let { it.copy(layers = Layers.refit(it)) } else changed
            if (before == after) return
            history.record(before); apply(after.copy(updatedAt = System.currentTimeMillis()))
        } catch (e: Exception) { error.value = e.message ?: "Could not change project" }
    }
    private fun apply(p: StudioProject) {
        mutableProject.value = p
        if (p.clips.none { it.id == selected.value }) selected.value = p.clips.firstOrNull()?.id
        revision.value++
        saveJob?.cancel(); status.value = "Saving…"
        saveJob = scope.launch { delay(400); save(p) }
    }
    private suspend fun save(p: StudioProject) {
        try { store.save(p); projects.update { (listOf(p) + it.filterNot { old -> old.id == p.id }).sortedByDescending { it.updatedAt } }; status.value = "Saved on device" }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "Could not save project: ${e.message}"; status.value = "Save failed — retry" }
    }
    fun retrySave() { saveJob?.cancel(); saveJob = scope.launch { save(project.value) } }
    fun updateClip(id: String, change: (StudioClip) -> StudioClip) = edit { p -> p.copy(clips = p.clips.map { if (it.id == id) change(it) else it }) }
    fun undo() { if (!work.value.active) history.undo(project.value)?.let(::apply) }
    fun redo() { if (!work.value.active) history.redo(project.value)?.let(::apply) }
    fun open(p: StudioProject) {
        if (work.value.active || loading.value || p.id == project.value.id) return
        val current = project.value
        saveJob?.cancel()
        loading.value = true
        scope.launch {
            try {
                store.save(current)
                projects.update { listOf(current) + it.filterNot { old -> old.id == current.id } }
                history.clear(); apply(p)
            } catch(e: Exception) { error.value = "Could not save current project: ${e.message}" }
            finally { loading.value = false }
        }
    }
    fun newProject() = open(StudioProject())

    /** Splits the clip under [atMs] on the film's clock; false when the playhead is on a cut already or there is no clip. */
    fun splitAt(atMs: Long): Boolean {
        val (clip, into) = Timeline.locate(project.value, atMs) ?: return false
        val src = (into * clip.speed).toLong()
        if (src < Timeline.MIN_CLIP_MS || clip.endMs - clip.startMs - src < Timeline.MIN_CLIP_MS) return false
        split(clip.id, into); return true
    }

    /** Takes away everything of the clip under [atMs] that is before (or after) it. Returns where the playhead should be, or null when it is on a cut. */
    fun trimAt(atMs: Long, before: Boolean): Long? {
        val (clip, into) = Timeline.locate(project.value, atMs) ?: return null
        val src = clip.startMs + (into * clip.speed).toLong()
        if (src - clip.startMs < Timeline.MIN_CLIP_MS || clip.endMs - src < Timeline.MIN_CLIP_MS) return null
        updateClip(clip.id) { if (before) Timeline.trimStart(it, src) else Timeline.trimEnd(it, src) }
        return if (before) Timeline.offset(project.value, clip.id) else atMs
    }

    /** Holds the frame at [atMs] for a moment: the clip is split there and a still of that frame goes in between. */
    fun freeze(atMs: Long) {
        if (loading.value || work.value.active) return
        val (clip, into) = Timeline.locate(project.value, atMs) ?: return
        val src = (clip.startMs + (into * clip.speed).toLong()).coerceAtMost(clip.endMs - 1)
        loading.value = true; error.value = null; status.value = "Holding that frame…"
        scope.launch {
            val still = try { store.frozen(store.frame(Uri.parse(clip.uri), src) ?: error("that frame couldn't be read"), "Held frame") }
                catch (e: CancellationException) { throw e } catch (e: Exception) { error.value = "Couldn't hold that frame: ${e.message}"; null }
                finally { loading.value = false }
            if (still == null) { status.value = "Saved on device"; return@launch }
            val held = still.copy(endMs = minOf(2_000L, still.sourceMs), look = clip.look, lookAmount = clip.lookAmount, brightness = clip.brightness, contrast = clip.contrast, saturation = clip.saturation, warmth = clip.warmth, rotation = clip.rotation)
            edit { p -> p.copy(clips = p.clips.flatMap { c ->
                if (c.id != clip.id) listOf(c) else when {
                    src - c.startMs < Timeline.MIN_CLIP_MS -> listOf(held, c.copy(join = Join.Cut))
                    c.endMs - src < Timeline.MIN_CLIP_MS -> listOf(c, held)
                    else -> listOf(c.copy(endMs = src), held, c.copy(id = java.util.UUID.randomUUID().toString(), startMs = src, join = Join.Cut))
                }
            }) }
            selected.value = held.id
        }
    }

    /**
     * Finds the pauses in a clip's sound and cuts them out. Scans on the phone, then applies as one undo step. Says what it did in the
     * status line, or why it couldn't.
     */
    fun cutSilence(clipId: String) {
        val clip = project.value.clips.firstOrNull { it.id == clipId } ?: return
        if (loading.value || work.value.active || silenceJob?.isActive == true) return
        status.value = "Listening for pauses…"
        silenceJob = scope.launch {
            val db = withContext(Dispatchers.IO) { Silence.scan(context, Uri.parse(clip.uri), clip.startMs, clip.endMs) }
            if (db == null) { status.value = "Couldn't read this clip's sound"; error.value = "This clip has no sound Studio can read, so there is nothing to cut."; return@launch }
            val cuts = Silence.find(db, Silence.thresholdFor(db))
            if (cuts.isEmpty()) { status.value = "No pauses to cut"; return@launch }
            val removed = cuts.sumOf { it.last - it.first + 1 }
            edit { p -> p.copy(clips = p.clips.flatMap { if (it.id == clipId) Timeline.removeRanges(it, cuts) else listOf(it) }) }
            status.value = "Cut ${cuts.size} pause${if (cuts.size == 1) "" else "s"} (${removed / 1000}.${removed % 1000 / 100} s). Undo to put them back"
        }
    }
    private var silenceJob: Job? = null

    /** Adds a text or sticker layer at [at] and returns its id. */
    fun addLayer(kind: LayerKind, text: String, at: Long): String? {
        if (text.isBlank()) return null
        val l = Layers.create(project.value, kind, text.trim(), at)
        edit { it.copy(layers = it.layers + l) }
        return l.id
    }
    /** Puts a picture on the film at [at]. The film keeps its own copy, so it doesn't matter what happens to the original. */
    fun addPicture(b: android.graphics.Bitmap, at: Long): String? = runCatching {
        val dir = java.io.File(context.filesDir, "studio-pictures").apply { mkdirs() }; val f = java.io.File(dir, java.util.UUID.randomUUID().toString() + ".png")
        val s = minOf(1f, 1280f / maxOf(b.width, b.height)); val small = if (s < 1f) android.graphics.Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true) else b
        try { f.outputStream().use { check(small.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) } } catch (e: Exception) { f.delete(); throw e } finally { if (small !== b) small.recycle() }
        addLayer(LayerKind.Picture, f.path, at)
    }.onFailure { error.value = "That picture couldn't be added" }.getOrNull()
    fun addPicture(u: android.net.Uri, at: Long): String? = runCatching {
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, u)) { d, i, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val s = 1280f / maxOf(i.size.width, i.size.height); if (s < 1f) d.setTargetSize(maxOf(1, (i.size.width * s).toInt()), maxOf(1, (i.size.height * s).toInt())) }
    }.onFailure { error.value = "That picture couldn't be opened" }.getOrNull()?.let { addPicture(it, at) }
    fun updateLayer(id: String, change: (StudioLayer) -> StudioLayer) = edit { p -> p.copy(layers = p.layers.map { if (it.id == id) Layers.clamp(change(it), p.durationMs) else it }) }
    fun removeLayer(id: String) = edit { p -> p.copy(layers = p.layers.filterNot { it.id == id }) }

    /** Renames the film (the name is also the start of the exported file's name). A blank name goes back to "Untitled film". */
    fun rename(name: String) { val n = name.trim().take(60).ifBlank { "Untitled film" }; edit { it.copy(name = n) } }

    /**
     * Videos sent here from elsewhere (Library "Edit", Share) go into a clean new project, never onto whatever was last open.
     * The previous project is saved first and stays in Projects. An empty current project is simply used.
     */
    fun startWith(uris: List<Uri>) {
        if (loading.value || work.value.active || uris.isEmpty()) return
        val current = project.value
        if (current.clips.isEmpty()) { addVideos(uris); return }
        loading.value = true
        scope.launch {
            try {
                saveJob?.cancel(); store.save(current)
                projects.update { listOf(current) + it.filterNot { old -> old.id == current.id } }
                history.clear(); apply(StudioProject()); selected.value = null
            } catch (e: Exception) { error.value = "Could not save the current project: ${e.message}" }
            finally { loading.value = false }
            addVideos(uris)
        }
    }
    /** Deletes a film's edit. Videos it was made from, and videos it was exported to, are not touched. */
    fun delete(p: StudioProject) {
        if (loading.value || work.value.active) return
        val open = p.id == project.value.id
        if (open) saveJob?.cancel()
        projects.update { it.filterNot { old -> old.id == p.id } }
        if (open) { history.clear(); mutableProject.value = StudioProject(); selected.value = null; revision.value++; status.value = "All edits stay on your device" }
        scope.launch { try { store.delete(p.id) } catch (e: CancellationException) { throw e } catch (e: Exception) { error.value = "Could not delete that film: ${e.message}" } }
    }

    /** Adds videos and photos: at the cut nearest [atMs], or at the end. */
    fun addVideos(uris: List<Uri>, atMs: Long? = null) {
        if (loading.value || work.value.active || uris.isEmpty()) return
        loading.value = true; error.value = null
        scope.launch {
            val clips = mutableListOf<StudioClip>(); val failures = mutableListOf<String>()
            for ((i, uri) in uris.withIndex()) {
                if (uris.size > 1) status.value = "Adding ${i + 1} of ${uris.size}…"
                // A photo drifts in slowly unless told otherwise; a frozen picture looks like a mistake.
                try { clips += if (store.isPhoto(uri)) store.photo(uri).copy(motion = Motion.ZoomIn) else store.video(uri) } catch (e: CancellationException) { throw e } catch(e: Exception) { failures += e.message ?: "File could not be imported" }
            }
            loading.value = false
            if (clips.isNotEmpty()) { edit { p -> val i = if (atMs == null) p.clips.size else Timeline.insertIndex(p, atMs); p.copy(clips = p.clips.take(i) + clips + p.clips.drop(i)) }; selected.value = clips.first().id }
            else status.value = "All edits stay on your device"
            if (failures.isNotEmpty()) error.value = failures.joinToString("\n")
        }
    }
    fun addMusic(uri: Uri) {
        if (loading.value || work.value.active) return
        loading.value = true; error.value = null
        scope.launch {
            try { val music = store.music(uri); loading.value = false; edit { it.copy(music = music) } }
            catch(e: Exception) { error.value = "Music import failed: ${e.message}" }
            finally { loading.value = false }
        }
    }
    fun move(id: String, delta: Int) = edit { p ->
        val list = p.clips.toMutableList(); val from = list.indexOfFirst { it.id == id }; val to = from + delta
        if (from >= 0 && to in list.indices) { val c = list.removeAt(from); list.add(to, c) }; p.copy(clips = list)
    }
    fun moveTo(id: String, index: Int) = edit { p -> p.copy(clips = Timeline.reorder(p.clips, p.clips.indexOfFirst { it.id == id }, index)) }
    fun split(id: String, atMs: Long) = edit { p -> p.copy(clips = p.clips.flatMap { if (it.id == id) Timeline.split(it, atMs) else listOf(it) }) }
    fun export() {
        if (work.value.active || loading.value) return
        val p = project.value
        try { Timeline.validate(p) } catch(e: Exception) { error.value = e.message; return }
        log.reset(); log.info("${p.name} · ${p.clips.size} clips · ${p.width}×${p.height} · H.264 / AAC")
        mutableWork.value = WorkSnapshot(active = true, title = "Rendering ${p.name}", percent = 0)
        try { hub.start() } catch(e: Exception) { mutableWork.value = WorkSnapshot(); error.value = "Cannot start export service: ${e.message}"; return }
        exportJob = scope.launch {
            var committed = false
            try {
                save(p)
                StudioRenderer(context).export(p, { percent -> mutableWork.update { it.copy(percent = percent) } }, log::detail) { result ->
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        val updated = listOf(result) + exports.value
                        exports.value = updated
                        try { store.exports(updated) }
                        catch(e: Exception) { error.value = "Film saved to Movies/Ultimate Studio, but its Library entry could not be saved: ${e.message}" }
                        log.ok("Saved ${result.name} · ${formatBytes(result.bytes)}")
                        committed = true
                        mutableWork.value = WorkSnapshot(doneTitle = "${result.name} is ready", doneText = "Saved to Movies/Ultimate Studio. Tap to watch or share it.")
                    }
                }
            } catch(e: CancellationException) {
                if (!committed) { log.warn("Export cancelled; incomplete output removed"); mutableWork.value = WorkSnapshot() }
                throw e
            }
            catch(e: Exception) {
                log.error("${e.javaClass.simpleName}: ${e.message ?: "Export failed"}")
                log.detail(e.stackTraceToString())
                // For the usage report: which error and what was unusual about the project (no content), so a failure like "Unexpected runtime error" can be traced.
                runCatching { context.trackProblem("Studio export failed", ExportDiagnosis.describe(context, p, e)) }
                if (committed) {
                    error.value = "Your video was saved to Movies/Ultimate Studio, but a follow-up step failed. See Details for the diagnostic log."
                    log.warn("Output was already saved. Do not export again just to recover this file.")
                } else {
                    val cause = e.cause?.message ?: e.message ?: "Unknown error"
                    error.value = "Export could not finish: $cause. Your project is kept; open Details and copy the log for diagnosis."
                    mutableWork.value = WorkSnapshot()
                }
            }
        }
    }
    override fun cancelWork() { exportJob?.cancel() }
    /** Renames the exported video and shows the new name in "Your videos". */
    suspend fun renameExport(id: String, typed: String): Result<String> {
        val item = exports.value.firstOrNull { it.id == id } ?: return Result.failure(IllegalStateException("That video is gone"))
        return app.ultimate.core.renameTyped(context, Uri.parse(item.uri), typed).onSuccess { final ->
            val updated = exports.value.map { if (it.id == id) it.copy(name = final) else it }; store.exports(updated); exports.value = updated
        }
    }

    suspend fun removeExport(id: String, deleteFile: Boolean): Boolean {
        val item = exports.value.firstOrNull { it.id == id } ?: return true
        if (deleteFile) {
            val removed = withContext(Dispatchers.IO) { context.contentResolver.delete(Uri.parse(item.uri), null, null) > 0 }
            if (!removed) return false
        }
        val updated = exports.value.filterNot { it.id == id }; store.exports(updated); exports.value = updated
        return true
    }
}
