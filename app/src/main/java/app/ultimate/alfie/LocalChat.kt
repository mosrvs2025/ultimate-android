package app.ultimate.alfie

import android.content.Context

/** His brain: a language model that runs on this phone and nowhere else. Only in the editions that carry the runner. */
internal interface LocalChat {
    fun ready(context: Context): Boolean
    /** Loads it ahead of the question, and has it read its instructions and the talk so far, so the first word comes sooner. */
    fun wake(context: Context, history: Conversation? = null)
    /** What you meant, as one of the commands he knows; null when it was just talk. */
    suspend fun meant(context: Context, input: String): String?
    /** [grows] gets the answer so far, as it is made. */
    suspend fun answer(context: Context, input: String, history: Conversation, grows: (String) -> Unit = {}): String?
    /** The plan in a message, as [PlanTalk.ASK] has it written; null when it can't. */
    suspend fun plan(context: Context, message: String): String?
    /** A page of his diary from the [facts] of a day or a [week], not checked yet. */
    suspend fun page(context: Context, facts: List<Note>, week: Boolean = false): String?
    /** Lasting facts out of what you [said], as [Picks.ASK] has it, not checked yet. */
    suspend fun recall(context: Context, said: List<String>): String?
    /** The same, ready for a picture. */
    fun wakeEyes(context: Context)
    /** Answers a [question] about the [picture] in this file. */
    suspend fun look(context: Context, picture: String, question: String, history: Conversation, grows: (String) -> Unit = {}): String?
    /** The food in the [picture], as [app.ultimate.health.FoodSeen] asks for it, not checked yet. */
    suspend fun foods(context: Context, picture: String): String? = null
    /** The words in the [picture], or null when there are none. */
    suspend fun read(context: Context, picture: String): String?
    /** One question with its own instructions, [self], and no memory of a talk. At most [most] pieces of a word long. */
    suspend fun plain(context: Context, self: String, said: String, most: Int, turns: List<String> = emptyList(), grows: (String) -> Unit = {}): String? = null
    /** Tries him with made-up questions and times it. [step] hears which one is next. */
    suspend fun checkup(context: Context, step: (Int, Int) -> Unit = { _, _ -> }): List<app.ultimate.insights.AlfieCheck> = emptyList()
    /** What is installed and how it runs here, for the report. */
    fun setup(context: Context): List<Pair<String, String>> = emptyList()
    companion object {
        var forTests: LocalChat? = null
        val engine get() = forTests ?: own
        private val own by lazy {
            runCatching { Class.forName("app.ultimate.alfie.Brain").getConstructor().newInstance() as LocalChat }.getOrNull()
        }
    }
}
