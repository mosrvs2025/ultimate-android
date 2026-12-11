package app.ultimate.audio.ui

import android.net.Uri
import java.io.File
import app.ultimate.UltimateApp
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.AudioProbe
import app.ultimate.audio.engine.ConvertInput
import app.ultimate.audio.engine.OpusSupport
import app.ultimate.audio.engine.PickedVideo
import app.ultimate.audio.model.AudioPlanner
import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.SoundCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** App-lifetime state for the Video to Audio tool. */
class AudioController(private val app: UltimateApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager = app.audioManager

    val picked = MutableStateFlow<List<PickedVideo>>(emptyList())
    val probing = MutableStateFlow(0)
    val settings = MutableStateFlow(AudioSettings())
    val queue = manager.state

    /** A short before/after render of the single picked file; its own converter so it never touches a running job. */
    data class Preview(val original: Uri? = null, val edited: Uri? = null, val originalPeaks: List<Float> = emptyList(), val editedPeaks: List<Float> = emptyList(), val rendering: Boolean = false, val error: String? = null)
    val preview = MutableStateFlow(Preview())
    private val previewer = AudioConverter(app)
    private var previewJob: Job? = null

    private var original: Pair<AudioSettings, Pair<File, List<Float>>>? = null

    /**
     * Renders the edited preview again. The original only changes with the file, trim or mono, so it is reused; the old result
     * stays on screen while the new one renders, so the waveform reshapes instead of blinking.
     */
    fun renderPreview() {
        val v = picked.value.singleOrNull()?.takeIf { it.audio != null } ?: return
        val s = settings.value
        previewJob?.cancel()
        preview.update { it.copy(rendering = true, error = null) }
        previewJob = scope.launch {
            val dir = File(app.cacheDir, "audio-preview").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            val input = ConvertInput(v.uri, v.name, v.audio!!)
            val base = AudioSettings(trimStartMs = s.trimStartMs, trimEndMs = s.trimEndMs, mono = s.mono)
            preview.value = runCatching {
                val a = original?.takeIf { it.first == base && it.second.first.exists() && preview.value.original != null }?.second
                    ?: previewer.preview(input, base, File(dir, "original-$stamp.wav")).also { original = base to it }
                // The edited preview is made with the chosen codec, so the compression itself can be heard.
                val b = previewer.preview(input, s, File(dir, "edited-$stamp.${AudioPlanner.previewFormat(input.source, s).ext}"), encoded = true)
                dir.listFiles()?.filter { it != a.first && it != b.first }?.forEach { it.delete() }
                Preview(Uri.fromFile(a.first), Uri.fromFile(b.first), a.second, b.second)
            }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else preview.value.copy(rendering = false, error = it.message ?: "Preview failed") }
        }
    }

    /** The quick listen to the single picked file ([SoundCheck]), for the smallest setting that still sounds right. */
    data class Check(val uri: Uri? = null, val result: SoundCheck.Result? = null, val running: Boolean = false, val error: String? = null)
    val check = MutableStateFlow(Check())
    private var checkJob: Job? = null

    fun checkSound() {
        val v = picked.value.singleOrNull()?.takeIf { it.audio != null } ?: return
        val s = settings.value
        checkJob?.cancel()
        check.value = Check(v.uri, running = true)
        checkJob = scope.launch {
            check.value = runCatching { Check(v.uri, previewer.check(ConvertInput(v.uri, v.name, v.audio!!), s.trimStartMs, s.trimEndMs)) }
                .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else Check(v.uri, error = it.message ?: "Couldn't listen to this file") }
        }
    }

    /** Takes the suggested format, rate and channels; everything else stays as set. */
    fun useSuggestion() {
        val r = check.value.result ?: return
        app.insights.count("audio.suggestion")
        settings.update { SoundCheck.suggest(r, it, OpusSupport.available) }
    }

    /** Starts from a template: its options, then the matching picker. */
    fun applyTemplate(t: app.ultimate.audio.model.AudioTemplate) {
        app.insights.count("audio.template.${t.title}")
        // A template that asks for Opus is made as a small MP3 on a phone that can't make Opus.
        settings.update { t.apply(it).let { s -> if (OpusSupport.available) s else AudioPlanner.withoutOpus(s) } }
    }

    fun add(uris: List<Uri>) {
        val fresh = uris.distinct().filter { u -> picked.value.none { it.uri == u } }
        if (fresh.isEmpty()) return
        probing.update { it + fresh.size }
        scope.launch {
            for (u in fresh) {
                val video = withContext(Dispatchers.IO) { AudioProbe.probe(app, u) }
                picked.update { it + video }
                probing.update { it - 1 }
            }
        }
    }

    fun remove(uri: Uri) { picked.update { list -> list.filterNot { it.uri == uri } }; if (check.value.uri == uri) { checkJob?.cancel(); check.value = Check() } }

    /** Moves a file one place earlier, for the order of a joined file. */
    fun moveUp(uri: Uri) = picked.update { list ->
        val i = list.indexOfFirst { it.uri == uri }
        if (i <= 0) list else list.toMutableList().apply { add(i - 1, removeAt(i)) }
    }

    fun clear() {
        original = null
        checkJob?.cancel(); check.value = Check()
        previewJob?.cancel()
        preview.value = Preview()
        picked.value = emptyList()
    }

    fun update(change: (AudioSettings) -> AudioSettings) = settings.update(change)

    fun start() {
        manager.submit(picked.value, settings.value)
        previewJob?.cancel()
        checkJob?.cancel(); check.value = Check()
        preview.value = Preview()
        picked.value = emptyList()
        // Trim points belong to one file; do not carry them into the next pick.
        settings.update { it.copy(trimStartMs = 0, trimEndMs = -1) }
    }

    val log get() = manager.log

    fun cancel() = manager.cancel()
    fun dismissResults() = manager.dismiss()

    /** Renames a finished file; [onResult] gets the name used, or the reason it failed. */
    fun rename(entry: app.ultimate.audio.engine.AudioEntry, typed: String, onResult: (Result<String>) -> Unit) {
        scope.launch { onResult(manager.rename(entry, typed)) }
    }
}
