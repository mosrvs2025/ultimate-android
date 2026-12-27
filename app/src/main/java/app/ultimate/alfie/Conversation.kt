package app.ultimate.alfie

internal class Conversation {
    private val turns = ArrayDeque<Pair<String,String>>()
    private var last = 0L
    private fun clean(s: String) = s.replace('<','‹').replace('>','›').trim()
    fun prompt(input: String, now: Long): String {
        if (now-last !in 0L..300000L) turns.clear()
        val context = turns.joinToString("\n") { (q,a) -> "User: $q\n${app.ultimate.orb.Called.now}: $a" }.takeLast(650)
        return """You're ${app.ultimate.orb.Called.now}, a warm, curious, playful pocket companion. Talk naturally in the user's language.
Answer in 1-3 short sentences. Be specific. Occasionally ask one interesting question.
You're in conversation only. No tools, senses, device data or live facts. Never claim to have taken an action.
Admit uncertainty. Distinguish speculation from facts. Never invent memories.
$context
User: ${clean(input).take(800)}
${app.ultimate.orb.Called.now}:"""
    }
    fun record(input: String, answer: String, now: Long) {
        if (turns.size >= 4) turns.removeFirst()
        turns.addLast(clean(input).take(200) to clean(answer).take(260))
        last = now
    }
    fun clear() = turns.clear()

    companion object {
        private val live = Regex("""\b(weather|forecast|current price|stock price|live score|latest news|breaking news|who won|scores? (today|tonight|last night)|is .+ open (now|today))\b""", RegexOption.IGNORE_CASE)
        fun needsLiveSource(s: String) = live.containsMatchIn(s) &&
            !s.startsWith("imagine ",true) && !s.startsWith("write ",true)
        fun direct(s: String) = s.trim().startsWith("chat about ",true) ||
            s.trim().equals("chat with alfie",true) || s.trim().equals("forget our chat",true)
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
