package app.ultimate.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Your journal, a file for each page in the app's own storage with the photos beside them, so one bad file can never take the others with it.
 * Nothing leaves the phone unless you send it. A file that can't be read is left alone and counted in [unread].
 */
class JournalStore internal constructor(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val pics = File(dir, "photos"); private val voices = File(dir, "voice"); private val _all = MutableStateFlow<List<JournalPage>?>(null)
    /** Newest first. Null until it was read. */
    val all: StateFlow<List<JournalPage>?> = _all
    @Volatile var unread = 0; private set

    @Synchronized fun load(): List<JournalPage> = _all.value ?: run {
        var bad = 0
        val l = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f -> runCatching { of(JSONObject(f.readText())) }.getOrElse { bad++; null } }
        // Photos of pages that are gone. Only when every page could be read, or one of its photos might be among them.
        if (bad == 0) { val used = l.flatMapTo(HashSet()) { it.photos }; pics.listFiles().orEmpty().filter { it.name !in used && clock() - it.lastModified() > 86_400_000L }.forEach { it.delete() } }
        if (bad == 0) { val used = l.mapTo(HashSet()) { it.voice }; voices.listFiles().orEmpty().filter { it.name !in used && clock() - it.lastModified() > 86_400_000L }.forEach { it.delete() } }
        unread = bad; order(l).also { _all.value = it }
    }
    private fun order(l: List<JournalPage>) = l.sortedWith(compareByDescending<JournalPage> { it.at }.thenByDescending { it.id })

    fun blank(at: Long = clock()) = JournalPage(0, at, "")
    /** Writes it down. A new one ([JournalPage.id] 0) gets its number. Null when it couldn't be written, so nobody says it was. */
    @Synchronized fun put(p: JournalPage): JournalPage? {
        val l = load(); val n = p.copy(id = if (p.id != 0L) p.id else maxOf(clock(), (l.maxOfOrNull { it.id } ?: 0L) + 1), edited = clock())
        return runCatching { dir.mkdirs(); val f = File(dir, "${n.id}.json"); val tmp = File(dir, "${n.id}.tmp"); tmp.writeText(json(n).toString()); check(tmp.renameTo(f)); _all.value = order(l.filter { it.id != n.id } + n); n }.getOrNull()
    }
    /** Its photos stay for a day, so Undo brings all of it back. */
    @Synchronized fun remove(id: Long): JournalPage? { val p = load().firstOrNull { it.id == id } ?: return null; if (!File(dir, "$id.json").delete()) return null; _all.value = load() - p; return p }

    fun voice(name: String) = File(voices, File(name).name)
    /** Takes a finished recording in, and says what it is called here. */
    fun keepVoice(from: File): String { voices.mkdirs(); var n = clock(); while (File(voices, "$n.m4a").exists()) n++; val f = File(voices, "$n.m4a"); try { from.copyTo(f) } catch (e: Exception) { f.delete(); throw e }; from.delete(); return f.name }
    fun photo(name: String) = File(pics, File(name).name)
    /** A copy for the journal, made to fit a screen, without where it was taken. The original isn't touched. */
    suspend fun addPhoto(c: Context, uri: Uri): String? = withContext(Dispatchers.IO) { runCatching {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val big = maxOf(i.size.width, i.size.height); if (big > SIDE) d.setTargetSize((i.size.width * SIDE / big).coerceAtLeast(1), (i.size.height * SIDE / big).coerceAtLeast(1)) }
        keep { f -> f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 86, it)) } }
    }.getOrNull() }
    fun keep(write: (File) -> Unit): String { pics.mkdirs(); var n = clock(); while (File(pics, "$n.jpg").exists()) n++; val f = File(pics, "$n.jpg"); try { write(f) } catch (e: Exception) { f.delete(); throw e }; return f.name }

    companion object {
        const val SIDE = 1_800
        fun json(p: JournalPage): JSONObject = JSONObject().put("id", p.id).put("at", p.at).put("text", p.text).put("edited", p.edited).apply { p.mood?.let { put("mood", it) }; if (p.photos.isNotEmpty()) put("photos", JSONArray(p.photos)); if (p.place.isNotEmpty()) put("place", p.place); if (p.star) put("star", true); if (p.voice.isNotEmpty()) put("voice", p.voice) }
        fun of(o: JSONObject) = JournalPage(o.getLong("id"), o.getLong("at"), o.getString("text"), o.optInt("mood").takeIf { it in 1..5 }, o.optJSONArray("photos")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(), o.optString("place"), o.optBoolean("star"), o.optLong("edited", o.getLong("at")), o.optString("voice"))
        private var one: Pair<Context, JournalStore>? = null
        fun get(c: Context): JournalStore = synchronized(this) { val a = c.applicationContext; one?.takeIf { it.first === a }?.second ?: JournalStore(File(a.filesDir, "journal")).also { one = a to it } }

        private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("journal", Context.MODE_PRIVATE)
        /** Whether it asks for your finger or screen lock first. */
        fun locked(c: Context) = prefs(c).getBoolean("lock", false)
        fun lock(c: Context, on: Boolean) = prefs(c).edit().putBoolean("lock", on).apply()
    }
}
