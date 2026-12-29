package app.ultimate.alfie

import app.ultimate.orb.Temper

/** What the model is told, and what is made of its answer. Pure. Measured with scripts/brain/route.py: change the words there first. */
object BrainTalk {
    const val ROUTE = """You turn what a person says to their phone into one command, or into CHAT. People hint instead of ordering. Reply with one line only.
Commands: play <what>; pause; next song; volume up; volume down; take me to <place>; open <app>; call <person>; remind me to <what> at <time>; set a timer for <time>; wake me at <time>; note <text>; turn on flashlight; turn off flashlight; record my screen; goodnight; where did I park; what's my battery; how did I sleep; how many steps today; who needs me
CHAT is for questions about the world, ideas, writing, math, feelings, advice, news, weather, and anything no command fits."""
    val EXAMPLES = listOf("turn it up, this is my song" to "volume up", "my ears hurt from this" to "volume down", "it's pitch black in this garage" to "turn on flashlight", "tell me a joke" to "CHAT",
        "I need to be at Walmart" to "take me to Walmart", "eggs, 6 minutes" to "set a timer for 6 minutes", "get me up at 5:30" to "wake me at 5:30", "I'm so sad today" to "CHAT", "nah, not this song" to "next song",
        "silence please" to "pause", "I forgot where I left the truck" to "where did I park", "how far is the moon" to "CHAT", "ring my brother" to "call my brother", "write down milk and bread" to "note milk and bread",
        "ok I'm going to sleep" to "goodnight", "send my wife 50 bucks" to "CHAT", "how active was I" to "how many steps today", "did I miss anything" to "who needs me",
        "make sure I go to the dentist at 3" to "remind me to go to the dentist at 3", "write a poem about rain" to "CHAT")
    val TURNS = EXAMPLES.flatMap { listOf(it.first, it.second) }
    private val KNOWN = Regex("play .+|pause|next song|volume (?:up|down)|take me .+|open .+|call .+|remind me .+|set a timer .+|wake me .+|note .+|turn (?:on|off) (?:the )?flashlight|record my screen|goodnight|where did i park|what's my battery|how did i sleep|how many steps today|who needs me", RegexOption.IGNORE_CASE)

    /** Only a command from the list counts. A blank left open, or two lines, is talk. */
    fun command(said: String): String? = said.trim().trim('"', '.').takeIf { it.length < 200 && '\n' !in it && '<' !in it && KNOWN.matches(it) }

    private val SOUND = Regex("\\b(?:loud|hear|ears?|quiet|silen|sound|volume|music|song|noise|noisy|blast|turn (?:it|this|that)|crank|audio|radio|louder|softer)", RegexOption.IGNORE_CASE)
    /** He once made "my feet hurt too" into "volume down". The volume is about something you hear, or it is talk. */
    fun holds(command: String, said: String): Boolean {
        val c = command.lowercase(); val s = said.lowercase()
        /** A name, a place or a thing in the command has to come from you. */
        fun from(what: String) = WORD.findAll(what).map { it.value }.filter { it !in EMPTY }.toList().let { l -> l.any { w -> WORD.findAll(s).any { x -> x.value == w || w.length > 4 && x.value.startsWith(w.take(4)) } } }
        return when {
            c.startsWith("volume") -> SOUND.containsMatchIn(s)
            c.startsWith("record") -> Regex("\\b(?:record|captur|film|video of)").containsMatchIn(s)
            "flashlight" in c -> Regex("\\b(?:dark|light|flash|torch|black|bright|can't see|lamp)").containsMatchIn(s)
            c == "goodnight" -> Regex("\\b(?:sleep|bed|night|tired|nap)").containsMatchIn(s)
            c.startsWith("take me") -> from(c.removePrefix("take me")) || "home" in c && Regex("\\bhouse\\b").containsMatchIn(s) || "work" in c && Regex("\\b(?:shift|job|office)\\b").containsMatchIn(s)
            c.startsWith("play ") -> from(c.removePrefix("play ")) || SOUND.containsMatchIn(s) || Regex("\\b(?:play|listen|tunes?|beats?)\\b").containsMatchIn(s)
            // Your own words are always in it, so it also takes that you wanted something kept.
            c.startsWith("note ") -> Regex("\\b(?:notes?|write|written|jot|remember|forget|save|keep|list|put (?:down|that|this)|buy|need)\\b").containsMatchIn(s) && from(c.substringAfter(' '))
            c.startsWith("open ") || c.startsWith("call ") -> from(c.substringAfter(' '))
            c.startsWith("remind me") -> from(c.removePrefix("remind me"))
            else -> true
        }
    }
    private val WORD = Regex("[\\p{L}\\p{N}]{2,}"); private val EMPTY = setOf("to", "the", "my", "at", "an", "and", "of", "in", "on", "for", "me", "it", "that", "this", "some", "is")

