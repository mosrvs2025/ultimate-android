package app.ultimate.recorder

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import app.ultimate.core.JsonFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * What a recording is for, which decides how it is captured. Each uses a real Android audio source: [Meeting] asks for the phone's own
 * noise suppression and level control (the source made for calls), [Music] asks for the untouched signal where the phone offers it.
 * Whether the phone actually applies its processing is up to the phone.
 */
enum class RecordQuality(val label: String, val blurb: String, val channels: Int, val rate: Int, val bitrate: Int, val source: Int) {
    Voice("Voice", "Mono · small files", 1, 32_000, 64_000, MediaRecorder.AudioSource.MIC),
    Interview("Interview", "Mono · clearer speech, larger files", 1, 44_100, 96_000, MediaRecorder.AudioSource.MIC),
    Meeting("Meeting", "Mono · the phone's noise reduction and level control", 1, 32_000, 64_000, MediaRecorder.AudioSource.VOICE_COMMUNICATION),
    Music("Music", "Stereo · full quality, no processing where the phone allows", 2, 48_000, 192_000, MediaRecorder.AudioSource.UNPROCESSED),
}

/** A microphone the phone offers: its own, a wired or USB one, or a Bluetooth headset. [id] null is "let Android choose". */
data class MicChoice(val id: Int?, val label: String)

data class Recording(
    val id: String, val name: String, val uri: String, val createdAt: Long, val durationMs: Long, val bytes: Long, val peaks: List<Float>,
    val bookmarks: List<Long> = emptyList(), val favorite: Boolean = false, val tags: List<String> = emptyList(), val preset: String = "",
)

/** Pure helpers, so the numbers on screen are tested. */
object RecorderMath {
    /** MediaRecorder's max amplitude (0..32767) as a 0..1 bar height on a perceptual (dB) scale, quiet room ≈ 0.1. */
    fun level(amplitude: Int): Float {
        if (amplitude <= 0) return 0f
        val db = 20 * kotlin.math.log10(amplitude / 32767.0)
        return ((db + 60) / 60).toFloat().coerceIn(0f, 1f)
    }

    /** Shrinks a level history to [buckets] peaks for the Library thumbnail and player. */
    fun downsample(levels: List<Float>, buckets: Int = 120): List<Float> {
        if (levels.size <= buckets) return levels
        val per = levels.size.toFloat() / buckets
        return List(buckets) { b -> levels.subList((b * per).toInt(), ((b + 1) * per).toInt().coerceAtMost(levels.size)).maxOrNull() ?: 0f }
    }

    fun defaultName(at: Long) = "Recording " + SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(at))

    /** A raw amplitude at or above this has hit the top of the range: the sound is distorted (clipped). */
    const val CLIP = 32_000
    /** Level below which a stretch is treated as silence (about -50 dB). */
    const val QUIET = 0.17f

    /**
     * A warning for the live screen from the last few seconds of levels (one every [stepMs]) and when it last clipped: too loud wins,
     * then a long silence (the microphone may be covered or the wrong one). Null when all is well.
     */
    fun warning(levels: List<Float>, nowMs: Long, lastClipMs: Long?, stepMs: Long = 60, silentForMs: Long = 12_000): String? {
        if (lastClipMs != null && nowMs - lastClipMs < 1_500) return "Too loud: the sound is distorting. Move the phone back or speak more softly."
        val need = (silentForMs / stepMs).toInt()
        if (levels.size >= need && levels.takeLast(need).all { it < QUIET }) return "Very quiet for a while. Is the microphone covered, or the wrong one chosen?"
        return null
    }

    /** Adds a bookmark at [ms], keeping them in order and dropping one within [nearMs] of another (a double tap). */
    fun bookmark(marks: List<Long>, ms: Long, nearMs: Long = 1_000): List<Long> = if (marks.any { kotlin.math.abs(it - ms) < nearMs }) marks else (marks + ms).sorted()

    /** Tags typed by the owner: trimmed, lower-case, no duplicates, at most 12 of up to 24 characters. */
    fun tags(typed: List<String>): List<String> = typed.map { it.trim().lowercase().take(24) }.filter { it.isNotEmpty() }.distinct().take(12)

    /** Recordings matching [query] (every word in the name, a tag, or the transcript), favourites only if asked, newest first. */
    fun search(all: List<Recording>, query: String, favoritesOnly: Boolean, transcripts: Map<String, String> = emptyMap()): List<Recording> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        return all.filter { r ->
            (!favoritesOnly || r.favorite) && words.all { w -> w in r.name.lowercase() || r.tags.any { w in it } || transcripts[r.uri]?.lowercase()?.contains(w) == true }
        }.sortedByDescending { it.createdAt }
    }
}

