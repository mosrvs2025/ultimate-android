package app.ultimate.make

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import app.ultimate.UltimateApp
import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.OutFormat
import app.ultimate.capture.Capture
import app.ultimate.orb.Fresh
import app.ultimate.orb.OrbService
import app.ultimate.photos.PhotoSettings
import app.ultimate.photos.PhotoSize
import app.ultimate.recipes.RecipeRules
import app.ultimate.recipes.ToolActions
import app.ultimate.squeeze.model.Mode
import app.ultimate.squeeze.model.Settings
import app.ultimate.voice.Thing
import app.ultimate.alfie.LocalChat
import app.ultimate.journal.JournalStore
import app.ultimate.launcher.HomeNotes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The file it is about. */
data class Found(val uri: Uri, val bytes: Long, val at: Long)
/** Something you asked for, finished: what to say, and what can be sent or copied. [ok] false when it couldn't be done. */
data class Made(val id: Long, val said: String, val ok: Boolean, val uri: Uri? = null, val mime: String = "", val place: String? = null, val text: String? = null,
    /** The app you named for it, and whether it was for your computer. */ val app: String? = null, val computer: Boolean = false, val afar: Boolean = false)

/**
 * Does something to your newest video, recording or photo because you said so, with the same engines as the tools. Your original is never changed, and nothing
 * is sent: the helper brings you the result, and you pick where it goes.
 */
object Maker {
    val made = MutableSharedFlow<Made>(extraBufferCapacity = 4)
    @Volatile var last: Made? = null; private set
    @Volatile var working: Make? = null; private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** What Android must allow first, all of it: with only some of your videos allowed, the newest one it shows may not be your newest. */
    fun needs(c: Context, of: MakeOf): List<String> = when {
        of == MakeOf.Voice -> emptyList()
        Build.VERSION.SDK_INT >= 33 -> listOf(if (of == MakeOf.Photo) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_MEDIA_VIDEO)
        else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }.filter { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    /** A folder your own camera or screen recorder saves in. What Ultimate made, dash cam clips, screenshots and downloads don't count. */
    internal fun yours(of: MakeOf, path: String): Boolean {
        val screen = RecipeRules.isScreenRecording(path) || path.startsWith(Capture.SCREENS)
        return when (of) { MakeOf.Screen -> screen; MakeOf.Video -> !screen && (path.startsWith("DCIM/") || path.startsWith(Capture.CAMERA)); MakeOf.Photo -> path.startsWith("DCIM/") && "screenshot" !in path.lowercase(); MakeOf.Voice -> false }
    }

    suspend fun find(app: UltimateApp, of: MakeOf): Found? = withContext(Dispatchers.IO) { runCatching {
        if (of == MakeOf.Voice) return@runCatching app.recorder.recordings.value.maxByOrNull { it.createdAt }?.let { r -> val u = Uri.parse(r.uri); Found(u, size(app, u), r.createdAt) }
        val base = if (of == MakeOf.Photo) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        app.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.RELATIVE_PATH), null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { q ->
            var hit: Found? = null; while (hit == null && q.moveToNext()) if (yours(of, q.getString(3).orEmpty())) hit = Found(ContentUris.withAppendedId(base, q.getLong(0)), q.getLong(1), q.getLong(2) * 1000); hit }
    }.getOrNull() }
    internal fun size(c: Context, u: Uri) = runCatching { c.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull()?.coerceAtLeast(0) ?: 0L

    /** False when it is still busy with the last thing. */
    fun start(app: UltimateApp, m: Make, f: Found, afar: Boolean = false): Boolean {
        if (working != null) return false
        working = m
        Fresh.did(app, "make")
        job = scope.launch {
            val r = try { make(app, m, f) } catch (e: CancellationException) { throw e } catch (e: Exception) { Made(f.at, "I couldn't do that with your ${m.of.says}: ${e.message ?: "something went wrong"}.", false) } finally { working = null }
            bring(r.copy(afar = afar))
            if (!OrbService.out(app)) runCatching { android.widget.Toast.makeText(app, r.said, android.widget.Toast.LENGTH_LONG).show() }
        }
        return true
    }

    internal fun bring(r: Made) { last = r; made.tryEmit(r) }

    /** Stops what is being made, the tool that is at it too. */
    fun stop(app: UltimateApp) {
        val m = working ?: return; job?.cancel()
        when (m.what) { is MakeDo.Fit, MakeDo.Smaller -> if (m.of == MakeOf.Photo) app.photos.cancelWork() else app.squeezeManager.cancel(); MakeDo.Sound, MakeDo.Clean -> app.audioManager.cancel(); else -> {} }
    }

    /**
     * Step after step on one thing; each works on what the last one made. [steps] is what [Chain.plan] allowed. The words go where you said; a file waits for your tap.
     * It stops at the first step that can't be done, and says which. False when it is still busy.
     */
    fun start(app: UltimateApp, t: Thing, steps: List<MakeDo>, end: ChainEnd?, pkg: String?, afar: Boolean): Boolean {
        if (working != null) return false
        val of = t.of ?: MakeOf.Voice; working = Make(steps.firstOrNull() ?: MakeDo.Smaller, of)
        Fresh.did(app, "chain")
        job = scope.launch {
            var at = 0; val id = System.currentTimeMillis()
            val r = try { chain(app, id, t, steps, end, pkg) { i, m -> at = i; working = m } } catch (e: CancellationException) { throw e }
                catch (e: Exception) { Made(id, "I got stuck at step ${at + 1}, “${ChainTalk.step(steps[at])}”: ${e.message ?: "something went wrong"}.", false) } finally { working = null }
            bring(r.copy(afar = afar))
            if (!OrbService.out(app)) runCatching { android.widget.Toast.makeText(app, r.said, android.widget.Toast.LENGTH_LONG).show() }
        }
        return true
    }
    private var job: kotlinx.coroutines.Job? = null

    private suspend fun chain(app: UltimateApp, id: Long, t: Thing, steps: List<MakeDo>, end: ChainEnd?, pkg: String?, on: (Int, Make) -> Unit): Made {
        var uri = t.uri; var mime = t.mime; var text = t.text; var bytes = t.bytes; var of = t.of ?: MakeOf.Voice; var said = ""; var ok = true
        steps.forEachIndexed { i, d ->
            on(i, Make(d, of))
            if (d == MakeDo.Sum) {
                val all = text.orEmpty(); val mind = LocalChat.engine ?: error("my brain isn't here")
                text = ChainTalk.short(mind.plain(app, ChainTalk.SUM, ChainTalk.sum(all), 260)?.takeIf { it.isNotBlank() } ?: error("I couldn't find the words. Ask me again in a moment"), all.trim().length); said = text.orEmpty(); uri = null
            } else {
                val u = uri ?: error("there's no file to work on"); val r = make(app, Make(d, of), Found(u, bytes, t.at))
                said = r.said; ok = r.ok
                if (d == MakeDo.Words) { if (r.text == null) return Made(id, ChainTalk.NO_WORDS, false); text = r.text; uri = null }
                else { uri = r.uri; mime = r.mime; bytes = withContext(Dispatchers.IO) { r.uri?.let { size(app, it) } ?: 0L }; if (d == MakeDo.Sound || d == MakeDo.Clean) of = MakeOf.Voice }
            }
        }
        val words = text?.takeIf { uri == null }
        val done = when (end) {
            ChainEnd.Copy -> { app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("What was said", words)); true }
            ChainEnd.Journal -> withContext(Dispatchers.IO) { val st = JournalStore.get(app); st.put(st.blank().copy(text = words.orEmpty())) } != null
            ChainEnd.Note -> HomeNotes.get(app).add(words.orEmpty()) != null
            else -> true
        }
        // For a computer, words become a file in Downloads.
        if (end == ChainEnd.Computer && words != null) { val b = words.toByteArray(); uri = withContext(Dispatchers.IO) { app.sendServer.save("In words ${java.time.LocalDate.now()}.txt", "text/plain", b.inputStream(), b.size.toLong()) }; mime = "text/plain" }
        val tail = when { end == null -> null; !done -> "But I couldn't save it. Your phone may be out of space."; else -> ChainTalk.ended(end) }
        return Made(id, listOfNotNull(said.ifEmpty { "Here it is." }, tail).joinToString(" "), ok && done, uri, if (uri != null) mime else "text/plain", text = words, app = pkg, computer = end == ChainEnd.Computer)
    }