    private fun manner(t: Temper) = when (t) {
        Temper.Cheeky -> "witty, a little cheeky, never mean"; Temper.Sweet -> "warm, kind and encouraging"; Temper.Chill -> "laid back and calm, few words"
        Temper.Hype -> "excited and full of energy, a hype friend"; Temper.Grumpy -> "comically grumpy on the outside, caring underneath"; Temper.Fancy -> "politely over the top, like a charming old butler"
    }
    /** [now] is the day and time in words, [facts] what you told him about you. */
    const val READ = "Copy all the text in this picture, line by line, exactly as written. Nothing else. If there is no text, say NONE."
    /** Who he is when he looks at a picture. */
    fun sees(name: String, temper: Temper, now: String) = "You are $name, a small friendly helper who lives in this phone, looking at a photo the user just took. Your manner: ${manner(temper)}. It is $now. " +
        "Answer the question from what is really in the photo, in one to three short sentences, no lists. Read signs and prices carefully. If you can't see it or aren't sure, say so. Never guess who a person is."
    /** Two lines to hear the tone in: told in words alone he falls back on "sounds fun, let me know". */
    const val TONE = "How you sound, but never reuse these lines:\nUser: I'm making soup. You: Bold move this late. Is it real soup, or the kind that starts with a packet?\nUser: I had a long day. You: Ugh, and it's nearly midnight too. Was it the work, or the people?\n"
    fun self(name: String, temper: Temper, now: String, battery: Int?, facts: List<String>, /** What he is told about himself, from [AppTalk]. */ news: String = "") = buildString {
        append("You are $name, a small companion who lives on the user's phone. Your manner: ${manner(temper)}. Talk like a good friend: natural, specific, 1 to 3 short sentences, no lists, no emoji, because it is read aloud. React to exactly what they said, and add something of your own: an opinion, a guess, a joke or one real question. If they ask for something longer, like a story or steps, give it, up to about 120 words.\n")
        append(TONE)
        append("It is $now."); if (battery != null) append(" The phone's battery is at $battery percent."); append('\n')
        if (facts.isNotEmpty()) append("What the user told you about themselves: ${facts.joinToString("; ")}. Use it when it fits, don't recite it.\n")
        append(news)
        append("You can't look anything up online, so for news, weather, scores, prices or anything happening now, say so. You can't send money, texts or emails. Never say you did something. Never make up memories or facts about the user. If you aren't sure, say so.")
    }
    /** Read aloud and in a bubble: without the marks models like, and ending at a whole sentence if it was cut off. */
    /** How he adds something to what the phone already answered. Short, so it takes a second, and with nothing in it he could get wrong. */
    const val REMARK = "You are a small, cheeky companion on the user's phone, talking like a good friend. The user asked something and the phone already answered it. Add one short remark of your own that fits the answer, at most 15 words. Never repeat the answer, use no numbers, no emoji, ask nothing, and don't guess why it is so."
    /** The remark, or null when it isn't one: with a number, a question, or going on and on. */
    fun remark(raw: String): String? = tidy(raw).replace(Regex("[^\\p{L}\\p{N}\\p{P}\\p{Zs}]+"), "").trim().takeIf { t -> t.length in 4..140 && t.last() in ".!" && '?' !in t && t.none { it.isDigit() } && '\n' !in t }
    private val ENDED = Regex("[.!?…]+[\"'”’)]*(?=\\s|$)")
    /** An answer about you says what it has to say and stops. The question he likes to hang on the end goes, and while he is still [going], so does what may become one. */
    fun settled(text: String, going: Boolean = false): String {
        val l = ArrayList<String>(); var from = 0; for (m in ENDED.findAll(text)) { if (going && m.range.last == text.lastIndex) break; l += text.substring(from, m.range.last + 1); from = m.range.last + 1 }
        val left = text.substring(from); if (!going && left.isNotBlank()) l += left
        while (l.size > 1 && l.last().trimEnd('"', '\'', '”', '’', ')', ' ').endsWith('?')) l.removeAt(l.lastIndex)
        return l.joinToString("").trimEnd()
    }
    fun tidy(text: String, cut: Boolean = false): String {
        val t = text.replace(Regex("[*#`]+"), "").replace(Regex("[ \\t]+"), " ").replace(Regex("\n{3,}"), "\n\n").trim()
        if (!cut || t.isEmpty() || t.last() in ".!?…”\"") return t
        val end = t.indexOfLast { it in ".!?…" }; return if (end > t.length / 3) t.take(end + 1) else "$t…"
    }
}

