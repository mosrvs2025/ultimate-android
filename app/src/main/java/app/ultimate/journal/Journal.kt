package app.ultimate.journal

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One page of your journal. [id] never changes; [at] is the moment it is about. The words are plain text with light marks: `# title`, `- list`, `- [ ] to do`, `**bold**`, `#tag`. */
data class JournalPage(val id: Long, val at: Long, val text: String, /** 1 rough to 5 great. */ val mood: Int? = null, /** File names in the journal's own photo folder. */ val photos: List<String> = emptyList(),
    val place: String = "", val star: Boolean = false, val edited: Long = at, /** The recording it was told in, in the journal's own voice folder. */ val voice: String = "") {
    /** Its first line with anything in it, without the marks. */
    val title: String get() = text.lineSequence().map(Journal::bare).firstOrNull { it.isNotEmpty() }.orEmpty()
    /** What follows the first line, on one line. */
    val more: String get() { val l = text.lines(); val i = l.indexOfFirst { Journal.bare(it).isNotEmpty() }; return if (i < 0) "" else l.drop(i + 1).map(Journal::bare).filter { it.isNotEmpty() }.joinToString(" ") }
    val tags: List<String> get() = Journal.TAG.findAll(text).map { it.groupValues[1].lowercase(Locale.ROOT) }.distinct().toList()
    val blank: Boolean get() = text.isBlank() && photos.isEmpty() && mood == null
    fun day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
}

/** A page's words, taken apart to be drawn, exported or ticked. [line] is which line of the text it came from. */
sealed interface Block { val line: Int; val text: String
    data class Head(override val line: Int, override val text: String, val level: Int) : Block
    data class Dot(override val line: Int, override val text: String) : Block
    data class Num(override val line: Int, override val text: String, val n: String) : Block
    data class Todo(override val line: Int, override val text: String, val done: Boolean) : Block
    data class Words(override val line: Int, override val text: String) : Block
}
/** A run of words that is bold, slanted or a tag. */
data class Run(val text: String, val bold: Boolean = false, val slant: Boolean = false, val tag: Boolean = false)

/** Everything about the journal that needs no phone. Pure. */
object Journal {
    val MOODS = listOf("Rough", "Low", "Okay", "Good", "Great")
    val TAG = Regex("(?<![\\p{L}\\p{N}&/#])#(\\p{L}[\\p{L}\\p{N}_-]{0,39})")
    private val HEAD = Regex("^(#{1,3}) +(.+)$"); private val TODO = Regex("^\\s*[-*] \\[([ xX])] ?(.*)$"); private val DOT = Regex("^\\s*[-*\u2022] +(.*)$"); private val NUM = Regex("^\\s*(\\d{1,3})[.)] +(.*)$")
    private val INLINE = Regex("\\*\\*(\\S(?:.*?\\S)?)\\*\\*|(?<![\\p{L}\\p{N}*_])[*_](\\S(?:[^*_\n]*?\\S)?)[*_](?![\\p{L}\\p{N}*_])|(?<![\\p{L}\\p{N}&/#])#\\p{L}[\\p{L}\\p{N}_-]{0,39}")

    fun blocks(text: String): List<Block> = text.lines().mapIndexedNotNull { i, l -> when {
        l.isBlank() -> null
        TODO.matches(l) -> TODO.find(l)!!.let { Block.Todo(i, it.groupValues[2], it.groupValues[1] != " ") }
        HEAD.matches(l) -> HEAD.find(l)!!.let { Block.Head(i, it.groupValues[2].trim(), it.groupValues[1].length) }
        DOT.matches(l) -> Block.Dot(i, DOT.find(l)!!.groupValues[1])
        NUM.matches(l) -> NUM.find(l)!!.let { Block.Num(i, it.groupValues[2], it.groupValues[1]) }
        else -> Block.Words(i, l.trimEnd())
    } }
    fun runs(t: String): List<Run> { val out = ArrayList<Run>(); var at = 0
        for (m in INLINE.findAll(t)) { if (m.range.first > at) out += Run(t.substring(at, m.range.first)); val b = m.groupValues[1]; val s = m.groupValues[2]
            out += if (b.isNotEmpty()) Run(b, bold = true) else if (s.isNotEmpty()) Run(s, slant = true) else Run(m.value, tag = true); at = m.range.last + 1 }
        if (at < t.length) out += Run(t.substring(at)); return out }
    fun bare(l: String): String = (blocks(l).firstOrNull()?.text ?: "").let { runs(it).joinToString("") { r -> r.text } }.trim()

