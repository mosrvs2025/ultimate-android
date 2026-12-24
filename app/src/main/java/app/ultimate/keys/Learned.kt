package app.ultimate.keys

import org.json.JSONObject
import java.io.File
import kotlin.math.ln

/**
 * The words you use and which one usually follows which. On this phone only, in the app's own folder; "Forget all" empties it. Nothing is
 * learned in password fields, or where an app asks keyboards not to (private browsing). Numbers and anything that isn't a plain word are never kept.
 */
class Learned(private val file: File?) {
    private val words = LinkedHashMap<String, Int>(); private val after = LinkedHashMap<String, LinkedHashMap<String, Int>>()
    var dirty = false; private set
    val count get() = synchronized(this) { words.count { it.value >= SURE } }

    init { runCatching { file?.takeIf { it.exists() }?.readText()?.let(::read) } }

    @Synchronized fun used(word: String, before: String?, sure: Boolean = false) {
        if (!plain(word)) return
        words[word] = (words[word] ?: 0) + if (sure) SURE else 1
        if (before != null && plain(before)) { val m = after.getOrPut(before.lowercase()) { LinkedHashMap() }; m[word] = (m[word] ?: 0) + 1; if (m.size > 12) m.minByOrNull { it.value }?.let { m.remove(it.key) } }
        trim(); dirty = true
    }

    /** You use this word: it is offered, and never corrected. */
    @Synchronized fun mine(word: String) = (words[word] ?: 0) >= SURE
    @Synchronized fun next(before: String, most: Int = 3): List<String> = after[before.lowercase()]?.entries?.sortedByDescending { it.value }?.take(most)?.map { it.key }.orEmpty()
    /** How much likelier what is known of you makes [word]. */
    @Synchronized fun bonus(word: String, before: String?): Float {
        val w = words[word]?.let { ln(1f + it) * 0.45f } ?: 0f
        val p = before?.let { after[it.lowercase()]?.get(word) }?.let { 1.1f + ln(1f + it) * 0.9f } ?: 0f
        return (w + p).coerceAtMost(4.5f)
    }
    @Synchronized fun sureWords(): List<String> = words.filter { it.value >= SURE }.keys.toList()
    @Synchronized fun forget(word: String) { words.remove(word); after.remove(word.lowercase()); after.values.forEach { it.remove(word) }; dirty = true }
    @Synchronized fun forgetAll() { words.clear(); after.clear(); dirty = false; file?.delete() }

    private fun trim() {
        if (words.size > 4_000) words.entries.sortedBy { it.value }.take(800).map { it.key }.forEach { words.remove(it) }
        if (after.size > 2_500) after.entries.sortedBy { e -> e.value.values.sum() }.take(500).map { it.key }.forEach { after.remove(it) }
    }

    @Synchronized fun text(): String = JSONObject().put("w", JSONObject(words as Map<*, *>)).put("n", JSONObject(after.mapValues { JSONObject(it.value as Map<*, *>) })).toString()
    @Synchronized private fun read(s: String) {
        val o = JSONObject(s); o.optJSONObject("w")?.let { w -> w.keys().forEach { words[it] = w.getInt(it) } }
        o.optJSONObject("n")?.let { n -> n.keys().forEach { k -> val m = n.getJSONObject(k); after[k] = LinkedHashMap<String, Int>().also { r -> m.keys().forEach { r[it] = m.getInt(it) } } } }
    }
    fun save() {
        val file = file ?: return; if (!dirty) return
        val t = synchronized(this) { dirty = false; text() }
        runCatching { file.parentFile?.mkdirs(); val tmp = File(file.path + ".new"); tmp.writeText(t); if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) } }
    }

    companion object {
        /** Seen this often, a word is one of yours. */ const val SURE = 3
        fun plain(w: String) = w.length in 1..24 && w.all { it.isLetter() || it == '\'' } && w.any { it.isLetter() }
    }
}
