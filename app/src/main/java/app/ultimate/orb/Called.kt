package app.ultimate.orb

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** What you call him. Alfie until you say otherwise. */
object Called {
    const val FIRST = "Alfie"; const val MOST = 14
    val flow = MutableStateFlow(FIRST)
    val now: String get() = flow.value
    val own: Boolean get() = now != FIRST
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("orb", Context.MODE_PRIVATE)
    /** Once, as the app starts: words made without a context use it too. */
    fun load(c: Context) { flow.value = tidy(prefs(c).getString("called", null).orEmpty()) }
    fun set(c: Context, name: String) { flow.value = tidy(name); prefs(c).edit().putString("called", now.takeIf { own }).apply() }
    /** Letters, numbers and a few marks, on one line; nothing left is the first name again. Cut at a whole letter, not in the middle of one. */
    fun tidy(name: String): String {
        val t = name.filter { it.isLetterOrDigit() || it in " '’-." || Character.getType(it) == Character.NON_SPACING_MARK.toInt() || Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt() }.replace(Regex("\\s+"), " ").trim()
        return t.take(MOST).trim().takeIf { s -> s.any { it.isLetterOrDigit() } } ?: FIRST
    }
}