    /** Ticks or unticks the to do on that line. */
    fun tick(text: String, line: Int): String { val l = text.lines().toMutableList(); val m = l.getOrNull(line)?.let { TODO.find(it) } ?: return text
        val box = m.groups[1]!!.range.first; l[line] = l[line].replaceRange(box, box + 1, if (m.groupValues[1] == " ") "x" else " "); return l.joinToString("\n") }

    /** What Enter should bring: the next item of a list, or out of the list when the last one was left empty. Null to leave it as typed. Returns the text and where the cursor goes. */
    fun entered(was: String, now: String, cursor: Int): Pair<String, Int>? {
        if (now.length != was.length + 1 || cursor < 1 || now.getOrNull(cursor - 1) != '\n' || was != now.removeRange(cursor - 1, cursor)) return null
        val from = now.lastIndexOf('\n', cursor - 2) + 1; val line = now.substring(from, cursor - 1)
        val next = TODO.find(line)?.let { it.groupValues[2] to "- [ ] " } ?: DOT.find(line)?.let { it.groupValues[1] to line.takeWhile { c -> c.isWhitespace() } + "- " } ?: NUM.find(line)?.let { it.groupValues[2] to "${it.groupValues[1].toInt() + 1}. " } ?: return null
        return if (next.first.isBlank()) now.removeRange(from, cursor) to from else now.substring(0, cursor) + next.second + now.substring(cursor) to cursor + next.second.length
    }
    /** Turns the line the cursor is on into this kind of line, or back. */
    fun mark(text: String, cursor: Int, with: String): Pair<String, Int> { val at = cursor.coerceIn(0, text.length); val from = text.lastIndexOf('\n', at - 1) + 1; val end = text.indexOf('\n', from).let { if (it < 0) text.length else it }; val line = text.substring(from, end)
        val old = Regex("^(?:#{1,3} +|\\s*[-*] \\[[ xX]] ?|\\s*[-*\u2022] +|\\s*\\d{1,3}[.)] +)").find(line)?.value.orEmpty(); val new = if (old.trimStart().take(3) == with.take(3) || old == with) "" else with
        return text.replaceRange(from, from + old.length, new) to (at + new.length - old.length).coerceAtLeast(from) }

    /** Newest first. Every word has to be in it: the text, the place, the mood, or the date as people say it. */
    fun find(all: List<JournalPage>, words: String = "", tag: String? = null, star: Boolean = false, day: LocalDate? = null, zone: ZoneId = ZoneId.systemDefault()): List<JournalPage> {
        val w = words.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        return all.filter { p -> (!star || p.star) && (tag == null || tag in p.tags) && (day == null || p.day(zone) == day) && (w.isEmpty() || (p.text + " " + p.place + " " + p.mood?.let { MOODS[it - 1] }.orEmpty() + " " + SAID.format(p.day(zone))).lowercase(Locale.ROOT).let { t -> w.all { it in t } }) }.sortedWith(compareByDescending<JournalPage> { it.at }.thenByDescending { it.id })
    }
    private val SAID = DateTimeFormatter.ofPattern("EEEE d MMMM d yyyy", Locale.US)

