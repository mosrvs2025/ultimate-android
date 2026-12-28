package app.ultimate.backup

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One line of what is in a backup: [prefs] by name, [files] below the app's own folder (a folder means all of it). */
class Part(val id: String, val label: String, val prefs: List<String> = emptyList(), val files: List<String> = emptyList())

/** What a backup says about itself. */
data class BackupInfo(val at: Long, val phone: String, val version: String, val code: Int, val parts: List<String>, val files: Int, val bytes: Long)

/**
 * What goes in. A list of what is allowed, never "everything but": a new store stays out until somebody has looked at it. Left out on purpose: keys and links that
 * belong to this phone (other phones, SSH, Discord, the AI key), the locked mood journal, kept notifications, AI models, 3D scans, and lists of files in your gallery.
 */
object Contents {
    val parts = listOf(
        Part("alfie", "Alfie, reminders and settings", listOf("orb", "buddy", "voice", "fresh", "glow", "charging", "play", "walkask", "ask", "moments"), listOf("reminders.json")),
        Part("keeps", "Keepsakes, with their sounds", listOf("keeps"), listOf("keepsakes.json", "keepsakes")),
        Part("journal", "Journal, with its photos", listOf("journal"), listOf("journal")),
        Part("home", "Home screen, look and gestures", listOf("launcher", "app_look", "home", "shell", "launcher_hints", "edge_gestures", "edge_notes", "habits", "kept_controls", "air_actions", "schedule", "music"), listOf("home_notes.json", "launcher_habits.json", "replacements.json", "declutter_kept.json")),
        Part("keys", "Keyboard and the words it learned", listOf("keys"), listOf("keys/words.json", "keys/photo.jpg")),
        Part("shift", "Shifts and jobs", listOf("shift"), listOf("shifts.json")),
        Part("places", "Places", listOf("identities_meta", "left_things", "stays"), listOf("identities.json", "place-blueprints.json", "stays.txt")),
        Part("movement", "Walks, runs and steps", listOf("movement", "activity", "workouts"), listOf("movement", "footprint-steps.json")),
        Part("food", "Food journal", listOf("food-journal")),
        Part("drive", "Drives and Drive settings", listOf("drive", "drive_places", "drive_visuals"), listOf("trips.txt", "road.txt")),
        Part("auto", "Rules, recipes and focus", listOf("rules", "automations", "recipes", "focus"), listOf("rules.json", "focus.json")),
        Part("clips", "Saved clipboard", listOf("clips"), listOf("clips.json")),
        Part("prompter", "Teleprompter scripts", listOf("prompter")),
    )
    fun of(ids: Collection<String>) = parts.filter { it.id in ids }
    /** Only a plain path inside something a part names. */
    fun allows(path: String, of: List<Part> = parts): Boolean = path.isNotEmpty() && path.split('/').none { it.isEmpty() || it == "." || it == ".." } && '\\' !in path && of.any { p -> p.files.any { path == it || path.startsWith("$it/") } }
}

/** Settings as text, with the kind of each kept, since a number read back as another kind crashes whoever reads it. */
object PrefsText {
    fun write(all: Map<String, *>): String = JSONObject().apply { all.forEach { (k, v) -> when (v) {
        is Boolean -> put(k, JSONArray().put("b").put(v)); is Int -> put(k, JSONArray().put("i").put(v)); is Long -> put(k, JSONArray().put("l").put(v.toString())); is Float -> put(k, JSONArray().put("f").put(v.toBits()))
        is String -> put(k, JSONArray().put("s").put(v)); is Set<*> -> put(k, JSONArray().put("t").put(JSONArray(v.map { it.toString() }))) } } }.toString()
    fun read(text: String): Map<String, Any> { val o = JSONObject(text); return o.keys().asSequence().associateWith { k -> val a = o.getJSONArray(k); when (a.getString(0)) {
        "b" -> a.getBoolean(1); "i" -> a.getInt(1); "l" -> a.getString(1).toLong(); "f" -> Float.fromBits(a.getInt(1)); "s" -> a.getString(1); "t" -> a.getJSONArray(1).let { s -> (0 until s.length()).mapTo(LinkedHashSet()) { s.getString(it) } }; else -> error("unknown kind") } } }
    @Suppress("UNCHECKED_CAST") fun put(c: Context, name: String, all: Map<String, Any>): Boolean = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply { all.forEach { (k, v) -> when (v) {
        is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is String -> putString(k, v); is Set<*> -> putStringSet(k, v as Set<String>) } } }.commit()
}

/**
 * Makes one locked file of what you'd miss, and puts it back. Putting back happens in two steps: the file is opened and checked completely beside the live data,
 * and swapped in at the next start before anything has been read. What was there is kept, so it can be undone.
 */
class Backup(private val c: Context, private val version: String, private val code: Int) {
    private val root = c.filesDir; private val dir = File(root, "restore"); private val next = File(dir, "next"); private val before = File(dir, "before"); private val ready = File(dir, "ready")

