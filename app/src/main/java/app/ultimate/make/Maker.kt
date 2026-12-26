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
data class Made(val id: Long, val said: String, val ok: Boolean, val uri: Uri? = null, val mime: String = "", val place: String? = null, val text: String? = null)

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
    fun start(app: UltimateApp, m: Make, f: Found): Boolean {
        if (working != null) return false
        working = m
        Fresh.did(app, "make")
        scope.launch {
            val r = try { make(app, m, f) } catch (e: CancellationException) { throw e } catch (e: Exception) { Made(f.at, "I couldn't do that with your ${m.of.says}: ${e.message ?: "something went wrong"}.", false) } finally { working = null }
            bring(r)
            if (!OrbService.out(app)) runCatching { android.widget.Toast.makeText(app, r.said, android.widget.Toast.LENGTH_LONG).show() }
        }
        return true
    }

    internal fun bring(r: Made) { last = r; made.tryEmit(r) }

    private suspend fun make(app: UltimateApp, m: Make, f: Found): Made {
        val tools = ToolActions(app); val id = System.currentTimeMillis()
        return when (val d = m.what) {
            MakeDo.Sound -> tools.audio(f.uri, AudioSettings(format = OutFormat.Mp3, kbps = 192)).let { r -> Made(id, "Here's the sound of your ${m.of.says}, as an MP3.", true, r.output, "audio/mpeg") }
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
