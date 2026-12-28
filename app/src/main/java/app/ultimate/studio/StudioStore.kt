package app.ultimate.studio

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object StudioJson {
    fun encode(p: StudioProject): String = JSONObject().apply {
        put("schema", 1); put("id", p.id); put("name", p.name); put("updatedAt", p.updatedAt)
        put("shape", p.shape.name); put("fill", p.fillCanvas); put("bpm", p.bpm); put("beatOffset", p.beatOffsetMs); put("size", p.shortSide)
        put("fadeIn", p.fadeInMs); put("fadeOut", p.fadeOutMs)
        put("clips", JSONArray().apply { p.clips.forEach { c -> put(JSONObject().apply {
            put("id", c.id); put("uri", c.uri); put("name", c.name); put("sourceMs", c.sourceMs); put("startMs", c.startMs); put("endMs", c.endMs)
            put("speed", c.speed); put("volume", c.volume); put("look", c.look.name); put("brightness", c.brightness); put("rotation", c.rotation)
            put("title", c.title); put("titlePosition", c.titlePosition); put("captionStyle", c.captionStyle.name); put("captionColor", c.captionColor)
            put("lookAmount", c.lookAmount.toDouble()); put("contrast", c.contrast.toDouble()); put("saturation", c.saturation.toDouble()); put("warmth", c.warmth.toDouble()); put("motion", c.motion.name); put("join", c.join.name); put("still", c.still); put("clean", c.clean)
            put("captions", JSONArray().apply { c.captions.forEach { put(JSONObject().put("s", it.startMs).put("e", it.endMs).put("t", it.text)) } })
        }) } })
        put("layers", JSONArray().apply { p.layers.forEach { l -> put(JSONObject().put("id", l.id).put("kind", l.kind.name).put("text", l.text).put("s", l.startMs).put("e", l.endMs).put("x", l.fx.toDouble()).put("y", l.fy.toDouble()).put("size", l.size.toDouble()).put("color", l.color).put("angle", l.angle.toDouble()).put("style", l.style.name).put("anim", l.anim.name)) } })
        p.music?.let { m -> put("music", JSONObject().apply { put("uri", m.uri); put("name", m.name); put("durationMs", m.durationMs); put("startMs", m.startMs); put("volume", m.volume) }) }
    }.toString()
    fun decode(text: String): StudioProject {
        val j = JSONObject(text); require(j.getInt("schema") == 1) { "Unsupported Studio project version" }
        val a = j.getJSONArray("clips")
        return StudioProject(j.getString("id"), j.getString("name"), j.getLong("updatedAt"), List(a.length()) { i -> a.getJSONObject(i).let { c ->
            StudioClip(c.getString("id"), c.getString("uri"), c.getString("name"), c.getLong("sourceMs"), c.getLong("startMs"), c.getLong("endMs"),
                c.getDouble("speed").toFloat(), c.getDouble("volume").toFloat(), named(c.optString("look"), Look.Natural), c.getDouble("brightness").toFloat(), c.getInt("rotation"), c.getString("title"), c.getInt("titlePosition"),
                runCatching { CaptionStyle.valueOf(c.optString("captionStyle")) }.getOrDefault(CaptionStyle.Box), c.optInt("captionColor", 0xFFFFFF),
                c.optJSONArray("captions")?.let { a -> List(a.length()) { k -> a.getJSONObject(k).let { o -> app.ultimate.speech.Segment(o.getLong("s"), o.getLong("e"), o.getString("t")) } } }.orEmpty(),
                c.optDouble("lookAmount", 1.0).toFloat(), c.optDouble("contrast", 0.0).toFloat(), c.optDouble("saturation", 0.0).toFloat(), c.optDouble("warmth", 0.0).toFloat(), named(c.optString("motion"), Motion.None), named(c.optString("join"), Join.Cut), c.optBoolean("still"), c.optBoolean("clean"))
        } }, CanvasShape.valueOf(j.getString("shape")), j.getBoolean("fill"), j.optJSONObject("music")?.let { m ->
            StudioMusic(m.getString("uri"), m.getString("name"), m.getLong("durationMs"), m.getLong("startMs"), m.getDouble("volume").toFloat())
        }, j.getInt("bpm"), j.getLong("beatOffset"), j.getInt("size"), j.optLong("fadeIn", 0), j.optLong("fadeOut", 0),
            j.optJSONArray("layers")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { o -> StudioLayer(o.getString("id"), runCatching { LayerKind.valueOf(o.getString("kind")) }.getOrDefault(LayerKind.Text), o.getString("text"), o.getLong("s"), o.getLong("e"), o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 0.5).toFloat(), o.optDouble("size", 1.0).toFloat(), o.optInt("color", 0xFFFFFF), o.optDouble("angle", 0.0).toFloat(), named(o.optString("style"), LayerStyle.Outline), named(o.optString("anim"), LayerAnim.None)) } } }.orEmpty())
    }
}

