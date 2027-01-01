package app.ultimate.speech

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONTokener

/** A recognizer of our own that an edition may bring, used for recordings instead of the phone's. */
object Ears {
    interface Engine {
        /** Whether it can write down [language] right now: it has its download, and the phone can run it. */
        fun ready(c: Context, language: String): Boolean
        /** Loads it, or null if it won't. Close it when done. */
        fun open(c: Context, language: String): Open?
    }
    interface Open : AutoCloseable {
        /** 16 kHz mono in, the words out; empty when there are none. */
        fun text(pcm: ShortArray): String
    }
    @Volatile var engine: Engine? = null

    /** The recognizer hands back arrays of timed words, one array after another. */
    fun join(json: String): String { val out = StringBuilder(); val t = JSONTokener(json)
        try { while (t.nextClean().also { if (it.code != 0) t.back() }.code != 0) { val a = t.nextValue() as? JSONArray ?: break
                for (i in 0 until a.length()) { val w = a.getJSONObject(i).optString("text").trim(); if (w.isNotEmpty()) { if (out.isNotEmpty()) out.append(' '); out.append(w) } } } } catch (_: JSONException) { }
        return out.toString() }
}
