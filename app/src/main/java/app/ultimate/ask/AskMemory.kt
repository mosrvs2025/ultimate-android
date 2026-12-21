package app.ultimate.ask

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What you taught it: when you say a question meant something else, its shape (no names, topics or times; see [AskQuery.shape]) and the
 * right kind are kept in a private file, and [AskModel] learns again with it. Nothing is sent anywhere.
 */
class AskMemory private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("ask", Context.MODE_PRIVATE)
    private val phrases by lazy { AskPhrases.read(context.assets.open("ask_phrases.json").use { it.readBytes().decodeToString() }) }
    @Volatile private var parser: AskParser? = null

    /** Ready to read questions; learning takes a moment the first time, so call it off the main thread. */
    @Synchronized fun parser(): AskParser = parser ?: AskParser(AskModel.train(phrases, learned())).also { parser = it }

    @Synchronized fun teach(kind: AskKind, shape: List<String>) {
        if (shape.isEmpty()) return
        // The newest word on the same question wins.
        val all = (learned().filterNot { it.second == shape } + (kind to shape)).takeLast(KEEP)
        prefs.edit().putString("learned", JSONArray(all.map { (k, s) -> JSONObject().put("kind", k.name).put("shape", JSONArray(s)) }).toString()).apply()
        parser = AskParser(AskModel.train(phrases, all))
    }

    fun learned(): List<Pair<AskKind, List<String>>> = runCatching {
        val a = JSONArray(prefs.getString("learned", "[]"))
        List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
            val k = AskKind.entries.firstOrNull { it.name == o.getString("kind") } ?: return@mapNotNull null
            k to o.getJSONArray("shape").let { s -> List(s.length()) { s.getString(it) } }
        }
    }.getOrDefault(emptyList())

    @Synchronized fun forget() { prefs.edit().remove("learned").apply(); parser = null }

    companion object {
        private const val KEEP = 200
        @Volatile private var one: AskMemory? = null
        fun of(c: Context): AskMemory = one ?: synchronized(this) { one ?: AskMemory(c.applicationContext).also { one = it } }
    }
}
