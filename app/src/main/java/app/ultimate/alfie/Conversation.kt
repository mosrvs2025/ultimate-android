package app.ultimate.alfie

/** [knows] is whether he may use what the phone knows about you here. Not when the words leave the phone, as on his page in a browser. */
internal class Conversation(val knows: Boolean = true) {
    /** What his last answer rests on. */
    var used: List<Note> = emptyList()
    private val turns = ArrayDeque<Pair<String,String>>()
    private var last = 0L
    private fun clean(s: String) = s.replace('<','‹').replace('>','›').trim()
    /** What was said lately, you first, then him, and so on. Gone after five quiet minutes. */
    fun before(now: Long): List<String> { if (now - last !in 0L..300000L) turns.clear(); return turns.flatMap { listOf(it.first, it.second) } }
    fun said(input: String) = clean(input).take(800)
    fun record(input: String, answer: String, now: Long) {
        if (turns.size >= 8) turns.removeFirst()
        turns.addLast(clean(input).take(300) to clean(answer).take(400))
        last = now
    }
    fun clear() { turns.clear(); used = emptyList() }

    companion object {
        private val live = Regex("""\b(weather|forecast|current price|stock price|live score|latest news|breaking news|who won|scores? (today|tonight|last night)|is .+ open (now|today))\b""", RegexOption.IGNORE_CASE)
        fun needsLiveSource(s: String) = live.containsMatchIn(s) &&
            !s.startsWith("imagine ",true) && !s.startsWith("write ",true)
        fun direct(s: String) = s.trim().startsWith("chat about ",true) || opens(s)
        /** Just the wish to talk, about nothing yet. */
        fun opens(s: String) = s.trim().trimEnd('.','!','?').let { it.equals("chat with alfie",true) || it.equals("chat with ${app.ultimate.orb.Called.now}",true) || it.equals("let's talk",true) || it.equals("let's chat",true) }
        fun starter(s: String): String? {
            val text = s.lowercase().replace("’","'").trim().trimEnd('.','!','?')
            return when {
                text in listOf("i'm bored","im bored","i am bored","surprise me") ->
                    "Tiny challenge. Pick the most boring object in sight. What secret job would it have after midnight?"
                text in listOf("tell me a joke","make me laugh") ->
                    "My phone asked for some space. I deleted three screenshots and now it wants to travel."
                text in listOf("are you alive","are you conscious") ->
                    "I don't have evidence that I experience anything. What would convince you that something made of silicon could feel?"
                text in listOf("i had a rough day","today sucked","bad day") ->
                    "That sounds rough. Want to unload for a minute, or would a distraction help?"
                else -> null
            }
        }
    }
}
