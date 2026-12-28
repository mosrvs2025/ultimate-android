package app.ultimate.alfie

import android.content.Context
import android.util.AtomicFile
import app.ultimate.orb.Fresh
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** One thing he picked up from a chat: when, what, and your own words it came from. */
internal data class Pick(val day: LocalDate, val text: String, val said: String, val chat: Long)

/**
 * What is worth remembering out of what you said. He proposes, the phone checks: every word must be yours, and most of them from one message
 * that says something, not one that asks, plays or holds a secret. Pure. Tried with scripts/brain/recall.py: 22 of 24 found, nothing wrong.
 */
internal object Picks {
    const val ASK = "You read what a user said to their companion today and pick out lasting facts about the user: names of people and pets, relationships, likes and dislikes, work, health, places, goals, how they want things done. " +
        "Skip questions, commands, jokes, things about the world, and what is only true today. " +
        "Write one short line for each fact, starting with the number of the message in square brackets, in the form [2] Your sister is called Ana. Say who it is about by name or as \"your sister\", never he or she. Use only words from the messages, add nothing. If there is nothing to keep, write NONE."
    val TURNS = listOf("1. what's the weather like\n2. my sister Ana is coming over on Saturdays, she's allergic to nuts\n3. haha you're funny\n4. no mushrooms please, I can't stand them", "[2] Your sister is called Ana.\n[2] Ana is allergic to nuts.\n[4] You can't stand mushrooms.",
        "1. set a timer for ten minutes\n2. I'm so tired today\n3. how tall is the Eiffel tower", "NONE")
    private val STOP = "your you're you is are was were a an the and or of to in on for with has have had called name named do does don't not no it that this his her their he she they at from as be been i i'm my me am like likes user dislike dislikes hate hates want wants prefer prefers".split(' ').toSet()
    private val ASKS = Regex("\\?\\s*$|^(?:so |and |hey |ok |okay |but |well )*(?:what|when|where|who|why|how|which|do|does|did|am|was|were|have|has|had|is|are|should|could|can|will|would|tell|give|set|play|open|remind|write|make)\\b", RegexOption.IGNORE_CASE)
    private val PLAY = Regex("\\b(?:imagine|pretend|what if|suppose|lol|lmao|jk|just kidding|joking)\\b", RegexOption.IGNORE_CASE)
    private val SECRET = Regex("\\b(?:password|passcode|pin|cvv|code|social security|ssn|card number|account number)\\b|\\d[\\d -]{5,}\\d", RegexOption.IGNORE_CASE)
    /** What he misses most often is what you can't stand, and that needs no model: it stays in your own words. */
    private val SURE = Regex("\\b(?:i (?:don't|do not|never) (?:eat|drink|smoke|drive|like)|i can't (?:stand|eat|drink)|i(?:'m| am) allergic to|i (?:love|hate)) (?!it\\b|this\\b|that\\b|you\\b|them\\b|when\\b|to\\b)[\\p{L}' -]{3,40}", RegexOption.IGNORE_CASE)
    private fun plain(s: String) = s.replace('\u2019', '\'')
    private fun words(s: String) = Regex("[\\p{L}\\p{N}']+").findAll(plain(s).lowercase(Locale.ROOT)).map { it.value }.toList()
    private fun telling(s: String) = words(s).filter { it !in STOP }
    private fun List<String>.has(w: String) = any { it.startsWith(w.take(4)) }

    /** Never shown to him, whatever it is about. */
    fun secret(m: String) = SECRET.containsMatchIn(m)
    /** Says something, rather than asking, playing or wanting something done. */
    fun says(m: String) = !(ASKS.containsMatchIn(plain(m)) || PLAY.containsMatchIn(m) || secret(m)) && words(m).size >= 3
    fun ask(said: List<String>) = said.mapIndexed { i, m -> "${i + 1}. ${m.replace('\n', ' ').take(300)}" }.joinToString("\n")