/**
 * Records from the microphone to AAC, keeping going with the screen off through [RecorderService]. Finished recordings are saved
 * to Music/Ultimate/Recordings and listed in the Library.
 */
class RecorderManager(private val context: Context) {
    sealed interface State {
        data object Idle : State
        data class Recording(
            val startedAt: Long, val elapsedMs: Long, val paused: Boolean, val levels: List<Float>, val quality: RecordQuality,
            val bookmarks: List<Long> = emptyList(), val warning: String? = null, val clips: Int = 0, val mic: String = "",
        ) : State
        data object Saving : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val index = JsonFile(File(context.filesDir, "recordings.json"))
    private val _recordings = MutableStateFlow(load())
    val recordings: StateFlow<List<Recording>> = _recordings.asStateFlow()
    val error = MutableStateFlow<String?>(null)
    private var recorder: MediaRecorder? = null
    private var temp: File? = null
    private var ticker: Job? = null
    private var activeMs = 0L
    private var resumedAt = 0L
    private val allLevels = ArrayList<Float>()

    /** The microphones the phone offers right now (its own, wired, USB, Bluetooth), with "Automatic" first. */
    fun microphones(): List<MicChoice> {
        val am = context.getSystemService(android.media.AudioManager::class.java)
        val devices = am.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS).filter { it.isSource }
        fun kind(t: Int) = when (t) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Phone microphone"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
            android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB microphone"
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth headset"
            else -> null
        }
        val seen = mutableSetOf<String>()
        return listOf(MicChoice(null, "Automatic")) + devices.mapNotNull { d ->
            val k = kind(d.type) ?: return@mapNotNull null
            val name = d.productName?.toString()?.takeIf { it.isNotBlank() && it != android.os.Build.MODEL }
            val label = if (name != null && d.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC) "$k · $name" else k
            if (seen.add(label)) MicChoice(d.id, label) else null
        }
    }

    private var lastClipAt: Long? = null
    private var clips = 0

    fun start(quality: RecordQuality, micId: Int? = null) {
        if (_state.value !is State.Idle) return
        // Recorded as ADTS AAC, which is readable up to its last frame even if the app is killed, into private storage with a small
        // note beside it (when it started, bookmarks, the waveform so far). Stop turns it into an ordinary .m4a; after a crash,
        // [recoverInterrupted] does the same on the next start.
        val file = File(activeDir, "${UUID.randomUUID()}.aac")
        val am = context.getSystemService(android.media.AudioManager::class.java)
        // The untouched source only where the phone says it has one; otherwise the ordinary microphone.
        val unprocessedOk = am.getProperty(android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val source = if (quality.source == MediaRecorder.AudioSource.UNPROCESSED && !unprocessedOk) MediaRecorder.AudioSource.MIC else quality.source
        val device = micId?.let { id -> am.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id } }
        val r = runCatching {
            @Suppress("DEPRECATION")
            (if (android.os.Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()).apply {
                setAudioSource(source)
                device?.let { setPreferredDevice(it) }
                setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(quality.channels)
                setAudioSamplingRate(quality.rate)
                setAudioEncodingBitRate(quality.bitrate)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
        }.getOrElse { error.value = "The microphone isn't available: ${it.message}"; file.delete(); return }
        recorder = r; temp = file; allLevels.clear(); activeMs = 0; resumedAt = SystemClock.elapsedRealtime(); lastClipAt = null; clips = 0
        val micLabel = microphones().firstOrNull { it.id == micId }?.label ?: "Automatic"
        _state.value = State.Recording(System.currentTimeMillis(), 0, false, emptyList(), quality, mic = micLabel)
        ContextCompat.startForegroundService(context, Intent(context, RecorderService::class.java))
        var lastNote = 0L
        ticker = scope.launch {
            while (isActive) {
                (_state.value as? State.Recording)?.let { cur -> if (cur.elapsedMs - lastNote >= 5_000) { lastNote = cur.elapsedMs; writeNote(file, cur) } }
                val s = _state.value as? State.Recording ?: break
                if (!s.paused) {
                    val amp = runCatching { r.maxAmplitude }.getOrDefault(0)
                    val level = RecorderMath.level(amp)
                    allLevels += level
                    val elapsed = activeMs + SystemClock.elapsedRealtime() - resumedAt
                    if (amp >= RecorderMath.CLIP) { if (lastClipAt == null || elapsed - lastClipAt!! > 1_500) clips++; lastClipAt = elapsed }
                    val levels = (s.levels + level).takeLast(240)
                    _state.value = s.copy(elapsedMs = elapsed, levels = levels, warning = RecorderMath.warning(levels, elapsed, lastClipAt), clips = clips)
                }
                delay(60)
            }
        }
    }

    /** Marks this moment of the recording, to find it again later. */
    fun bookmark() {
        _state.update { s -> (s as? State.Recording)?.let { it.copy(bookmarks = RecorderMath.bookmark(it.bookmarks, it.elapsedMs)) } ?: s }
        val f = temp; val s = _state.value as? State.Recording
        if (f != null && s != null) writeNote(f, s)
    }

    private val activeDir get() = File(context.filesDir, "recording-active").apply { mkdirs() }

    /** The note kept beside a recording in progress, so an interrupted one comes back with its start time, bookmarks and waveform. */
    private fun writeNote(file: File, s: State.Recording) {
        val peaks = RecorderMath.downsample(allLevels.toList(), 400)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val note = JSONObject().put("at", s.startedAt).put("preset", s.quality.name).put("marks", JSONArray(s.bookmarks)).put("peaks", JSONArray(peaks.map { it.toDouble() }))
                val tmp = File(file.path + ".json.tmp"); tmp.writeText(note.toString()); tmp.renameTo(File(file.path + ".json"))
            }
        }
    }

    /** A message for the Recorder screen, such as a recording that was rescued after the app was stopped. */
    val notice = MutableStateFlow<String?>(null)

    /**
     * Finishes any recording that was cut short (the app or phone stopped while recording): what was recorded up to that moment is
     * turned into a normal recording named "Recovered …". Runs at start, never while recording.
     */
    suspend fun recoverInterrupted() = withContext(Dispatchers.IO) {
        if (_state.value !is State.Idle) return@withContext
        val orphans = activeDir.listFiles { f -> f.name.endsWith(".aac") }.orEmpty().filter { it != temp }
        var rescued = 0
        orphans.forEach { aac ->
            val noteFile = File(aac.path + ".json")
            val note = runCatching { JSONObject(noteFile.readText()) }.getOrNull()
            val at = note?.optLong("at")?.takeIf { it > 0 } ?: aac.lastModified()
            val out = File(context.cacheDir, "recovered-${aac.nameWithoutExtension}.m4a")
            runCatching {
                val ms = AacRemux.copy(context, android.net.Uri.fromFile(aac), out)
                if (ms >= 500) {
                    val marks = note?.optJSONArray("marks")?.let { a -> List(a.length()) { a.getLong(it) } }.orEmpty().filter { it < ms }
                    val peaks = note?.optJSONArray("peaks")?.let { a -> List(a.length()) { a.getDouble(it).toFloat() } }.orEmpty()
                    publishFile(out, "Recovered " + RecorderMath.defaultName(at).removePrefix("Recording "), at, ms, peaks, marks, note?.optString("preset").orEmpty())
                    rescued++
                }
            }.onFailure { error.value = "An interrupted recording couldn't be recovered: ${it.message}" }
            out.delete(); aac.delete(); noteFile.delete()
        }
        if (rescued > 0) notice.value = if (rescued == 1) "A recording that was interrupted has been recovered up to the moment it stopped." else "$rescued interrupted recordings have been recovered."
    }

    init {
        scope.launch { runCatching { recoverInterrupted() } }
        // The home screen widget's microphone button starts recording, or stops it while one is running.
        scope.launch {
            var was = false
            state.collect { s -> val now = s is State.Recording; if (now != was) { was = now; runCatching { app.ultimate.home.QuickActionsWidget.setRecording(context, now) } } }
        }
    }

    fun togglePause() {
        val s = _state.value as? State.Recording ?: return
        val r = recorder ?: return
        // Never crash the recording over a pause the phone refuses: say so and keep recording.
        val ok = runCatching { if (s.paused) r.resume() else r.pause() }.onFailure { error.value = "This phone can't pause this recording; it is still recording." }.isSuccess
        if (!ok) return
        if (s.paused) resumedAt = SystemClock.elapsedRealtime() else activeMs += SystemClock.elapsedRealtime() - resumedAt
        _state.update { (it as? State.Recording)?.copy(paused = !s.paused) ?: it }
    }

    /** Stops and saves. Recordings shorter than half a second are dropped as accidental taps. */
    fun stop() {
        val s = _state.value as? State.Recording ?: return
        // Keep the newest bookmark list: [s] is the state now.
        ticker?.cancel()
        _state.value = State.Saving
        scope.launch {
            withContext(NonCancellable) {
                val file = temp
                val ok = runCatching { recorder?.stop() }.isSuccess
                recorder?.release(); recorder = null
                context.stopService(Intent(context, RecorderService::class.java))
                val m4a = file?.let { File(context.cacheDir, it.nameWithoutExtension + ".m4a") }
                if (file != null && m4a != null && s.elapsedMs >= 500) runCatching {
                    // Even if stopping reported a problem, everything written so far is readable: keep it rather than lose it.
                    val ms = AacRemux.copy(context, android.net.Uri.fromFile(file), m4a)
                    if (ms <= 0) error(if (ok) "nothing was recorded" else "the microphone stopped")
                    publishFile(m4a, RecorderMath.defaultName(s.startedAt), s.startedAt, ms, RecorderMath.downsample(allLevels, 400), s.bookmarks.filter { it < ms }, s.quality.name)
                    (context.applicationContext as? app.ultimate.UltimateApp)?.senses?.publish(app.ultimate.core.Signal("recorder", "saved", "You finished a recording"))
                }.onFailure { error.value = "Couldn't save the recording: ${it.message}" }
                m4a?.delete(); file?.delete(); file?.let { File(it.path + ".json").delete() }; temp = null
                _state.value = State.Idle
            }
        }
    }

    /** Saves [file] (an .m4a) to Music/Ultimate/Recordings and lists it. Returns the new recording. */
    private suspend fun publishFile(file: File, name: String, startedAt: Long, durationMs: Long, peaks: List<Float>, bookmarks: List<Long>, preset: String): Recording = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.m4a".replace(':', '.'))
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Ultimate/Recordings")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: error("no storage")
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        val rec = Recording(UUID.randomUUID().toString(), name, uri.toString(), startedAt, durationMs, file.length(), peaks, bookmarks = bookmarks, preset = preset)
        _recordings.value = listOf(rec) + _recordings.value
        persist()
        rec
    }

    /**
     * Saves [startMs]..[endMs] of [parent] as a new recording, copied frame for frame (no quality lost); the original stays as it was.
     * Bookmarks inside the clip come with it, and so does the transcript of that stretch, shifted to the clip's own times.
     */
    suspend fun saveClip(parent: Recording, startMs: Long, endMs: Long): Result<Recording> = runCatching {
        val (from, to) = ClipMath.range(startMs, endMs, parent.durationMs) ?: error("A clip needs to be at least a second long")
        val out = File(context.cacheDir, "clip-${UUID.randomUUID()}.m4a")
        try {
            val ms = AacRemux.copy(context, android.net.Uri.parse(parent.uri), out, from, to)
            if (ms <= 0) error("There was no sound to copy")
            val rec = publishFile(out, ClipMath.name(parent.name, from, to), System.currentTimeMillis(), ms, ClipMath.peaks(parent.peaks, from, to, parent.durationMs),
                ClipMath.bookmarks(parent.bookmarks, from, to), parent.preset)
            val ult = context.applicationContext as? app.ultimate.UltimateApp
            ult?.transcripts?.doc(parent.uri)?.let { d -> app.ultimate.speech.TranscriptEdit.slice(d, from, to, rec.uri).takeIf { it.lines.isNotEmpty() }?.let { ult.transcripts.save(it) } }
            rec
        } finally { out.delete() }
    }

    /** The recording being cleaned, and how far it is. It goes on when you leave the page. */
    val cleaning = MutableStateFlow<Pair<String, Float>?>(null)

    /** Saves [parent] again without wind, hum and rattle ([app.ultimate.audio.engine.Hush]). The original, its times and its marks stay as they were. */
    fun clean(parent: Recording, done: (Result<Recording>) -> Unit) {
        if (cleaning.value != null) return
        cleaning.value = parent.uri to 0f
        scope.launch {
            val out = File(context.cacheDir, "clean-${UUID.randomUUID()}.m4a")
            val r = runCatching {
                val uri = android.net.Uri.parse(parent.uri)
                val source = withContext(Dispatchers.IO) { app.ultimate.audio.engine.AudioProbe.probe(context, uri).audio } ?: error("This recording has no sound")
                val s = app.ultimate.audio.model.AudioSettings(format = app.ultimate.audio.model.OutFormat.M4a, kbps = (source.bitrate / 1000).coerceIn(96, 256), clean = true)
                val peaks = app.ultimate.audio.engine.AudioConverter(context).toFile(app.ultimate.audio.engine.ConvertInput(uri, parent.name, source), s, out) { cleaning.value = parent.uri to it }
                val rec = publishFile(out, "${parent.name} (clean)", System.currentTimeMillis(), source.durationMs, RecorderMath.downsample(peaks.map { RecorderMath.level((it * 32767).toInt()) }, 400), parent.bookmarks, parent.preset)
                (context.applicationContext as? app.ultimate.UltimateApp)?.transcripts?.let { t -> t.doc(parent.uri)?.let { t.save(it.copy(uri = rec.uri)) } }
                rec
            }
            out.delete(); cleaning.value = null
            r.onSuccess { app.ultimate.orb.Fresh.did(context, "clean") }
            done(r)
        }
    }

    /**
     * Makes a copy of [parent] with its long silences (1.5 s or more) shortened to a short pause, copied frame for frame so nothing is
     * lost in quality; the original stays as it was. Bookmarks and the transcript move with the sound. Works through long recordings a
     * few minutes at a time. Returns the new recording and how much shorter it is.
     */
    suspend fun removeSilences(parent: Recording, onProgress: (Float) -> Unit = {}): Result<Pair<Recording, Long>> = runCatching {
        val uri = android.net.Uri.parse(parent.uri)
        val source = withContext(Dispatchers.IO) { app.ultimate.audio.engine.AudioProbe.probe(context, uri).audio } ?: error("This recording has no sound")
        val converter = app.ultimate.audio.engine.AudioConverter(context)
        val levels = ArrayList<Float>()
        var cursor = 0L
        val total = source.durationMs.coerceAtLeast(1)
        while (cursor < total) {
            val end = minOf(cursor + app.ultimate.speech.TranscribePlan.WINDOW_MS, total)
            val base = cursor
            val pcm = converter.speechPcm(uri, source, base, end, maxMs = end - base + 1_000) { onProgress(((base + (end - base) * it) / total * 0.8f).toFloat()) }
            app.ultimate.speech.Chunker.levels(pcm).forEach { levels += it }
            cursor = end
        }
        val keep = SilencePlan.keep(levels.toFloatArray())
        val shorter = total - SilencePlan.length(keep)
        if (keep.isEmpty()) error("This recording is all silence")
        if (shorter < 1_000) error("There are no long silences to take out")
        val out = File(context.cacheDir, "nosilence-${UUID.randomUUID()}.m4a")
        try {
            onProgress(0.85f)
            val ms = AacRemux.copyRanges(context, uri, out, keep)
            if (ms <= 0) error("There was no sound to copy")
            val peaks = RecorderMath.downsample(keep.flatMap { r -> (r.first / 100 until (r.last + 1) / 100).map { i -> RecorderMath.level((levels.getOrElse(i.toInt()) { 0f } * 1.4f).toInt()) } }, 400)
            val rec = publishFile(out, "${parent.name} (silences removed)", System.currentTimeMillis(), ms, peaks, parent.bookmarks.mapNotNull { SilencePlan.map(it, keep) }, parent.preset)
            val ult = context.applicationContext as? app.ultimate.UltimateApp
            ult?.transcripts?.doc(parent.uri)?.let { d ->
                val lines = d.lines.mapNotNull { l -> SilencePlan.mapSpan(l.startMs, l.endMs, keep)?.let { (a, b) -> l.copy(startMs = a, endMs = b) } }
                if (lines.isNotEmpty()) ult.transcripts.save(d.copy(uri = rec.uri, lines = lines, durationMs = ms, coveredMs = if (d.complete) ms else lines.last().endMs))
            }
            onProgress(1f)
            rec to shorter
        } finally { out.delete() }
    }

    /** Lists a file Ultimate already saved (several recordings joined into one) as a recording of its own. */
    suspend fun adopt(uri: String, name: String, durationMs: Long, bytes: Long, peaks: List<Float>, preset: String = ""): Recording {
        val rec = Recording(UUID.randomUUID().toString(), name, uri, System.currentTimeMillis(), durationMs, bytes, RecorderMath.downsample(peaks), preset = preset)
        _recordings.value = listOf(rec) + _recordings.value
        persist()
        return rec
    }

    /** Removes a recording from the list and its transcript after its file was deleted some other way (Android's own delete prompt). */
    suspend fun forget(id: String) {
        val r = _recordings.value.firstOrNull { it.id == id } ?: return
        _recordings.value = _recordings.value - r; persist()
        runCatching { (context.applicationContext as? app.ultimate.UltimateApp)?.transcripts?.remove(r.uri) }
    }

    /** Renames the recording's file and shows the new name in the list. */
    suspend fun rename(id: String, typed: String): Result<String> {
        val r = _recordings.value.firstOrNull { it.id == id } ?: return Result.failure(IllegalStateException("That recording is gone"))
        return app.ultimate.core.renameTyped(context, android.net.Uri.parse(r.uri), typed).onSuccess { final ->
            _recordings.value = _recordings.value.map { if (it.id == id) it.copy(name = final) else it }; persist()
        }
    }

    /** Changes what is kept about a recording (favourite, tags, bookmarks); the sound file itself is never touched. */
    suspend fun edit(id: String, change: (Recording) -> Recording) {
        _recordings.value = _recordings.value.map { if (it.id == id) change(it).let { n -> n.copy(tags = RecorderMath.tags(n.tags), bookmarks = n.bookmarks.sorted()) } else it }
        persist()
    }

    /** Removes a recording from the list, and its transcript with it; the file too when [deleteFile]. */
    suspend fun remove(id: String, deleteFile: Boolean): Boolean = withContext(Dispatchers.IO) {
        val r = _recordings.value.firstOrNull { it.id == id } ?: return@withContext true
        val ok = !deleteFile || runCatching { context.contentResolver.delete(android.net.Uri.parse(r.uri), null, null) >= 0 }.getOrDefault(false)
        if (ok) {
            _recordings.value = _recordings.value - r; persist()
            if (deleteFile) runCatching { (context.applicationContext as? app.ultimate.UltimateApp)?.transcripts?.remove(r.uri) }
        }
        ok
    }

    private fun load(): List<Recording> {
        val a = index.read()
        return List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
            runCatching {
                val p = o.getJSONArray("peaks")
                val b = o.optJSONArray("marks") ?: JSONArray(); val t = o.optJSONArray("tags") ?: JSONArray()
                Recording(o.getString("id"), o.getString("name"), o.getString("uri"), o.getLong("at"), o.getLong("ms"), o.getLong("bytes"), List(p.length()) { p.getDouble(it).toFloat() },
                    bookmarks = List(b.length()) { b.getLong(it) }, favorite = o.optBoolean("fav"), tags = List(t.length()) { t.getString(it) }, preset = o.optString("preset"))
            }.getOrNull()
        }
    }

    private suspend fun persist() = index.write(JSONArray().apply {
        _recordings.value.forEach { r -> put(JSONObject().put("id", r.id).put("name", r.name).put("uri", r.uri).put("at", r.createdAt).put("ms", r.durationMs).put("bytes", r.bytes).put("peaks", JSONArray(r.peaks.map { it.toDouble() }))
            .put("marks", JSONArray(r.bookmarks)).put("fav", r.favorite).put("tags", JSONArray(r.tags)).put("preset", r.preset)) }
    })
}
