package app.ultimate.speech

/**
 * Notes picked out of a transcript, without generating any words: every note is one of the transcript's own lines (or a run of them),
 * with its time, so it can be played and checked. Chapters are found where the talk pauses and the vocabulary changes; key points and
 * quotes are the lines that best represent the whole (word weights, as in classic extractive summaries); questions, decisions and
 * actions are lines worded that way. Plain text arithmetic, so it is tested.
 */
object ConversationNotes {
    data class Note(val line: Int, val startMs: Long, val text: String)
    data class Chapter(val firstLine: Int, val lastLine: Int, val startMs: Long, val endMs: Long, val title: String)
    data class Notes(
        val chapters: List<Chapter>, val keyPoints: List<Note>, val quotes: List<Note>,
        val questions: List<Note>, val decisions: List<Note>, val actions: List<Note>,
    )

    private val STOP = (
        "a an the and or but if so of to in on at for from by with about as is are was were be been being am do does did done have has had " +
        "i me my we us our you your he him his she her they them their it its this that these those there here what which who whom whose " +
        "when where why how not no yes yeah okay ok um uh like just really very can could would should will shall may might must " +
        "then than also too only even still well get got go going gonna know think mean right thing things one two lot kind sort " +
        "say said see let's lets let i'm it's that's don't can't i'll we'll you're we're they're there's"
        ).split(' ').toSet()

    fun words(text: String): List<String> = Regex("[\\p{L}\\p{N}']+").findAll(text.lowercase()).map { it.value.trim('\'') }.filter { it.length > 2 && it !in STOP }.toList()

    private val QUESTION = Regex("\\?\\s*$|^(what|why|how|when|where|who|which|can|could|would|should|is|are|do|does|did|will)\\b", RegexOption.IGNORE_CASE)
    private val DECISION = Regex("\\b(we('ve| have)? decided|decided to|we agreed|agreed (to|on|that)|let's go with|we('ll| will) go with|decision is|settled on|final answer)\\b", RegexOption.IGNORE_CASE)
    private val ACTION = Regex("\\b(i'll|i will|we'll|we will|you'll|need to|needs to|have to|has to|going to send|follow up|todo|to-do|action item|by (monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|tonight|next week|end of)|can you|could you|please)\\b", RegexOption.IGNORE_CASE)

