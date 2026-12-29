package app.ultimate.alfie

import java.util.Locale

/** What the phone may tell him about you. Each has its own switch. */
enum class NoteKind(val label: String, val sees: String, val tool: String) {
    Told("What you told me", "Things you asked me to remember", ""),
    Plans("Calendar", "What's coming up in the next week", "schedule"),
    Places("Places", "Where you usually are, and when", "identities"),
    Body("Health", "Sleep, steps and workouts, while You is unlocked", "health"),
    Phone("Phone use", "Apps, screen time and habits", "timeline"),
    Music("Music and videos", "What you play and watch", "timeline"),
    People("People", "Who writes to you most, not what they say", "inbox"),
    Road("Drives", "How often and how far you drive", "drive"),
    Journal("Your journal", "What you wrote, when you ask about it. Not while the journal is locked", "journal"),
    Sky("Weather", "The weather where you are, when you turned it on at home", ""),
    Making("Photos and focus", "How much you shoot, record and focus", "timeline"),
}

/** One thing the phone knows about you, already worked out: he only has to say it. */
data class Note(val kind: NoteKind, val text: String)

/**
 * Chooses what he is told before he answers a question about you, and reads which of it he used. Pure. Tried with scripts/brain/know.py:
 * he is honest about what isn't there, but compares numbers badly, so a note says which way things went and never leaves that to him.
 */
object Notes {
    const val MOST = 14
    private val ASKS = Regex("^(?:so |and |hey |ok |okay |but |well )*(?:what|when|where|who|why|how|which|do|does|did|am|was|were|have|has|had|is|are|should|could|can|will|would|tell|describe|guess|sum|roast|give)\\b", RegexOption.IGNORE_CASE)
    private val SELF = Regex("\\b(?:i|i'm|i've|my|mine|myself)\\b|\\b(?:about|know|describe|roast|understand|help|tell) me\\b", RegexOption.IGNORE_CASE)
    private val HELP = Regex("\\b(?:help me|tell me|give me|can you|could you|will you|would you)\\b(?!.*\\b(?:i|i'm|i've|my|mine|myself|about me|know me)\\b)", RegexOption.IGNORE_CASE)
    private val WIDE = Regex("\\bknow (?:about )?me\\b|\\babout me\\b|\\b(?:describe|roast) me\\b|\\bwhy\\b|\\b(?:worse|better|more|less|fewer|enough|too much|slacking|lately|usually|normally|habits?|patterns?|routine|changed?|changing|compared?|should i|improve|proud|worried?|typical|average day|my (?:day|week|month|life))\\b", RegexOption.IGNORE_CASE)
    private fun plain(s: String) = s.replace('’', '\'').trim()

    /** A question about you, not about the world. "I had a long day" is talk, not a question. */
    fun mine(said: String): Boolean = plain(said).let { t -> (ASKS.containsMatchIn(t) || t.endsWith('?')) && SELF.containsMatchIn(t) && !HELP.containsMatchIn(t) }
    /** One that takes more than looking up a single number, so the ordinary answer would miss the point. */
    fun wide(said: String): Boolean = mine(said) && WIDE.containsMatchIn(plain(said))

    private val HINTS = mapOf(
        NoteKind.Plans to "tomorrow|today|week|plan|calendar|appointment|busy|free|coming|next|watch out|tonight|weekend",
        NoteKind.Places to "place|where|work|home|gym|go|went|been|visit|out|shift|job|here|arriv|leav|left|get to|got to",
        NoteKind.Body to "sleep|slept|tired|steps|walk|gym|workout|exercise|heart|health|active|lazy|rest|energy|fit|slacking",
        NoteKind.Phone to "phone|screen|app|apps|scroll|time|waste|habit|distract|unlock|late|night",
        NoteKind.Music to "music|song|listen|artist|band|watch|video|youtube|play|taste",
        NoteKind.People to "who|friend|people|talk|text|message|write|family|close|social",
        NoteKind.Road to "drive|driving|car|road|trip|miles|commute|traffic",
        NoteKind.Making to "photo|picture|focus|work on|working|project|create|record|make",
        NoteKind.Told to "name|dog|cat|wife|husband|birthday|favorite|told|remember",
    ).mapValues { Regex("\\b(?:${it.value})", RegexOption.IGNORE_CASE) }
    private val WORD = Regex("[\\p{L}\\p{N}]{3,}"); private val DULL = setOf("the", "and", "what", "when", "have", "with", "about", "you", "your", "are", "was", "how", "did", "does", "been", "that", "this", "for", "last", "most", "days", "day")
    private fun words(s: String) = WORD.findAll(s.lowercase(Locale.ROOT)).map { it.value }.filter { it !in DULL }.toSet()

