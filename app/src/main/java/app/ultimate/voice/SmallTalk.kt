package app.ultimate.voice

/** The few things people say to a helper rather than ask of it. Whole sentences only, so it never takes a request for chatter. Pure. */
object SmallTalk {
    private const val CAN = "I can play music, find the way, set reminders and timers, run the dash cam, and look things up on this phone. Try:"
    private val ALL = listOf(
        Regex("(can|do|did) you (hear|understand) (me|what i m saying|what i said|what i am saying)( now)?") to ("Yes, I can hear you" to CAN),
        Regex("(who are you|what are you|what s your name|what is your name)") to ("I'm Alfie. I live on this phone" to CAN),
        Regex("(what can you do|what do you do|what can i (say|ask)|what can i ask you|help)") to ("Here's what I can do" to CAN),
        Regex("(hi|hey|hello|yo|good morning|good evening|good afternoon|what s up|hi there|hey there)") to ("Hey! What do you need?" to CAN),
        Regex("(thanks|thank you|thank you so much|nice|good job|well done|good boy|you re cool|you re awesome|i love you)") to ("Any time" to ""),
        Regex("(how are you|how are you doing|how s it going)") to ("I'm good, thanks for asking. What do you need?" to CAN),
    )

    /** What to say back, and more to say under it; null when it isn't small talk. */
    fun answer(text: String): Pair<String, String>? {
        val t = text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("^(so|ok|okay|um|well) "), "").replace(Regex("(?<=.) (alfie|buddy|dude|man)$"), "").replace(Regex("^(hey |hi )?alfie (?=.)"), "").let { if (it == "alfie") "hey" else it }
        return ALL.firstOrNull { it.first.matches(t) }?.second
    }
}
