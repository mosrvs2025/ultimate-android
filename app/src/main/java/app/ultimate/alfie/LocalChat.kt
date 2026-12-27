package app.ultimate.alfie

import android.content.Context

/** His brain: a language model that runs on this phone and nowhere else. Only in the editions that carry the runner. */
internal interface LocalChat {
    fun ready(context: Context): Boolean
    /** Loads it ahead of the question, so the first answer comes sooner. */
    fun wake(context: Context)
    /** What you meant, as one of the commands he knows; null when it was just talk. */
    suspend fun meant(context: Context, input: String): String?
    /** [grows] gets the answer so far, as it is made. */
    suspend fun answer(context: Context, input: String, history: Conversation, grows: (String) -> Unit = {}): String?
    companion object {
        val engine by lazy {
            runCatching { Class.forName("app.ultimate.alfie.Brain").getConstructor().newInstance() as LocalChat }.getOrNull()
        }
    }
}