    /** Tags by how often you use them. */
    fun tags(all: List<JournalPage>): List<String> = all.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }
    /** The mood of each day of a month that has a page: the average, or 0 when none was said. */
    fun month(all: List<JournalPage>, m: YearMonth, zone: ZoneId): Map<Int, Int> = all.filter { YearMonth.from(it.day(zone)) == m }.groupBy { it.day(zone).dayOfMonth }.mapValues { (_, l) -> l.mapNotNull { it.mood }.let { if (it.isEmpty()) 0 else Math.round(it.average()).toInt() } }

    /** Pages from this date before: a week, a month, half a year and every year ago. */
    fun back(all: List<JournalPage>, today: LocalDate, zone: ZoneId): List<Pair<String, JournalPage>> {
        val days = listOf("A week ago" to today.minusWeeks(1), "A month ago" to today.minusMonths(1), "Six months ago" to today.minusMonths(6)) + (1L..60L).map { (if (it == 1L) "A year ago" else "$it years ago") to today.minusYears(it) }
        val by = all.filter { it.text.isNotBlank() || it.photos.isNotEmpty() }.groupBy { it.day(zone) }
        return days.mapNotNull { (l, d) -> by[d]?.maxByOrNull { it.text.length }?.let { l to it } }.distinctBy { it.second.id }
    }

    /** Pages that fit a question, best first. Only the words that mean something count. */
    fun recall(all: List<JournalPage>, question: String, most: Int = 3): List<JournalPage> {
        val q = question.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 && it !in PLAIN }.map(::stem).toSet(); if (q.isEmpty()) return emptyList()
        return all.map { p -> val t = (p.text + " " + p.place).lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).map(::stem).toSet(); p to q.count { it in t } }.filter { it.second > 0 }.sortedWith(compareByDescending<Pair<JournalPage, Int>> { it.second }.thenByDescending { it.first.at }).take(most).map { it.first }
    }
    private fun stem(w: String) = if (w.length > 5 && w.endsWith("ing")) w.dropLast(3) else if (w.length > 4 && w.endsWith("ed")) w.dropLast(2) else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w.dropLast(1) else w
    private val PLAIN = "the and was were did what when where who how why that this with have has had about from for you your are can could would should tell there been they them then than last time ever say said write wrote written journal diary page note notes entry remember know does ago mine our out get got his her".split(' ').toSet()

    /** A question to start with: another each day, and another each time you ask. */
    fun question(day: LocalDate, turn: Int): String = ASK[Math.floorMod(day.toEpochDay() * 7 + turn, ASK.size.toLong()).toInt()]
    private val ASK = listOf("What was the best part of today?", "What's on your mind?", "Who made your day better?", "What made you laugh?", "What was hard today?", "What did you learn?", "What are you looking forward to?", "What would you do again?", "What are you proud of?",
        "What do you want to remember about today?", "What did you think about on your walk?", "What drained you, and what gave you energy?", "If today had a title, what would it be?", "What's one thing you'd change?", "What are you grateful for?", "What idea keeps coming back?", "What did you see that you'd never noticed before?", "What do you need tomorrow to be?")

    fun ago(d: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(d, today)) { 0L -> "Today"; 1L -> "Yesterday"; else -> DateTimeFormatter.ofPattern(if (d.year == today.year) "EEEE, MMMM d" else "EEEE, MMMM d, yyyy", Locale.US).format(d) }

    // ---- To take with you, and back ----

    /** A page as a Markdown file, with its facts on top the way other note apps read them. */
    fun markdown(p: JournalPage, zone: ZoneId, photos: String = "photos/"): String = buildString {
        appendLine("---"); appendLine("date: ${DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(p.at).atZone(zone).truncatedTo(ChronoUnit.SECONDS))}")
        p.mood?.let { appendLine("mood: ${MOODS[it - 1].lowercase()}") }; if (p.place.isNotBlank()) appendLine("place: ${quoted(p.place)}")
        if (p.tags.isNotEmpty()) appendLine("tags: [${p.tags.joinToString(", ")}]"); if (p.star) appendLine("starred: true"); appendLine("---"); appendLine()
        append(p.text.trimEnd()); if (p.voice.isNotEmpty()) append("\n\n[What you said](voice/${p.voice})"); p.photos.forEach { append("\n\n![]($photos$it)") }; append('\n')
    }
    private fun quoted(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace('\n', ' ') + "\""

    /** The other way: one of ours, one from another app, or plain text. The date comes from its top, else its name, else [else_]. [id] is left at 0. */
    fun page(name: String, content: String, else_: Long, zone: ZoneId): JournalPage {
        val t = content.removePrefix("\uFEFF").replace("\r\n", "\n"); val top = Regex("^---\n(.*?)\n---(?:\n|$)", RegexOption.DOT_MATCHES_ALL).find(t); val facts = top?.groupValues?.get(1).orEmpty().lines().mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.take(it).trim().lowercase(Locale.ROOT) to l.drop(it + 1).trim().let { v -> if (v.length > 1 && v.first() == '"' && v.last() == '"') v.drop(1).dropLast(1).replace("\\\"", "\"").replace("\\\\", "\\") else v } } }.toMap()
        var body = if (top == null) t else t.removeRange(top.range).trimStart('\n'); val pics = PIC.findAll(body).map { it.groupValues[1].substringAfterLast('/') }.toList(); body = body.replace(PIC, "").trimEnd()
        val at = (facts["date"] ?: facts["created"])?.let { time(it, zone) } ?: Regex("\\d{4}-\\d{2}-\\d{2}").find(name.substringAfterLast('/'))?.let { time(it.value, zone) } ?: else_
        // Tags that are only at the top are kept as words, so nothing is lost.
        val extra = facts["tags"].orEmpty().trim('[', ']').split(',').map { it.trim().trim('"', '\'', '#').replace(' ', '-').lowercase(Locale.ROOT) }.filter { it.isNotEmpty() && TAG.matches("#$it") && it !in JournalPage(0, 0, body).tags }
        return JournalPage(0, at, if (extra.isEmpty()) body else (body + "\n\n" + extra.joinToString(" ") { "#$it" }).trim(), MOODS.indexOfFirst { it.equals(facts["mood"], true) }.takeIf { it >= 0 }?.plus(1), pics, facts["place"].orEmpty(), facts["starred"] == "true")
    }
    private val PIC = Regex("\n*!\\[[^]]*]\\(([^)\\s]+\\.(?:jpe?g|png|webp|heic))\\)", RegexOption.IGNORE_CASE)
    private fun time(s: String, zone: ZoneId): Long? = runCatching { ZonedDateTime.parse(s).toInstant() }.recoverCatching { LocalDateTime.parse(s.replace(' ', 'T')).atZone(zone).toInstant() }.recoverCatching { LocalDate.parse(s.take(10)).atTime(12, 0).atZone(zone).toInstant() }.getOrNull()?.toEpochMilli()

    /** A file name that sorts by date and any computer takes. */
    fun fileName(p: JournalPage, zone: ZoneId): String = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm").format(Instant.ofEpochMilli(p.at).atZone(zone)) + p.title.replace(Regex("[^\\p{L}\\p{N} '-]"), "").trim().take(40).trim().let { if (it.isEmpty()) "" else " $it" }

    fun plain(all: List<JournalPage>, zone: ZoneId): String = all.sortedBy { it.at }.joinToString("\n\n\n") { p -> listOf(head(p, zone), line(p), p.text.trimEnd()).filter { it.isNotBlank() }.joinToString("\n") }.trim() + "\n"
    fun head(p: JournalPage, zone: ZoneId): String = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy, h:mm a", Locale.US).format(Instant.ofEpochMilli(p.at).atZone(zone))
    fun line(p: JournalPage): String = listOfNotNull(p.mood?.let { MOODS[it - 1] }, p.place.ifBlank { null }).joinToString(" \u00b7 ")

    /** One web page that opens anywhere, with the photos inside it when [photo] gives them as data. */
    fun html(all: List<JournalPage>, zone: ZoneId, out: Appendable, photo: (String) -> String?) {
        fun e(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun r(s: String) = runs(s).joinToString("") { x -> if (x.bold) "<b>${e(x.text)}</b>" else if (x.slant) "<i>${e(x.text)}</i>" else if (x.tag) "<span class=\"t\">${e(x.text)}</span>" else e(x.text) }
        out.append("<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>My journal</title><style>body{font:17px/1.65 Georgia,serif;max-width:40em;margin:3em auto;padding:0 1.2em;color:#222;background:#fbfaf7}h1{font-size:2em}article{margin:3.5em 0;break-inside:avoid-page}time{color:#777;font:14px system-ui}.f{color:#777;font:14px system-ui}.t{color:#18776b}img{max-width:100%;border-radius:10px;margin:.6em 0}ul{padding-left:1.2em}.d{list-style:none;margin-left:-1.2em}@media(prefers-color-scheme:dark){body{color:#e8e6e1;background:#14161a}.t{color:#7de8d8}}</style><h1>My journal</h1>")
        all.sortedBy { it.at }.forEach { p -> out.append("<article><time>${e(head(p, zone))}</time>"); line(p).takeIf { it.isNotEmpty() }?.let { out.append("<div class=\"f\">${e(it)}</div>") }; var list = false
            for (b in blocks(p.text)) { val item = b is Block.Dot || b is Block.Todo || b is Block.Num; if (item != list) { out.append(if (item) "<ul>" else "</ul>"); list = item }
                out.append(when (b) { is Block.Head -> "<h${b.level + 1}>${r(b.text)}</h${b.level + 1}>"; is Block.Dot -> "<li>${r(b.text)}</li>"; is Block.Num -> "<li class=\"d\">${b.n}. ${r(b.text)}</li>"; is Block.Todo -> "<li class=\"d\">${if (b.done) "\u2611" else "\u2610"} ${r(b.text)}</li>"; is Block.Words -> "<p>${r(b.text)}</p>" }) }
            if (list) out.append("</ul>"); p.photos.forEach { n -> photo(n)?.let { out.append("<img alt=\"\" src=\"$it\">") } }; out.append("</article>") }
        out.append("</html>")
    }
}
