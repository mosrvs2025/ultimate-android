package app.ultimate.insights

import android.content.Context

/** What the watch last said about its own battery, for the report. */
object WatchDrain {
    private fun prefs(c: Context) = c.getSharedPreferences("watch_drain", Context.MODE_PRIVATE)
    fun keep(c: Context, words: String, now: Long) = prefs(c).edit().putString("words", words.take(500)).putLong("at", now).apply()
    /** Null when it never said, or not in the last three days. */
    fun words(c: Context, now: Long): String? { val p = prefs(c); val old = now - p.getLong("at", 0); return p.getString("words", null)?.takeIf { old in 0 until 72 * 3_600_000L }?.let { it + if (old < 3_600_000L) "" else " (told ${old / 3_600_000L} h ago)" } }
}