    /** What holds of his [raw] answer to [said], each with the message it came from. */
    fun read(raw: String?, said: List<String>): List<Pair<String, String>> {
        val mine = said.map(::words); val day = mine.flatten(); val out = ArrayList<Pair<String, String>>()
        for (x in Regex("^\\[\\d+]\\s*(.+)$", RegexOption.MULTILINE).findAll(raw.orEmpty())) {
            val t = x.groupValues[1].trim(); val w = telling(t); if (w.isEmpty() || t.length > 160 || Regex("^(?:he|she|they|it|his|her)\\b", RegexOption.IGNORE_CASE).containsMatchIn(t) || !w.all { day.has(it) }) continue
            val best = said.indices.filter { says(said[it]) }.maxByOrNull { i -> w.count { mine[i].has(it) } } ?: continue
            if (w.count { mine[best].has(it) } * 2 > w.size) out += t to said[best]
        }
        for (m in said) if (says(m) && out.none { it.second == m }) SURE.find(plain(m))?.let { out += "You said: \u201C${it.value.trim()}\u201D" to m }
        return out
    }

    /** You have one of these at a time, so the newest counts. */
    private val ONE = "(name|boss|job|girlfriend|boyfriend|wife|husband|partner|birthday|age|address)"
    private fun topic(t: String) = (Regex("\\byour $ONE(?:'s name)? is\\b|\\bis your $ONE\\b\\.?$", RegexOption.IGNORE_CASE).find(plain(t)))?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.lowercase(Locale.ROOT)
    fun key(t: String) = telling(t).sorted().joinToString(" ")
    /** Newest first, each thing once. [gone]: what you took out before, which stays out. */
    fun add(all: List<Pick>, new: List<Pick>, gone: Set<String>, told: List<String> = emptyList()): List<Pick> {
        var l = all
        for (p in new) { val w = telling(p.text).toSet(); if (key(p.text) in gone || told.any { telling(it).containsAll(w) } || l.any { telling(it.text).containsAll(w) }) continue
            val t = topic(p.text); l = listOf(p) + l.filterNot { w.containsAll(telling(it.text)) || t != null && topic(it.text) == t } }
        return l.take(MOST)
    }
    const val MOST = 300
    fun date(d: LocalDate, today: LocalDate): String = DateTimeFormatter.ofPattern(if (d.year == today.year) "MMMM d" else "MMMM d, yyyy", Locale.US).format(d)
    fun note(p: Pick, today: LocalDate) = Note(NoteKind.Told, "On ${date(p.day, today)}: ${p.text}")
    /** What he should have in mind when a name or a word of it comes up, also when you ask nothing. */
    fun near(all: List<Pick>, said: String, most: Int = 3): List<Pick> { val w = telling(said).filter { it.length >= 3 }.toSet(); if (w.isEmpty()) return emptyList()
        return all.map { p -> p to telling(p.text).count { it.length >= 3 && it in w } }.filter { it.second > 0 }.sortedByDescending { it.second }.take(most).map { it.first } }

    private val WHAT = Regex("\\bwhat (?:did|have|do) you (?:just |recently )?(?:learn|learned|learnt|pick|picked)\\b.*\\b(?:me|chats?)\\b|\\bwhat's new about me\\b|\\bwhat did you (?:learn|pick up)(?: lately| recently| last night| overnight)?\\W*$", RegexOption.IGNORE_CASE)
    fun asks(said: String) = WHAT.containsMatchIn(plain(said))
    fun tell(all: List<Pick>, on: Boolean): String = when {
        all.isNotEmpty() -> "This is what I picked up lately. ${all.take(4).joinToString(" ") { it.text.trimEnd('.') + "." }}" + if (all.size > 4) " And ${all.size - 4} more, behind the gear in our chat." else " Wrong? Take it out behind the gear in our chat."
        on -> "Nothing yet. I go over our chats at night, on the charger."
        else -> "I don't go over our chats yet. You can turn that on behind the gear in our chat: Learn from our chats."
    }
}

