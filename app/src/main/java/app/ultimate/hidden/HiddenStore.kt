package app.ultimate.hidden

import android.content.Context
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** Pieces you left and pieces friends sent you, each a file in the app's own folder. Nothing leaves it unless you share one. */
class HiddenStore(private val dir: File) {
    private val list = MutableStateFlow(load()); val pieces: StateFlow<List<Piece>> = list
    private fun file(id: String) = File(dir, "$id.${HiddenFile.EXT}")
    private fun marks() = File(dir, "marks.json").takeIf { it.exists() }?.let { runCatching { JSONObject(it.readText()) }.getOrNull() } ?: JSONObject()

    private fun load(): List<Piece> { dir.mkdirs(); val m = marks()
        return dir.listFiles { f -> f.extension == HiddenFile.EXT }.orEmpty().mapNotNull { f -> f.inputStream().use(HiddenFile::read)?.first }
            .map { p -> val k = m.optJSONObject(p.id); p.copy(mine = k?.optBoolean("mine") ?: false, foundAt = k?.optLong("found", 0)?.takeIf { it > 0 }) }.sortedByDescending { it.madeAt } }

    @Synchronized private fun mark(id: String, put: JSONObject?) { val m = marks(); if (put == null) m.remove(id) else m.put(id, put)
        val t = File(dir, "marks.tmp"); t.writeText(m.toString()); t.renameTo(File(dir, "marks.json")) }

    @Synchronized fun keep(p: Piece, spot: ByteArray) {
        val t = File(dir, "${p.id}.tmp"); t.outputStream().use { HiddenFile.write(p, spot, it) }; check(t.renameTo(file(p.id)))
        mark(p.id, JSONObject().put("mine", p.mine).put("found", p.foundAt ?: 0)); list.value = load()
    }
    fun spot(id: String): ByteArray? = runCatching { file(id).inputStream().use(HiddenFile::read)?.second }.getOrNull()
    fun found(id: String, at: Long) { val p = list.value.firstOrNull { it.id == id } ?: return; if (p.foundAt != null) return
        mark(id, JSONObject().put("mine", p.mine).put("found", at)); list.value = load() }
    fun remove(id: String) { file(id).delete(); mark(id, null); list.value = load() }
    fun fileOf(id: String) = file(id)

    /** A file from a friend. A piece of your own that comes back stays yours. */
    fun bring(input: InputStream): Piece? { val (p, spot) = input.use(HiddenFile::read) ?: return null
        list.value.firstOrNull { it.id == p.id }?.let { return it }
        keep(p, spot); return list.value.firstOrNull { it.id == p.id } }

    companion object {
        @Volatile private var one: HiddenStore? = null
        fun get(c: Context) = one ?: synchronized(this) { one ?: HiddenStore(File(c.applicationContext.filesDir, "hidden")).also { one = it } }
    }
}
