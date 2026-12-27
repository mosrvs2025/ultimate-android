package app.ultimate.lens

import android.content.Context
import android.graphics.Bitmap
import app.ultimate.ask.AskText
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Something you showed the camera so you can find it again: what you called it, when, and its picture. */
data class Spot(val at: Long, val what: String)

/** Where you put things, on this phone only: a small picture each, not in the gallery. */
object Spots {
    const val MOST = 60
    private val ASKING = Regex("^(?:where(?: ?s| is| are| did i (?:put|leave|lose|last see|park))|find|i lost|lost|i cant find|cant find|have you seen|did you see) (?:my |the |our |a )?(.+?)(?: at| again| now)?$")
    private val SMALL = setOf("my", "the", "our", "a", "an", "is", "are", "in", "on", "at", "it", "i", "put", "here", "of", "and", "with", "where", "this", "that", "to")

    /** The ones [question] is about, the latest first: every word of the thing asked for has to be in what you called it. Pure. */
    fun find(question: String, all: List<Spot>): List<Spot> {
        fun words(s: String) = AskText.words(s).filter { it !in SMALL }.map { if (it.length > 3) it.removeSuffix("s") else it }
        val want = ASKING.find(AskText.words(question).joinToString(" "))?.groupValues?.get(1)?.let(::words)?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return all.filter { s -> words(s.what).containsAll(want) }.sortedByDescending { it.at }
    }

    private fun dir(c: Context) = File(c.noBackupFilesDir, "spots").apply { mkdirs() }
    fun picture(c: Context, s: Spot) = File(dir(c), "${s.at}.jpg")
    @Synchronized fun all(c: Context): List<Spot> = runCatching { JSONArray(File(dir(c), "list.json").readText()).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { Spot(it.getLong("at"), it.getString("what")) } } } }.getOrDefault(emptyList())
    @Synchronized private fun write(c: Context, l: List<Spot>) { val f = File(dir(c), "list.new"); f.writeText(JSONArray(l.map { JSONObject().put("at", it.at).put("what", it.what) }).toString()); f.renameTo(File(dir(c), "list.json")) }
    /** Keeps it, and lets the oldest go when there are too many. */
    @Synchronized fun add(c: Context, what: String, picture: Bitmap, now: Long = System.currentTimeMillis()): Spot {
        val s = Spot(now, what.trim().take(120)); picture(c, s).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        val l = (all(c) + s).sortedBy { it.at }; l.dropLast(MOST).forEach { picture(c, it).delete() }; write(c, l.takeLast(MOST)); return s
    }
    @Synchronized fun remove(c: Context, s: Spot) { write(c, all(c) - s); picture(c, s).delete() }
}