/** What he picked up, in one file only this app can open, in no backup. Off until you turn it on. */
internal object PickStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("picks", Context.MODE_PRIVATE)
    private fun file(c: Context) = AtomicFile(File(c.applicationContext.noBackupFilesDir, "picks.json"))
    val all = MutableStateFlow<List<Pick>?>(null)
    /** How many lines of each chat he went over. */ private var seen: Map<Long, Int> = emptyMap(); private val one = Mutex()
    fun on(c: Context) = prefs(c).getBoolean("on", false)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); DiaryStore.replan(c) }
    private fun gone(c: Context) = prefs(c).getStringSet("gone", emptySet()).orEmpty()

    @Synchronized fun load(c: Context): List<Pick> = all.value ?: runCatching { read(String(file(c).readFully())) }.getOrDefault(emptyList<Pick>() to emptyMap()).let { (l, s) -> seen = s; all.value = l; l }
    @Synchronized private fun write(c: Context, l: List<Pick>, s: Map<Long, Int> = seen) { all.value = l; seen = s; val f = file(c); val o = runCatching { f.startWrite() }.getOrNull() ?: return; try { o.write(text(l, s).toByteArray()); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }
    fun text(l: List<Pick>, s: Map<Long, Int>): String = JSONObject().put("picks", JSONArray().apply { l.forEach { put(JSONObject().put("d", it.day.toString()).put("t", it.text).put("s", it.said).put("c", it.chat)) } }).put("seen", JSONObject().apply { s.forEach { (k, v) -> put(k.toString(), v) } }).toString()
    fun read(t: String): Pair<List<Pick>, Map<Long, Int>> { val o = JSONObject(t); val a = o.getJSONArray("picks"); val s = o.getJSONObject("seen")
        return (0 until a.length()).mapNotNull { i -> runCatching { val x = a.getJSONObject(i); Pick(LocalDate.parse(x.getString("d")), x.getString("t"), x.getString("s"), x.getLong("c")) }.getOrNull() } to s.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to s.getInt(k) } }.toMap() }

    /** Taken out for good: he won't pick it up again. */
    @Synchronized fun forget(c: Context, p: Pick) { prefs(c).edit().putStringSet("gone", (listOf(Picks.key(p.text)) + gone(c)).take(400).toSet()).apply(); write(c, load(c) - p) }
    /** A chat you delete takes what came from it along. Null: all of them. */
    @Synchronized fun without(c: Context, chat: Long?) { val l = load(c); if (l.isEmpty() && seen.isEmpty()) return; if (chat == null) write(c, emptyList(), emptyMap()) else write(c, l.filter { it.chat != chat }, seen - chat) }
    fun left(c: Context): Boolean { load(c); return ChatStore.load(c).any { x -> x.lines.drop(seen[x.id] ?: 0).any { it.mine && Picks.says(it.text) } } }

    /** Goes over what is new in your chats, oldest first; how many things he picked up, or null when he couldn't. It carries on where it was. */
    suspend fun go(c: Context, chats: Int = 12, part: (Float) -> Unit = {}): Int? = one.withLock {
        val e = LocalChat.engine?.takeIf { it.ready(c) } ?: return@withLock null; load(c); var n = 0
        val todo = ChatStore.load(c).filter { x -> x.lines.drop(seen[x.id] ?: 0).any { it.mine && Picks.says(it.text) } }.sortedBy { it.last }.takeLast(chats)
        for ((i, x) in todo.withIndex()) { part(i.toFloat() / todo.size); val day = java.time.Instant.ofEpochMilli(x.last).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            for (said in x.lines.drop(seen[x.id] ?: 0).filter { it.mine && !Picks.secret(it.text) }.map { it.text }.chunked(8)) { if (said.none(Picks::says)) continue
                val raw = try { e.recall(c, said) } catch (x: CancellationException) { throw x } catch (_: Exception) { null } ?: return@withLock null
                // The chat may have been deleted while he was reading it.
                if (ChatStore.load(c).none { it.id == x.id }) break
                val had = load(c); val now = Picks.add(had, Picks.read(raw, said).map { (t, s) -> Pick(day, t, s.take(200), x.id) }, gone(c), Known.all(c)); n += (now - had.toSet()).size; write(c, now) }
            synchronized(this) { if (ChatStore.load(c).any { it.id == x.id }) write(c, load(c), seen + (x.id to x.lines.size)) } }
        part(1f); if (n > 0) Fresh.did(c, "learns"); n
    }
}