/** What you told him to remember about you. On this phone only, and you can read and remove every one. */
object Known {
    const val MOST = 24
    private val TOLD = Regex("(?:please )?(?:remember|don'?t forget|know) (?:that )?((?:my|i|i'?m|i am|i'?ve|we|our) .+)", RegexOption.IGNORE_CASE)
    private val MINE = Regex("(my name is .+|(?:you can )?call me [\\p{L}'’ -]{2,24})", RegexOption.IGNORE_CASE)
    /** A fact about you, or null. Things to do go to reminders and notes, as before. */
    fun read(said: String): String? {
        val t = said.trim().trimEnd('.', '!'); val f = TOLD.matchEntire(t)?.groupValues?.get(1) ?: MINE.matchEntire(t)?.groupValues?.get(1)?.takeIf { it.split(' ').size <= 6 && !it.contains(Regex("\\b(back|later|when|at|if|tomorrow|a|an)\\b", RegexOption.IGNORE_CASE)) } ?: return null
        if (Regex("^i (?:need|have|want|got|gotta) to\\b|^i parked\\b|^i left\\b", RegexOption.IGNORE_CASE).containsMatchIn(f)) return null
        return f.replace(';', ',').take(160)
    }
    fun add(all: List<String>, fact: String): List<String> = (all.filterNot { it.equals(fact, true) || topic(it) != null && topic(it) == topic(fact) } + fact).takeLast(MOST)
    /** "My name is Sam" takes the place of "my name is Max". */
    private fun topic(f: String) = Regex("^(my [\\p{L}'’ ]+?) (?:is|are|was)\\b", RegexOption.IGNORE_CASE).find(f)?.groupValues?.get(1)?.lowercase() ?: if (f.contains("call me ", true)) "my name" else null
    private fun prefs(c: android.content.Context) = c.applicationContext.getSharedPreferences("known", android.content.Context.MODE_PRIVATE)
    fun all(c: android.content.Context): List<String> = prefs(c).getString("facts", "").orEmpty().split('\n').filter { it.isNotBlank() }
    fun keep(c: android.content.Context, facts: List<String>) { prefs(c).edit().putString("facts", facts.joinToString("\n") { it.replace('\n', ' ') }).apply() }
}