    private suspend fun make(app: UltimateApp, m: Make, f: Found): Made {
        val tools = ToolActions(app); val id = System.currentTimeMillis()
        return when (val d = m.what) {
            MakeDo.Sound -> tools.audio(f.uri, AudioSettings(format = OutFormat.Mp3, kbps = 192)).let { r -> Made(id, "Here's the sound of your ${m.of.says}, as an MP3.", true, r.output, "audio/mpeg") }
            MakeDo.Clean -> tools.audio(f.uri, AudioSettings(format = OutFormat.Mp3, kbps = 192, clean = true)).let { r -> Made(id, "Here's your ${m.of.says} with the noise taken out, as an MP3.", true, r.output, "audio/mpeg") }
            MakeDo.Sum -> error("there is nothing to read yet")
            // One it has written down already is read back, so your own corrections stay.
            MakeDo.Words -> { fun had() = app.transcripts.all.value[f.uri.toString()].orEmpty()
                if (had().isBlank()) tools.transcribe(f.uri); val t = had(); Made(id, MakeTalk.words(m, t), true, text = t.trim().ifEmpty { null }) }
            else -> {
                val photo = m.of == MakeOf.Photo
                val r = if (photo) tools.photo(f.uri, PhotoSettings(size = PhotoSize.Web, quality = 75)) else tools.shrink(f.uri, if (d is MakeDo.Fit) Settings(mode = Mode.TargetSize, targetMb = MakeTalk.aim(d)) else Settings())
                val after = r.output?.let { u -> withContext(Dispatchers.IO) { size(app, u) } }?.takeIf { it > 0 }
                Made(id, MakeTalk.done(m, f.bytes, after), d !is MakeDo.Fit || (after ?: f.bytes) <= MakeTalk.limit(d), r.output ?: f.uri, if (photo) "image/*" else "video/mp4", (d as? MakeDo.Fit)?.place)
            }
        }
    }
}
