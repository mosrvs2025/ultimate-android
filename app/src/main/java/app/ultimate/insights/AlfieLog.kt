package app.ultimate.insights

import android.content.Context
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** How his brain did for one question. [load]: getting it into memory, 0 when it was there. [first]: until the first word, loading included. */
data class BrainRun(val load: Long, val first: Long, val total: Long, val chip: String, val pieces: Int, val ready: Boolean = false)

/** One thing you said to Alfie, what he took it for and how long it took. [heard] and [answer] are blank when chats aren't kept. */
data class AlfieTurn(val at: Long, val took: String, val first: Long, val total: Long, val brain: BrainRun? = null, val heard: String = "", val answer: String = "", val wrong: Boolean = false)

/** One question of the test. [ok] is null when there is no right or wrong. */
data class AlfieCheck(val what: String, val ok: Boolean?, val run: BrainRun?)

/** What the report says about him. [words]: whether what you said goes in. */
data class AlfieReport(val about: List<Pair<String, String>> = emptyList(), val turns: List<AlfieTurn> = emptyList(), val checks: List<AlfieCheck> = emptyList(), val words: Boolean = false)

/** The last things you said to him, on this phone only, for the report you may choose to send. */
object AlfieLog {
    const val MOST = 60
    /** What his brain did last, picked up by the turn it belongs to. */
    @Volatile var brain: BrainRun? = null
    /** Opens the report where it lives, from anywhere. */
    val door = MutableStateFlow(false)
    val turns = MutableStateFlow<List<AlfieTurn>>(emptyList()); private var read = false
    private fun file(c: Context) = AtomicFile(File(c.applicationContext.noBackupFilesDir, "alfie-turns.json"))

    @Synchronized fun load(c: Context): List<AlfieTurn> { if (!read) { read = true; turns.value = runCatching { parse(String(file(c).readFully())) }.getOrDefault(emptyList()) }; return turns.value }
    @Synchronized fun add(c: Context, t: AlfieTurn) = write(c, (load(c) + t).takeLast(MOST))
    @Synchronized fun wrong(c: Context, at: Long, on: Boolean = true) = write(c, load(c).map { if (it.at == at) it.copy(wrong = on) else it })
    @Synchronized fun clear(c: Context) = write(c, emptyList())
    /** Your words go, the timings stay: for when chats are cleared or no longer kept. */
    @Synchronized fun forgetWords(c: Context) = write(c, load(c).map { it.copy(heard = "", answer = "") })
    private fun write(c: Context, l: List<AlfieTurn>) { turns.value = l; val f = file(c); if (l.isEmpty()) { f.delete(); return }
        val o = runCatching { f.startWrite() }.getOrNull() ?: return; try { o.write(text(l).toByteArray()); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }

    fun text(l: List<AlfieTurn>): String = JSONArray().apply { l.forEach { t -> put(JSONObject().put("at", t.at).put("took", t.took).put("first", t.first).put("total", t.total).put("heard", t.heard).put("answer", t.answer).put("wrong", t.wrong).apply {
        t.brain?.let { b -> put("brain", JSONObject().put("load", b.load).put("first", b.first).put("total", b.total).put("chip", b.chip).put("pieces", b.pieces).put("ready", b.ready)) } }) } }.toString()
    fun parse(s: String): List<AlfieTurn> { val a = JSONArray(s); return (0 until a.length()).map { i -> val o = a.getJSONObject(i); val b = o.optJSONObject("brain")
        AlfieTurn(o.getLong("at"), o.getString("took"), o.getLong("first"), o.getLong("total"), b?.let { BrainRun(it.getLong("load"), it.getLong("first"), it.getLong("total"), it.getString("chip"), it.getInt("pieces"), it.optBoolean("ready")) }, o.optString("heard"), o.optString("answer"), o.optBoolean("wrong")) } }

    private fun s(ms: Long) = String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)
    private fun middle(l: List<Long>) = l.sorted()[l.size / 2]
    private fun line(b: BrainRun) = "first word ${s(b.first)}, all of it ${s(b.total)}" + (if (b.load > 0) ", of which loading ${s(b.load)}" else "") + ", ${b.pieces} pieces on ${b.chip}" + if (b.ready) ", read ahead" else ""

    /** His part of the report. */
    fun markdown(r: AlfieReport): String = buildString {
        fun cell(t: String, n: Int) = t.replace('\n', ' ').replace("|", "/").let { if (it.length > n) it.take(n) + "\u2026" else it }
        appendLine("## Alfie, the helper on this phone"); appendLine()
        r.about.forEach { (k, v) -> appendLine("- $k: $v") }
        if (r.checks.isNotEmpty()) { appendLine(); appendLine("Test with made-up questions:"); r.checks.forEach { c -> appendLine("- ${c.what}: ${when (c.ok) { true -> "right"; false -> "WRONG"; null -> "done" }}" + (c.run?.let { ", ${line(it)}" } ?: ", no answer")) } }
        if (r.turns.isEmpty()) { appendLine(); appendLine("Nothing asked yet."); return@buildString }
        val thought = r.turns.filter { it.brain != null }
        appendLine(); appendLine("Last ${r.turns.size} things said to him: ${r.turns.groupingBy { it.took }.eachCount().entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" }}. Marked as wrong: ${r.turns.count { it.wrong }}.")
        if (thought.isNotEmpty()) appendLine("With his brain (${thought.size}): usually ${s(middle(thought.map { it.first }))} until something shows, ${s(middle(thought.map { it.total }))} until he is done. Slowest: ${s(thought.maxOf { it.total })}.")
        appendLine()
        r.turns.takeLast(30).reversed().filter { r.words || it.wrong || it.brain != null }.forEach { t ->
            append("- ${if (t.wrong) "WRONG, " else ""}took it for: ${t.took}")
            if (r.words && t.heard.isNotBlank()) append(". Heard \"${cell(t.heard, 160)}\", answered \"${cell(t.answer, 300)}\"")
            appendLine(". " + (t.brain?.let { "Shown after ${s(t.first)}; brain: ${line(it)}" } ?: "Done in ${s(t.total)}"))
        }
        if (!r.words) { appendLine(); appendLine("What was said is left out.") }
    }.trimEnd()
}
