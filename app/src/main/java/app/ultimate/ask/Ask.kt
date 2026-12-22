package app.ultimate.ask

import app.ultimate.left.LeftThings
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.exp
import kotlin.math.sqrt

/** What a question is about. [label] names it on the "I meant…" chips. */
enum class AskKind(val label: String) {
    Messages("Messages"), ScreenTime("Screen time"), Copied("Copied"), Media("Photos and videos"), Files("Files"), Storage("Storage"),
    Battery("Battery"), Apps("Apps"), Played("Music and videos played"), Health("Health"), Calendar("Calendar"), Recordings("Recordings"),
    Contact("People"), Drives("Drives"), Things("Where I left it"), Other("Something else"),
}

/** A stretch of time named in a question, from [from] up to [to]. */
data class AskWhen(val from: Long, val to: Long, val label: String)

/** An app or person a question can name. */
data class AskName(val id: String, val label: String)

/**
 * A question as understood. [sure] is how sure the kind is (0 to 1) and [next] the other likely kinds. [topic] is what's left to look
 * for ("car insurance"). [shape] is the question with every name, topic and time taken out: the only thing ever kept for learning.
 */
data class AskQuery(
    val text: String, val kind: AskKind, val sure: Float, val next: List<AskKind>, val app: AskName? = null, val person: String? = null,
    val time: AskWhen? = null, val topic: List<String> = emptyList(), val shape: List<String> = emptyList(),
    /** How likely the best of [next] is: worth offering as a choice even when it isn't sure enough to answer. */
    val nextSure: Float = 0f,
) {
    /** Sure enough to answer. Below this it's only a search. */
    val answers get() = kind != AskKind.Other && sure >= MIN_SURE
    /** The kinds to offer when it isn't sure enough to answer, or none. */
    val maybe get() = if (answers) emptyList() else if (kind != AskKind.Other) (listOf(kind) + next).distinct() else if (nextSure >= 0.04f) next else emptyList()
    companion object { const val MIN_SURE = 0.55f }
}

/** Finds the time in a question: "yesterday", "last night", "on Tuesday", "3 days ago". */
object AskTime {
    private const val DAYS = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private val PATTERN = Regex("\\b((?:in|over|for|within)?\\s*(?:the )?(?:last|past) (\\d+|few|couple of) (minutes?|hours?|days?|weeks?|months?)|(\\d+|a|an) (minutes?|hours?|days?|weeks?|months?) ago" +
        "|last night|tonight|today|yesterday|tomorrow|this (?:morning|afternoon|evening|week|weekend|month)|(?:last|next) (?:week|weekend|month)|(?:on |from |last |next |this )?($DAYS)(?: night| morning)?)\\b")