    /** The few notes that fit the [question] best, then a little of everything, so "what do you know about me" isn't all about music. */
    fun pick(all: List<Note>, question: String, most: Int = MOST): List<Note> {
        val asked = words(question)
        fun fit(n: Note) = (if (HINTS[n.kind]?.containsMatchIn(question) == true) 3 else 0) + 2 * words(n.text).count { w -> asked.any { it == w || it.length > 4 && w.startsWith(it.take(5)) } }
        val first = all.map { it to fit(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }.take(most - 3)
        val out = LinkedHashSet(first); val left = all.filterNot { it in out }.groupBy { it.kind }.values.map { ArrayDeque(it) }
        while (out.size < most && left.any { it.isNotEmpty() }) for (q in left) if (out.size < most) q.removeFirstOrNull()?.let { out += it }
        return out.sortedBy { it.kind }
    }

    /** What his diary adds about the days you asked about: the facts of the page that [had] doesn't say yet, why you said it was like that, and what you wrote yourself. */
    fun recall(pages: List<Page>, had: List<Note>, label: String, sees: (NoteKind) -> Boolean): List<Note> {
        val said = had.map { it.text.removePrefix("$label: ") }.toSet(); val one = pages.size == 1
        return pages.sortedBy { it.day }.flatMap { p -> val at = if (one) label else p.day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US))
            (if (one) p.facts.filter { it.text !in said }.take(7) else emptyList()).map { Note(it.kind, "$at: ${it.text}") } + listOfNotNull(p.why.takeIf { it.isNotBlank() }?.let { Note(NoteKind.Told, "$at: you said $it") }, p.words.takeIf { p.mine && it.isNotBlank() }?.let { Note(NoteKind.Told, "$at, you wrote: $it") }) }
            .filter { sees(it.kind) }.take(8)
    }

    /** The few of [notes] that are about the days you asked about, to show while he puts it into words. None when you named no day: then nobody knows yet which matter. */
    fun first(notes: List<Note>, labels: List<String>, most: Int = 3): List<Note> = if (labels.isEmpty()) emptyList() else notes.filter { n -> n.kind != NoteKind.Told && labels.any { n.text.contains(it, true) } }.groupBy { it.kind }.values.let { g ->
        (0 until most).flatMap { i -> g.mapNotNull { it.getOrNull(i) } }.take(most) }

    /** What goes in front of his answer: the notes, numbered so he can say which he used. */
    fun prompt(notes: List<Note>, coming: Boolean = false): String = if (notes.isEmpty()) "\nYou were given no notes about the user for this. Say you don't know yet, and that they can choose what you see in your settings."
        else "\nNotes from this phone about the user, numbered:\n" + notes.mapIndexed { i, n -> "${i + 1}. ${n.kind.label}: ${n.text.replace('\n', ' ').take(if (n.kind == NoteKind.Plans) 420 else 260)}" }.joinToString("\n") +
            "\nAnswer from the notes. Put the number of each note you used in square brackets, like [3]. Use the numbers as written and never work out new ones. If the notes don't say, say you don't know. Things that happen together don't prove that one causes the other." + if (coming) Lookup.COMING else ""

    private val CITE = Regex("\\s*[\\[(]\\s*(?:notes?\\s*)?(\\d{1,2}(?:\\s*(?:,|and|&)\\s*(?:notes?\\s*)?\\d{1,2})*)\\s*[])]", RegexOption.IGNORE_CASE)
    /** His answer without the marks, and the notes it rests on. When he points at nearly all of them he used none: that is how he says he doesn't know. */
    fun read(raw: String, given: List<Note>): Pair<String, List<Note>> {
        val used = CITE.findAll(raw).flatMap { m -> Regex("\\d+").findAll(m.groupValues[1]).map { it.value.toInt() } }.filter { it in 1..given.size }.distinct().map { given[it - 1] }.toList()
        val text = CITE.replace(raw, "").replace(Regex("\\s*\\[[\\d, ]*$"), "").replace(Regex(" +([.,!?])"), "$1")
        return text to if (used.size > 6 && used.size >= given.size * 2 / 3) emptyList() else used.take(5)
    }
}