    fun build(d: TranscriptDoc, maxPoints: Int = 6, maxQuotes: Int = 3): Notes {
        val lines = d.lines
        if (lines.isEmpty()) return Notes(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val toks = lines.map { words(it.text) }
        // How common each word is in the whole conversation, and in how many lines it appears.
        val tf = HashMap<String, Int>(); val df = HashMap<String, Int>()
        toks.forEach { ws -> ws.forEach { tf[it] = (tf[it] ?: 0) + 1 }; ws.toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
        val n = lines.size.toDouble()
        fun weight(w: String) = (tf[w] ?: 0) * kotlin.math.ln(1 + n / (df[w] ?: 1))
        // A line scores by the weight of its distinct words, gently favouring lines of a usable length.
        val score = toks.mapIndexed { i, ws -> if (ws.size < 3) 0.0 else ws.toSet().sumOf { weight(it) } / kotlin.math.sqrt(ws.size.toDouble()).coerceAtLeast(1.0) * if (lines[i].text.length in 30..240) 1.0 else 0.6 }
        fun note(i: Int) = Note(i, lines[i].startMs, lines[i].text)

        val ranked = score.indices.filter { score[it] > 0 }.sortedByDescending { score[it] }
        val keyPoints = pickSpread(ranked, maxPoints, lines).sorted().map(::note)
        val quotes = ranked.filter { lines[it].text.length in 40..200 && it !in keyPoints.map { k -> k.line } }.take(maxQuotes).map(::note)
        return Notes(
            chapters = chapters(d, toks),
            keyPoints = keyPoints, quotes = quotes,
            questions = lines.indices.filter { QUESTION.containsMatchIn(lines[it].text.trim()) && lines[it].text.trim().endsWith("?") }.map(::note),
            decisions = lines.indices.filter { DECISION.containsMatchIn(lines[it].text) }.map(::note),
            actions = lines.indices.filter { ACTION.containsMatchIn(lines[it].text) && !lines[it].text.trim().endsWith("?") || Regex("^(can|could) you\\b", RegexOption.IGNORE_CASE).containsMatchIn(lines[it].text.trim()) }.map(::note),
        )
    }

    /** The best lines, but not several from the same minute: a summary should cover the whole conversation. */
    private fun pickSpread(ranked: List<Int>, max: Int, lines: List<Line>): List<Int> {
        val out = mutableListOf<Int>()
        for (i in ranked) {
            if (out.size >= max) break
            if (out.none { kotlin.math.abs(lines[it].startMs - lines[i].startMs) < 60_000 }) out += i
        }
        return out
    }

    /**
     * Chapters: a new one starts at a pause of [pauseMs] or more where the words before and after have little in common, or every
     * [maxMs] at the weakest join; none shorter than [minMs]. Each is titled by its most distinctive words.
     */
    fun chapters(d: TranscriptDoc, toks: List<List<String>> = d.lines.map { words(it.text) }, pauseMs: Long = 2_500, minMs: Long = 120_000, maxMs: Long = 600_000): List<Chapter> {
        val lines = d.lines
        if (lines.isEmpty()) return emptyList()
        // How alike the few lines before and after each join are (cosine of word counts): a topic changes where this dips.
        fun counts(from: Int, to: Int) = toks.subList(from.coerceAtLeast(0), to.coerceAtMost(lines.size)).flatten().groupingBy { it }.eachCount()
        fun cosine(x: Map<String, Int>, y: Map<String, Int>): Double {
            if (x.isEmpty() || y.isEmpty()) return 1.0
            val dot = x.entries.sumOf { (w, c) -> c * (y[w] ?: 0).toDouble() }
            return dot / (kotlin.math.sqrt(x.values.sumOf { it * it.toDouble() }) * kotlin.math.sqrt(y.values.sumOf { it * it.toDouble() }))
        }
        val sim = DoubleArray(lines.size) { i -> if (i == 0) 1.0 else { val after = counts(i, i + 3); if (after.values.sum() < 3) 1.0 else cosine(counts(i - 3, i), after) } }
        val cuts = mutableListOf(0)
        for (i in 1 until lines.size) {
            val len = lines[i].startMs - lines[cuts.last()].startMs
            if (len < minMs) continue
            val gap = lines[i].startMs - lines[i - 1].endMs
            val dip = sim[i] < 0.2 && sim[i] <= sim[i - 1] && sim[i] <= sim.getOrElse(i + 1) { 1.0 }
            if ((gap >= pauseMs && dip) || len >= maxMs) cuts += i
        }
        val all = toks.flatten().groupingBy { it }.eachCount()
        return cuts.mapIndexed { k, from ->
            val to = (cuts.getOrNull(k + 1) ?: lines.size) - 1
            val local = toks.subList(from, to + 1).flatten().groupingBy { it }.eachCount()
            val title = local.entries.sortedByDescending { (w, c) -> c * c.toDouble() / (all[w] ?: c) }.take(3).map { it.key }
            Chapter(from, to, lines[from].startMs, lines[to].endMs, title.joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Part ${k + 1}" })
        }
    }

    /**
     * Lines that answer [question], best first: the lines sharing the most of its meaningful words (and their neighbours' context), each
     * with its time. These are the recording's own words, not a written answer.
     */
    fun ask(d: TranscriptDoc, question: String, max: Int = 5): List<Note> {
        val q = words(question).toSet()
        if (q.isEmpty()) return emptyList()
        val df = HashMap<String, Int>()
        d.lines.forEach { l -> words(l.text).toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
        val n = d.lines.size.toDouble()
        return d.lines.indices.map { i ->
            val ws = words(d.lines[i].text).toSet()
            val near = (words(d.lines.getOrNull(i - 1)?.text.orEmpty()) + words(d.lines.getOrNull(i + 1)?.text.orEmpty())).toSet()
            val s = q.sumOf { w -> val idf = kotlin.math.ln(1 + n / (df[w] ?: 1)); (if (w in ws) idf else 0.0) + (if (w in near) 0.3 * idf else 0.0) }
            i to s
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(max).map { (i, _) -> Note(i, d.lines[i].startMs, d.lines[i].text) }
    }
}

/**
 * Checks another transcript (from another app or an AI service, as SRT, WebVTT or "[m:ss] Name: text" lines) against this one, by time:
 * where the words differ and where a different speaker is named. Neither is assumed right; it shows where to listen again.
 */
object TranscriptCompare {
    data class Cue(val startMs: Long, val endMs: Long, val speaker: String?, val text: String)
    data class Difference(val startMs: Long, val theirs: Cue, val ours: List<Int>, val wordMatch: Float, val speakerDiffers: Boolean, val ourSpeaker: String?)

    private val TIME = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[.,](\\d{1,3})|(\\d{1,2}):(\\d{2})[.,](\\d{1,3})")

    private fun ms(t: String): Long? {
        val m = TIME.find(t) ?: return null
        return if (m.groupValues[1].isNotEmpty()) m.groupValues[1].toLong() * 3_600_000 + m.groupValues[2].toLong() * 60_000 + m.groupValues[3].toLong() * 1000 + m.groupValues[4].padEnd(3, '0').toLong()
        else m.groupValues[5].toLong() * 60_000 + m.groupValues[6].toLong() * 1000 + m.groupValues[7].padEnd(3, '0').toLong()
    }

    /** Reads SRT, WebVTT or bracketed-time lines. Speakers are taken from "Name:" or WebVTT's <v Name>. */
    fun parse(text: String): List<Cue> {
        val t = text.replace("\r", "")
        fun speakerOf(s: String): Pair<String?, String> {
            Regex("^<v\\s+([^>]+)>(.*)$").find(s)?.let { return it.groupValues[1].trim() to it.groupValues[2].trim() }
            Regex("^([A-Z][\\p{L}'.-]*(?: [A-Z][\\p{L}'.-]*){0,2}|Speaker \\d+):\\s+(.+)$").find(s)?.let { return it.groupValues[1].trim() to it.groupValues[2].trim() }
            return null to s.trim()
        }
        if (t.contains("-->")) {
            return t.split(Regex("\\n\\s*\\n")).mapNotNull { block ->
                val ls = block.lines().filter { it.isNotBlank() }
                val ti = ls.indexOfFirst { "-->" in it }.takeIf { it >= 0 } ?: return@mapNotNull null
                val (a, b) = ls[ti].split("-->").map { it.trim() }
                val start = ms(a) ?: return@mapNotNull null; val end = ms(b) ?: return@mapNotNull null
                val body = ls.drop(ti + 1).joinToString(" ").replace(Regex("</?[^v][^>]*>"), "").trim()
                if (body.isEmpty()) null else speakerOf(body).let { (sp, tx) -> Cue(start, end, sp, tx) }
            }
        }
        val bracket = Regex("^\\[?(\\d{1,2}:\\d{2}(?::\\d{2})?)\\]?\\s*[-–]?\\s*(.*)$")
        val cues = t.lines().mapNotNull { l ->
            val m = bracket.find(l.trim()) ?: return@mapNotNull null
            val p = m.groupValues[1].split(':').map { it.toLong() }
            val start = if (p.size == 3) p[0] * 3_600_000 + p[1] * 60_000 + p[2] * 1000 else p[0] * 60_000 + p[1] * 1000
            speakerOf(m.groupValues[2]).let { (sp, tx) -> if (tx.isEmpty()) null else Cue(start, start, sp, tx) }
        }
        // Lines with only a start time end where the next begins.
        return cues.mapIndexed { i, c -> c.copy(endMs = cues.getOrNull(i + 1)?.startMs?.takeIf { it > c.startMs } ?: (c.startMs + 5_000)) }
    }

    /** How alike two pieces of text are word for word: 1 is the same words in the same order, 0 nothing in common (edit distance on words). */
    fun similarity(a: String, b: String): Float {
        val x = Regex("[\\p{L}\\p{N}']+").findAll(a.lowercase()).map { it.value }.toList()
        val y = Regex("[\\p{L}\\p{N}']+").findAll(b.lowercase()).map { it.value }.toList()
        if (x.isEmpty() && y.isEmpty()) return 1f
        var prev = IntArray(y.size + 1) { it }
        for (i in 1..x.size) {
            val cur = IntArray(y.size + 1); cur[0] = i
            for (j in 1..y.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
            prev = cur
        }
        return 1f - prev[y.size].toFloat() / maxOf(x.size, y.size)
    }

    /**
     * Each of their cues next to our lines at the same time, flagged when the words match less than [threshold] or a different speaker is
     * named (only when we have assigned speakers there). [tolerantMs] allows for the two having cut the speech in slightly different places.
     */
    fun compare(ours: TranscriptDoc, theirs: List<Cue>, threshold: Float = 0.7f, tolerantMs: Long = 1_500): List<Difference> = theirs.mapNotNull { c ->
        // Our lines that overlap it in time; only when none do, the nearest ones within [tolerantMs] (the two may cut speech slightly apart).
        val idx = ours.lines.indices.filter { ours.lines[it].endMs > c.startMs && ours.lines[it].startMs < c.endMs }
            .ifEmpty { ours.lines.indices.filter { ours.lines[it].endMs + tolerantMs > c.startMs && ours.lines[it].startMs - tolerantMs < c.endMs } }
        val ourText = idx.joinToString(" ") { ours.lines[it].text }
        val match = similarity(ourText, c.text)
        val ourSpeakers = idx.mapNotNull { ours.lines[it].speaker }.distinct().mapNotNull { ours.speakers.getOrNull(it) }
        val speakerDiffers = c.speaker != null && ourSpeakers.isNotEmpty() && ourSpeakers.none { it.equals(c.speaker, ignoreCase = true) }
        if (match < threshold || speakerDiffers) Difference(c.startMs, c, idx, match, speakerDiffers, ourSpeakers.firstOrNull()) else null
    }
}