/** A saved choice by name; anything unknown (or missing, in an older film) is [none]. */
private inline fun <reified T : Enum<T>> named(name: String, none: T): T = enumValues<T>().firstOrNull { it.name == name } ?: none

class StudioStore(private val context: Context) {
    private val dir = File(context.filesDir, "studio").apply { mkdirs() }
    private val lock = Mutex()
    suspend fun save(project: StudioProject) = lock.withLock { withContext(Dispatchers.IO) { atomic(File(dir, "${project.id}.project"), StudioJson.encode(project)) } }
    suspend fun projects(): List<StudioProject> = lock.withLock { withContext(Dispatchers.IO) {
        // One damaged file must not hide every other film.
        val files = dir.listFiles().orEmpty().filter { it.extension == "project" }
        val good = files.mapNotNull { f -> runCatching { StudioJson.decode(AtomicFile(f).openRead().bufferedReader().use { r -> r.readText() }) }.getOrNull() }
        // Still videos made from photos are ours; ones no film uses any more go. Not while a film can't be read: it might need them.
        if (good.size == files.size) { val used = good.flatMapTo(HashSet()) { p -> p.clips.map { it.uri } }; stills.listFiles().orEmpty().forEach { if (Uri.fromFile(it).toString() !in used) it.delete() } }
        good.sortedByDescending { it.updatedAt }
    } }
    suspend fun delete(id: String) = lock.withLock { withContext(Dispatchers.IO) { AtomicFile(File(dir, "$id.project")).delete() } }
    private val stills = File(dir, "stills")
    /** A photo as a clip: a still video made in the app's own storage. */
    suspend fun photo(uri: Uri): StudioClip = still(StillMaker.fromPhoto(context, uri, stills), withContext(Dispatchers.IO) { name(uri) })
    suspend fun frozen(frame: android.graphics.Bitmap, name: String): StudioClip = still(StillMaker.fromBitmap(context, frame, stills), name)
    private suspend fun still(file: File, name: String): StudioClip {
        val c = video(Uri.fromFile(file))
        return c.copy(name = name, endMs = minOf(StillMaker.STARTS_AT_MS, c.sourceMs), still = true)
    }
    /** The exact picture a clip's file shows at [ms]. */
    suspend fun frame(uri: Uri, ms: Long): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(context, uri); r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST) } finally { r.release() }
    }
    fun isPhoto(uri: Uri) = context.contentResolver.getType(uri)?.startsWith("image/") == true
    suspend fun exports(): List<StudioExport> = lock.withLock { withContext(Dispatchers.IO) {
        val f = File(dir, "exports.json")
        if (!f.exists()) emptyList() else JSONArray(AtomicFile(f).openRead().bufferedReader().use { it.readText() }).let { a -> List(a.length()) { i ->
            val j = a.getJSONObject(i); StudioExport(j.getString("id"), j.getString("name"), j.getString("uri"), j.getLong("createdAt"), j.getLong("durationMs"), j.getLong("bytes"), j.getInt("width"), j.getInt("height"))
        } }
    } }
    suspend fun exports(items: List<StudioExport>) = lock.withLock { withContext(Dispatchers.IO) {
        atomic(File(dir, "exports.json"), JSONArray().apply { items.forEach { e -> put(JSONObject().apply {
            put("id", e.id); put("name", e.name); put("uri", e.uri); put("createdAt", e.createdAt); put("durationMs", e.durationMs); put("bytes", e.bytes); put("width", e.width); put("height", e.height)
        }) } }.toString())
    } }
    private fun atomic(file: File, text: String) {
        val f = AtomicFile(file); val out = f.startWrite()
        try { out.write(text.toByteArray(Charsets.UTF_8)); f.finishWrite(out) } catch (e: Exception) { f.failWrite(out); throw e }
    }
    suspend fun video(uri: Uri): StudioClip = withContext(Dispatchers.IO) {
        retain(uri)
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            require(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") { "Choose a video file" }
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            require(ms >= Timeline.MIN_CLIP_MS) { "Video is too short" }
            StudioClip(uri = uri.toString(), name = name(uri), sourceMs = ms)
        } finally { r.release() }
    }
    suspend fun music(uri: Uri): StudioMusic = withContext(Dispatchers.IO) {
        retain(uri)
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            require(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") { "Choose a file with an audio track" }
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            require(ms >= Timeline.MIN_CLIP_MS) { "Music is too short" }
            StudioMusic(uri.toString(), name(uri), ms)
        } finally { r.release() }
    }
    /** Keeps access across restarts where Android allows it; files handed over by other tools or apps may only grant it for now. */
    private fun retain(uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    private fun name(uri: Uri): String = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Media"
}
