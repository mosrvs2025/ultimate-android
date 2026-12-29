package app.ultimate.ai

import android.content.Context

/** When each model last worked, so the Models page can say which one just takes up space. Only a time, only on this phone. */
object ModelUse {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("model-use", Context.MODE_PRIVATE)
    fun mark(c: Context, id: String, now: Long = System.currentTimeMillis()) { if (now - last(c, id) > 60_000) prefs(c).edit().putLong(id, now).apply() }
    /** 0 when it never worked since this began counting (3.96). */
    fun last(c: Context, id: String) = prefs(c).getLong(id, 0)
    fun forget(c: Context, id: String) = prefs(c).edit().remove(id).apply()
}
