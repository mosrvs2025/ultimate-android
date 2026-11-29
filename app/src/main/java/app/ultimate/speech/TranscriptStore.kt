package app.ultimate.speech

import android.content.Context
import app.ultimate.core.JsonFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Transcripts of anything in the Library, by file uri, so every tool's results can be read and searched by what was said. The plain
 * text of each is kept in one small index for searching; the full transcript (timed lines, speakers, corrections) is kept in a file of
 * its own, so a three-hour recording's transcript is not rewritten whenever another one changes. Everything stays on the phone.
 */
class TranscriptStore(context: Context) {
    private val index = JsonFile(File(context.filesDir, "transcripts.json"))
    private val dir = File(context.filesDir, "transcript-docs").apply { mkdirs() }
    private val _all = MutableStateFlow(load())
    val all: StateFlow<Map<String, String>> = _all.asStateFlow()

    suspend fun put(uri: String, text: String) { _all.value = _all.value + (uri to text); persist() }

    /** Forgets the transcript of [uri]: its text and its full document. */
    suspend fun remove(uri: String) { _all.value = _all.value - uri; persist(); withContext(Dispatchers.IO) { file(uri).delete() } }

    /** The full transcript of [uri], or null when there is none (or only an older plain one, which is turned into lines without times). */
    suspend fun doc(uri: String): TranscriptDoc? = withContext(Dispatchers.IO) {
        val f = file(uri)
        if (f.exists()) runCatching { TranscriptCodec.decode(f.readText()) }.getOrNull() else null
    }

    /** Saves [d] (atomically: a stopped write never leaves half a file) and updates the searchable text. */
    suspend fun save(d: TranscriptDoc) {
        withContext(Dispatchers.IO) {
            val f = file(d.uri); val tmp = File(f.path + ".tmp")
            tmp.writeText(TranscriptExport.json(d)); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
        put(d.uri, d.text)
    }

    private fun file(uri: String) = File(dir, sha(uri) + ".json")
    private fun sha(s: String) = java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    private fun load(): Map<String, String> {
        val a = index.read()
        return List(a.length()) { a.getJSONObject(it) }.associate { it.getString("uri") to it.getString("text") }
    }
    private suspend fun persist() = index.write(JSONArray().apply { _all.value.forEach { (u, t) -> put(JSONObject().put("uri", u).put("text", t)) } })
}

/** Reads back what [TranscriptExport.json] writes. Forgiving: a missing field takes its default, a damaged line is skipped. */
object TranscriptCodec {
    fun decode(text: String): TranscriptDoc {
        val o = JSONObject(text)
        val sp = o.optJSONArray("speakers") ?: JSONArray()
        val ls = o.optJSONArray("lines") ?: JSONArray()
        val speakers = List(sp.length()) { sp.optString(it) }
        val lines = List(ls.length()) { ls.optJSONObject(it) }.mapNotNull { l ->
            l ?: return@mapNotNull null
            if (!l.has("startMs") || !l.has("endMs")) return@mapNotNull null
            Line(
                l.getLong("startMs"), l.getLong("endMs"), l.optString("text"),
                speaker = if (l.isNull("speaker")) null else l.optInt("speaker", -1).takeIf { it in speakers.indices },
                confidence = if (l.isNull("confidence")) null else l.optDouble("confidence").toFloat().takeIf { !it.isNaN() },
                edited = l.optBoolean("edited"),
            )
        }
        return TranscriptDoc(
            o.optString("uri"), lines, speakers, o.optString("engine"), o.optString("language"), o.optLong("createdAt"),
            o.optLong("coveredMs"), o.optLong("durationMs"), o.optBoolean("complete", true),
        )
    }
}