    /** Where the time is in [text] (already lower case), and what it means. [ahead]: "Friday" is the next one, not the last. */
    fun find(text: String, now: Long, zone: ZoneId, ahead: Boolean = false): Pair<IntRange, AskWhen>? {
        val m = PATTERN.find(text) ?: return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(d: LocalDate, hour: Int = 0) = d.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        fun day(d: LocalDate, label: String) = AskWhen(at(d), at(d.plusDays(1)), label)
        val s = m.value.trim()
        val monday = today.with(DayOfWeek.MONDAY)
        val w = when {
            s == "today" -> day(today, "today")
            s == "yesterday" -> day(today.minusDays(1), "yesterday")
            s == "tomorrow" -> day(today.plusDays(1), "tomorrow")
            // Asked at 2 am, "tonight" and "last night" both mean the night you're in or just had.
            s == "last night" -> AskWhen(at(today.minusDays(1), 18), at(today, 6), "last night")
            s == "tonight" -> AskWhen(at(today, 18), at(today.plusDays(1), 6), "tonight")
            s == "this morning" -> AskWhen(at(today, 4), at(today, 12), "this morning")
            s == "this afternoon" -> AskWhen(at(today, 12), at(today, 18), "this afternoon")
            s == "this evening" -> AskWhen(at(today, 17), at(today.plusDays(1)), "this evening")
            s == "this week" -> AskWhen(at(monday), at(monday.plusDays(7)), "this week")
            s == "last week" -> AskWhen(at(monday.minusDays(7)), at(monday), "last week")
            s == "next week" -> AskWhen(at(monday.plusDays(7)), at(monday.plusDays(14)), "next week")
            s == "this weekend" -> AskWhen(at(monday.plusDays(5)), at(monday.plusDays(7)), "this weekend")
            s == "last weekend" -> AskWhen(at(monday.minusDays(2)), at(monday), "last weekend")
            s == "next weekend" -> AskWhen(at(monday.plusDays(12)), at(monday.plusDays(14)), "next weekend")
            s == "this month" -> AskWhen(at(today.withDayOfMonth(1)), at(today.withDayOfMonth(1).plusMonths(1)), "this month")
            s == "last month" -> AskWhen(at(today.withDayOfMonth(1).minusMonths(1)), at(today.withDayOfMonth(1)), "last month")
            s == "next month" -> AskWhen(at(today.withDayOfMonth(1).plusMonths(1)), at(today.withDayOfMonth(1).plusMonths(2)), "next month")
            m.groupValues[2].isNotEmpty() -> {
                val n = m.groupValues[2].toIntOrNull() ?: if (m.groupValues[2] == "few") 3 else 2
                AskWhen(now - n * unit(m.groupValues[3]), now, "in the last $n ${m.groupValues[3].trimEnd('s')}${if (n == 1) "" else "s"}")
            }
            m.groupValues[4].isNotEmpty() -> {
                val n = m.groupValues[4].toIntOrNull() ?: 1; val u = unit(m.groupValues[5]); val then = now - n * u
                if (u >= DAY) day(Instant.ofEpochMilli(then).atZone(zone).toLocalDate(), s) else AskWhen(then - u / 2, then + u / 2, s)
            }
            else -> {
                val d = DayOfWeek.valueOf(m.groupValues[6].uppercase(Locale.ROOT)); val name = m.groupValues[6].replaceFirstChar { it.uppercase() }
                val gap = (d.value - today.dayOfWeek.value + 7) % 7
                val date = if (ahead || s.startsWith("next ")) today.plusDays(if (gap == 0 && s.startsWith("next ")) 7L else gap.toLong())
                    else today.minusDays(((7 - gap) % 7).let { if (it == 0 && s.startsWith("last ")) 7 else it }.toLong())
                day(date, if (date == today) "today" else "on $name")
            }
        }
        return m.range to w
    }

    const val DAY = 86_400_000L
    private fun unit(s: String) = when (s.trimEnd('s')) { "minute" -> 60_000L; "hour" -> 3_600_000L; "day" -> DAY; "week" -> 7 * DAY; else -> 30 * DAY }
}

/**
 * A very small model of our own that reads what a question is about. It learns from example phrases (`assets/ask_phrases.json`) and from
 * your corrections, in a moment, on the phone: one weight per word or word pair for each kind (softmax regression). No downloads.
 */
class AskModel private constructor(private val vocab: Map<String, Int>, private val weights: Array<FloatArray>) {
    /** Whether [word] is one the phrases use. Anything else is a topic to look for. */
    fun knows(word: String) = "1:$word" in vocab

    fun score(shape: List<String>): List<Pair<AskKind, Float>> {
        val f = ids(shape, vocab)
        val s = FloatArray(KINDS.size) { k -> f.fold(0f) { a, i -> a + weights[k][i] } }
        return softmax(s).mapIndexed { i, p -> KINDS[i] to p }.sortedByDescending { it.second }
    }

    companion object {
        private val KINDS = AskKind.entries
        /** A correction counts as much as this many built-in phrases. */
        private const val LEARNED = 4

        fun train(phrases: Map<AskKind, List<String>>, learned: List<Pair<AskKind, List<String>>> = emptyList()): AskModel {
            val all = phrases.flatMap { (k, v) -> v.map { k to AskText.shape(it) } } + learned.flatMap { l -> List(LEARNED) { l } }
            val vocab = HashMap<String, Int>()
            all.forEach { (_, s) -> features(s).forEach { vocab.getOrPut(it) { vocab.size } } }
            val x = all.map { ids(it.second, vocab) }; val y = IntArray(all.size) { all[it].first.ordinal }
            val w = Array(KINDS.size) { FloatArray(vocab.size) }
            val order = all.indices.toMutableList(); val r = java.util.Random(1)
            repeat(60) {
                order.shuffle(r)
                for (n in order) {
                    val f = x[n]; if (f.isEmpty()) continue
                    val p = softmax(FloatArray(KINDS.size) { k -> f.fold(0f) { a, i -> a + w[k][i] } })
                    val step = 0.5f / sqrt(f.size.toFloat())
                    for (k in KINDS.indices) { val g = (if (k == y[n]) 1f else 0f) - p[k]; for (i in f) w[k][i] = w[k][i] * 0.9999f + step * g }
                }
            }
            return AskModel(vocab, w)
        }

        private fun features(s: List<String>) = s.map { "1:$it" } + s.zipWithNext { a, b -> "2:$a $b" } + s.take(1).map { "0:$it" }
        private fun ids(s: List<String>, vocab: Map<String, Int>) = features(s).mapNotNull { vocab[it] }.toIntArray()
        private fun softmax(s: FloatArray): FloatArray { val m = s.max(); val e = FloatArray(s.size) { exp(s[it] - m) }; val t = e.sum(); return FloatArray(s.size) { e[it] / t } }
    }
}