    private fun walk(p: Part): List<Pair<String, File>> = p.files.flatMap { f -> File(root, f).walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") && !it.name.endsWith(".part") }.map { it.relativeTo(root).invariantSeparatorsPath to it } }
    private fun has(p: Part) = p.prefs.any { c.getSharedPreferences(it, Context.MODE_PRIVATE).all.isNotEmpty() } || walk(p).isNotEmpty()
    /** The parts there is anything of, and how big it all is. */
    fun look(): Pair<List<Part>, Long> = Contents.parts.filter(::has).let { l -> l to l.sumOf { p -> walk(p).sumOf { it.second.length() } } }

    fun write(to: OutputStream, password: CharArray, now: Long = System.currentTimeMillis(), rounds: Int = Sealed.ROUNDS): BackupInfo {
        val files = Contents.parts.flatMap(::walk); val info = BackupInfo(now, Build.MODEL ?: "", version, code, Contents.parts.map { it.id }, files.size, files.sumOf { it.second.length() })
        ZipOutputStream(Sealed.lock(to, password, rounds)).use { z ->
            fun add(name: String, body: () -> Unit) { z.putNextEntry(ZipEntry(name)); body(); z.closeEntry() }
            add("about.json") { z.write(json(info).toByteArray()) }
            Contents.parts.flatMap { it.prefs }.forEach { n -> add("prefs/$n") { z.write(PrefsText.write(c.getSharedPreferences(n, Context.MODE_PRIVATE).all).toByteArray()) } }
            files.forEach { (path, f) -> add("files/$path") { f.inputStream().use { it.copyTo(z) } } }
        }
        return info
    }

    /** Opens and checks all of it, beside the live data. Nothing you have changes yet. */
    fun check(from: InputStream, password: CharArray): BackupInfo {
        clear(next); var info: BackupInfo? = null
        try {
            val whole = Sealed.open(from, password)
            ZipInputStream(whole).use { z ->
                while (true) { val e = z.nextEntry ?: break; val n = e.name
                    if (info == null) { if (n != "about.json") throw NotABackup("That backup is damaged."); val i = of(JSONObject(String(z.readBytes()))); if (i.code > code) throw NotABackup("It was made with a newer version (${i.version}). Update Ultimate first."); info = i; continue }
                    val mine = Contents.of(info!!.parts)
                    when { n.startsWith("prefs/") && mine.any { n.removePrefix("prefs/") in it.prefs } -> z.readBytes().let { b -> PrefsText.read(String(b)); File(next, n).apply { parentFile!!.mkdirs() }.writeBytes(b) }
                        n.startsWith("files/") && Contents.allows(n.removePrefix("files/"), mine) -> File(next, n).apply { parentFile!!.mkdirs() }.outputStream().use { z.copyTo(it) } } }
                // Read on to the very end: only the last piece proves that nothing is missing.
                val rest = ByteArray(8192); while (whole.read(rest) >= 0) Unit
            }
            val i = info ?: throw NotABackup("That backup is empty.")
            File(next, "about.json").writeText(json(i).toString()); return i
        } catch (e: Exception) { clear(next); throw if (e is java.util.zip.ZipException || e is org.json.JSONException) NotABackup("That backup is damaged.") else e }
    }
    /** Swap it in at the next start. */
    fun accept(): Boolean = File(next, "about.json").exists() && ready.createNewFile()
    fun decline() { clear(next) }

    val undoable: BackupInfo? get() = if (ready.exists()) null else runCatching { of(JSONObject(File(before, "about.json").readText())) }.getOrNull()
    fun undo(): Boolean { clear(next); return before.renameTo(next) && accept() }
    fun forgetUndo() { clear(before) }

    /** At start: swaps, and if that keeps failing puts back what was there rather than leave a mix. True when something changed. */
    fun start(): Boolean {
        if (!ready.exists()) return false
        val tries = File(dir, "tries"); val n = (runCatching { tries.readText().toInt() }.getOrNull() ?: 0) + 1; runCatching { tries.writeText("$n") }
        return try { swap().also { tries.delete() } } catch (e: Exception) {
            if (n >= 2) { if (n == 2 && File(dir, "kept").exists()) runCatching { clear(next); before.copyRecursively(next, true); swap() }; ready.delete(); File(dir, "kept").delete(); tries.delete(); clear(next) }
            false }
    }

    /** Swaps the checked copy in, before any store is read. Safe to be cut off anywhere: it starts again from the checked copy. */
    fun swap(): Boolean {
        if (!ready.exists()) return false
        val info = runCatching { of(JSONObject(File(next, "about.json").readText())) }.getOrNull() ?: run { ready.delete(); return false }
        val parts = Contents.of(info.parts)
        if (!File(dir, "kept").exists()) { clear(before)
            parts.forEach { p -> p.prefs.forEach { n -> File(before, "prefs/$n").apply { parentFile!!.mkdirs() }.writeText(PrefsText.write(c.getSharedPreferences(n, Context.MODE_PRIVATE).all)) }; walk(p).forEach { (path, f) -> f.copyTo(File(before, "files/$path"), true) } }
            File(before, "about.json").apply { parentFile!!.mkdirs() }.writeText(json(info.copy(at = System.currentTimeMillis(), phone = Build.MODEL ?: "", version = version, code = code)).toString()); File(dir, "kept").createNewFile() }
        parts.forEach { p ->
            p.prefs.forEach { n -> val f = File(next, "prefs/$n"); check(PrefsText.put(c, n, if (f.exists()) PrefsText.read(f.readText()) else emptyMap())) }
            p.files.forEach { path -> clear(File(root, path)); val f = File(next, "files/$path"); if (f.exists()) check(f.copyRecursively(File(root, path), true)) }
        }
        ready.delete(); File(dir, "kept").delete(); clear(next); return true
    }

    private fun clear(f: File) { if (f.exists()) f.deleteRecursively() }
    private fun json(i: BackupInfo) = JSONObject().put("at", i.at).put("phone", i.phone).put("version", i.version).put("code", i.code).put("parts", JSONArray(i.parts)).put("files", i.files).put("bytes", i.bytes).toString()
    private fun of(o: JSONObject) = BackupInfo(o.getLong("at"), o.optString("phone"), o.optString("version"), o.getInt("code"), o.getJSONArray("parts").let { a -> List(a.length()) { a.getString(it) } }, o.optInt("files"), o.optLong("bytes"))
}
