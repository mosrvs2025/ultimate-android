package app.ultimate.ask

import org.json.JSONObject

/** The example phrases [AskModel] learns from, one list per kind. */
object AskPhrases {
    fun read(json: String): Map<AskKind, List<String>> {
        val o = JSONObject(json)
        return AskKind.entries.associateWith { k -> o.optJSONArray(k.name)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty() }
    }
}
