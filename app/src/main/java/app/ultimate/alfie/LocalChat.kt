package app.ultimate.alfie

import android.content.Context

internal interface LocalChat {
    suspend fun answer(context: Context, input: String, history: Conversation): String?
    companion object {
        val engine by lazy {
            runCatching { Class.forName("app.ultimate.alfie.Gemma").getConstructor().newInstance() as LocalChat }.getOrNull()
        }
    }
}