/** Turns words into the shape [AskModel] reads: small words dropped, endings taken off, names and times replaced by a mark. */
object AskText {
    const val APP = "zapp"; const val PERSON = "zperson"; const val WHEN = "zwhen"; const val TOPIC = "ztopic"
    private val SMALL = "a an the that this is was s to of in for on at with some please me can you it im just all earlier now".split(" ").toSet()
    private val SAME = mapOf("whats" to "what", "wheres" to "where", "whens" to "when", "whos" to "who", "pictures" to "photo", "picture" to "photo", "pics" to "photo", "pic" to "photo", "photos" to "photo", "images" to "photo",
        "image" to "photo", "texted" to "text", "texts" to "text", "videos" to "video", "songs" to "song", "apps" to "app", "hours" to "hour", "msg" to "message", "msgs" to "message", "messages" to "message", "notifs" to "notification", "vid" to "video", "vids" to "video", "clip" to "video", "clips" to "video")

    fun plain(t: String): String = Normalizer.normalize(t.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("['’]s\\b"), "s").replace(Regex("['’]"), "")
    fun words(t: String) = Regex("[\\p{L}\\p{N}]+").findAll(plain(t)).map { it.value }.toList()

    fun stem(w: String): String {
        SAME[w]?.let { return it }
        for (s in listOf("ing", "ed", "es", "s")) if (w.length > s.length + 3 && w.endsWith(s)) return w.dropLast(s.length)
        return w
    }

    /** A training phrase's shape. Its marks are written in capitals: APP, PERSON, WHEN, TOPIC. */
    fun shape(phrase: String): List<String> = phrase.split(' ').flatMap { w ->
        when (w) { "APP" -> listOf(APP); "PERSON" -> listOf(PERSON); "WHEN" -> listOf(WHEN); "TOPIC" -> listOf(TOPIC); else -> words(w).filter { it !in SMALL }.map(::stem) }
    }
    fun small(w: String) = w in SMALL
}

/** Reads a question: takes out the time, the app and the person, asks [AskModel] what kind it is, and keeps the rest as the topic. */
class AskParser(private val model: AskModel) {
    /** The names worth looking for in a question: full names and first names, leaving out ones that are everyday words here ("Will", "May"). */
    fun names(contacts: List<String>): List<String> = contacts.flatMap { listOf(it.trim(), it.trim().substringBefore(' ')) }.distinct()
        .filter { n -> val w = AskText.words(n); w.isNotEmpty() && n.length >= 3 && (w.size > 1 || w[0] !in EVERYDAY && !AskText.small(w[0]) && w[0] !in NOBODY && !model.knows(AskText.stem(w[0]))) }

