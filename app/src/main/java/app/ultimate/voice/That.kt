package app.ultimate.voice

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.make.Make
import app.ultimate.make.MakeDo
import app.ultimate.make.MakeOf
import app.ultimate.make.Maker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something "that" could mean. [text] when it is words and not a file. */
data class Thing(val name: String, val at: Long, val uri: Uri? = null, val mime: String = "text/plain", val text: String? = null, val of: MakeOf? = null, val bytes: Long = 0)

/** "That", "this" and "it" in something you said. Pure. */
object ThatWords {
    /** "That" is something from just now. Older than this and it asks instead of guessing. */
    const val JUST = 20 * 60_000L
    private val it = Regex("\\b(?:that|this|it)\\b")
    private val send = Regex("^(?:send|share|post|text|email|forward) (?:that|this|it)(?: (?:to|on|in|with|via|over|through) (?:my |the )?(.+?))?(?: (?:please|now|for me))*$")

    /** Null: not a request to send. Blank: send it, but where wasn't said. */
    fun send(t: String): String? = send.find(t)?.let { m -> m.groupValues[1].ifEmpty { if (t.startsWith("email")) "email" else "" } }

    /** "Make it smaller": the same sentence with the thing named reads as one of the things it can make. */
    fun make(t: String): MakeDo? = if (!it.containsMatchIn(t)) null else Make.parse(it.replaceFirst(t, "that video"))?.what

    /** What can be done to what. */
    fun fits(d: MakeDo, of: MakeOf?): Boolean = when (d) {
        is MakeDo.Fit, MakeDo.Smaller -> of == MakeOf.Video || of == MakeOf.Screen || of == MakeOf.Photo
        MakeDo.Sound -> of == MakeOf.Video || of == MakeOf.Screen
        MakeDo.Words, MakeDo.Clean, MakeDo.Sum -> of != null && of != MakeOf.Photo
    }

    /** The newest thing from just now that it could be about. */
    fun pick(all: List<Thing>, now: Long, ok: (Thing) -> Boolean = { true }): Thing? = all.filter { now - it.at in -60_000L..JUST && ok(it) }.maxByOrNull { it.at }
}

/** Finds what "that" is: what you just made, took, recorded or copied. Read only when you say it, and nothing is kept. */
object ThatReader {
    fun needs(c: Context): List<String> = (if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else listOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        .filter { c.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }

    suspend fun all(app: UltimateApp): List<Thing> {
        val copied = runCatching { copied(app) }.getOrNull()
        return withContext(Dispatchers.IO) { listOfNotNull(copied, media(app, false), media(app, true), made(app),
            if (BuildConfig.HAS_RECORDER) runCatching { app.recorder.recordings.value.maxByOrNull { it.createdAt }?.let { r -> Thing("recording", r.createdAt, Uri.parse(r.uri), "audio/*", of = MakeOf.Voice) } }.getOrNull() else null) }
    }

    private fun made(app: UltimateApp) = Maker.last?.takeIf { it.ok }?.let { m -> if (m.uri != null) Thing(if (m.mime.startsWith("audio")) "sound" else if (m.mime.startsWith("image")) "smaller photo" else "smaller video", m.id, m.uri, m.mime,
        of = if (m.mime.startsWith("video")) MakeOf.Video else if (m.mime.startsWith("image")) MakeOf.Photo else null, bytes = Maker.size(app, m.uri)) else m.text?.let { Thing("transcript", m.id, text = it) } }

    /** Android only shows the clipboard while one of Ultimate's own windows has the focus. A password a manager marked is left alone. */
    private fun copied(c: Context): Thing? {
        val m = c.getSystemService(ClipboardManager::class.java); val d = m.primaryClipDescription ?: return null
        if (Build.VERSION.SDK_INT >= 33 && d.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true || System.currentTimeMillis() - d.timestamp > ThatWords.JUST) return null
        val t = m.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.takeIf { it.isNotBlank() } ?: return null
        return Thing(if (Regex("^https?://\\S+$").matches(t.trim())) "link you copied" else "text you copied", d.timestamp, text = t)
    }

    private fun media(c: Context, video: Boolean): Thing? = runCatching {
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        c.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.MIME_TYPE), null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { q ->
            if (!q.moveToFirst()) return null
            val path = q.getString(3).orEmpty(); val screen = video && Maker.yours(MakeOf.Screen, path)
            Thing(when { screen -> "screen recording"; video -> "video"; "screenshot" in path.lowercase() -> "screenshot"; else -> "photo" }, q.getLong(2) * 1000, ContentUris.withAppendedId(base, q.getLong(0)), q.getString(4) ?: if (video) "video/*" else "image/*",
                of = when { screen -> MakeOf.Screen; video -> MakeOf.Video; else -> MakeOf.Photo }, bytes = q.getLong(1))
        }
    }.getOrNull()

    /** Hands it over. You still choose who, and press send, in the app it goes to. */
    fun send(t: Thing, pkg: String?): Intent {
        val i = Intent(Intent.ACTION_SEND).setType(t.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (t.uri != null) { i.putExtra(Intent.EXTRA_STREAM, t.uri); i.clipData = android.content.ClipData.newRawUri(null, t.uri) } else i.putExtra(Intent.EXTRA_TEXT, t.text)
        return if (pkg != null) i.setPackage(pkg) else Intent.createChooser(i, null)
    }
}
