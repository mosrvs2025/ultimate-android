package app.ultimate.board

import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The boards, one file each in [dir]. Pure, so it is tested without a phone. */
class BoardStore(private val dir: File) {
    private fun file(id: String) = if (ID.matches(id)) File(dir, "$id.json") else null
    private val current = File(dir, "current")

    /** Keeps a board. False when it is not one, or is too big to keep. */
    @Synchronized fun save(json: String): Boolean {
        if (json.length > MOST) return false
        val o = try { JSONObject(json) } catch (_: JSONException) { return false }
        val f = file(o.optString("id")) ?: return false
        if (o.optJSONArray("items") == null) return false
        dir.mkdirs(); val next = File(dir, f.name + ".new"); next.writeText(json)
        // The old one stays until the new one is all there.
        return next.renameTo(f)
    }
    /** The board with this [id], or the one last looked at when [id] is empty. Empty text when there is none. */
    @Synchronized fun load(id: String): String {
        val wanted = id.ifEmpty { runCatching { current.readText() }.getOrDefault("") }
        val f = file(wanted)?.takeIf { it.isFile } ?: if (id.isEmpty()) boards().maxByOrNull { it.lastModified() } else null
        return f?.readText().orEmpty()
    }
    @Synchronized fun current(id: String) { if (file(id) != null) { dir.mkdirs(); current.writeText(id) } }
    @Synchronized fun remove(id: String) { file(id)?.delete() }
    private fun boards() = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().toList()
    /** [{id,name}], the newest first. */
    @Synchronized fun list(): String = JSONArray().apply { boards().sortedByDescending { it.lastModified() }.forEach { f ->
        runCatching { val o = JSONObject(f.readText()); put(JSONObject().put("id", o.getString("id")).put("name", o.optString("name", "Board"))) } } }.toString()

    companion object { const val MOST = 24 * 1024 * 1024; private val ID = Regex("[A-Za-z0-9_-]{1,40}") }
}