    fun parse(text: String, apps: List<AskName>, people: List<String>, now: Long, zone: ZoneId = ZoneId.systemDefault()): AskQuery {
        var t = AskText.plain(text)
        val time = AskTime.find(t, now, zone)?.also { t = t.replaceRange(it.first, " ${AskText.WHEN} ") }?.second
        // Everything after "about" is what to look for, whatever the words are.
        val about = Regex("\\babout (?!${AskText.WHEN})(.+)$").find(t)?.takeIf { !it.groupValues[1].startsWith("me") }
        var app: AskName? = null; var person: String? = null
        for (a in apps.filter { it.label.length >= 3 && AskText.plain(it.label) !in GENERIC }.sortedByDescending { it.label.length }) {
            if (AskText.plain(a.label) !in t) continue
            val m = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(AskText.plain(a.label))}(?![\\p{L}\\p{N}])").find(t) ?: continue
            app = a; t = t.replaceRange(m.range, " ${AskText.APP} "); break
        }
        for (p in people.filter { it.length >= 3 }.sortedByDescending { it.length }) {
            if (AskText.plain(p) !in t) continue
            val m = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(AskText.plain(p))}s?(?![\\p{L}\\p{N}])").find(t) ?: continue
            person = p; t = t.replaceRange(m.range, " ${AskText.PERSON} "); break
        }
        if (person == null) NAMED.firstNotNullOfOrNull { it.find(t) }?.let { m ->
            val g = m.groups[1]!!
            if (g.value !in NOBODY && !g.value.startsWith("z") && !AskText.small(g.value)) { person = g.value; t = t.replaceRange(g.range, " ${AskText.PERSON} ") }
        }
        val marks = setOf(AskText.APP, AskText.PERSON, AskText.WHEN)
        val topic = ArrayList<String>()
        val shape = AskText.words(t).filter { !AskText.small(it) }.map { w ->
            if (w in marks) w else AskText.stem(w).let { s -> if (model.knows(s)) s else { topic += w; AskText.TOPIC } }
        }.let { s -> s.filterIndexed { i, w -> w != AskText.TOPIC || i == 0 || s[i - 1] != AskText.TOPIC } }
        // A name on its own is a search, not a question.
        val ranked = if (shape.isEmpty() || shape.size == 1 && (shape[0] in marks || shape[0] == AskText.TOPIC)) listOf(AskKind.Other to 1f) else model.score(shape).let { r ->
            // "Where is my resume" is built like "where is my watch", but it's a file.
            val files = r.indexOfFirst { it.first == AskKind.Files }
            if (LeftThings.plainly(text)) listOf(AskKind.Things to 1f) + r.filter { it.first != AskKind.Things }
            else if (r[0].first == AskKind.Things && topic.isNotEmpty() && files > 0 && !LeftThings.speaksOf(text)) listOf(AskKind.Files to r[0].second, AskKind.Things to r[files].second) + r.filter { it.first != AskKind.Files && it.first != AskKind.Things } else r
        }
        val (kind, sure) = ranked.first()
        val said = about?.groupValues?.get(1)?.let { a -> AskText.words(a).filter { it !in marks && !AskText.small(it) && it !in FILL } }.orEmpty()
        val whenAsked = if (kind == AskKind.Calendar) AskTime.find(AskText.plain(text), now, zone, ahead = true)?.second else time
        return AskQuery(text.trim(), kind, sure, ranked.drop(1).map { it.first }.filter { it != AskKind.Other }.take(3), app, person, whenAsked, (said + topic).distinct(), shape,
            ranked.drop(1).firstOrNull { it.first != AskKind.Other }?.second ?: 0f)
    }

    private companion object {
        /** App names that are also everyday words: "my photos" isn't about the Photos app. */
        val GENERIC = setOf("phone", "messages", "message", "clock", "calendar", "camera", "photos", "gallery", "files", "my files", "notes", "settings", "contacts", "recorder", "voice recorder", "music", "video", "videos", "weather",
            "health", "home", "reminder", "reminders", "calculator", "internet", "store", "maps", "battery", "apps", "news", "wallet", "link", "find", "tips")
        val NAMED = listOf(Regex("^(?:call|phone|ring|text|dial) (?:my )?(\\p{L}+)$"), Regex("\\bdid (?:my )?(\\p{L}+) (?:say|text|send|write|message|call|reply|ask|want)\\b"),
            Regex("\\bhas (?:my )?(\\p{L}+) (?:replied|texted|written|called)\\b"), Regex("\\b(?:messages?|texts?) from (?:my )?(\\p{L}+)\\b"), Regex("\\b(\\p{L}+?)s? (?:phone )?number\\b"))
        val NOBODY = setOf("i", "we", "you", "they", "he", "she", "it", "anyone", "anybody", "someone", "who", "my", "her", "his", "their", "the", "phone", "back", "last", "what", "that", "find", "me", "copied", "a")
        val EVERYDAY = setOf("will", "may", "mark", "bill", "grace", "hope", "april", "june", "august", "art", "rose", "dash", "work", "home", "bank", "doctor", "office", "car")
        val FILL = setOf("my", "i", "we", "said", "say", "talked")
    }
}
