package app.ultimate.home

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two places on the bottom bar beside Home: tools of the owner's choosing (You and Devices where available, unless they pick others). Library
 * and Activity are not there any more but are never far: Home's "See all", the jump panel, and the two icons on every tool's top bar.
 * The choice is plain text kept on the phone. Pure parts are tested.
 */
object BottomTabs {
    const val COUNT = 2
    /** Preferred defaults, in order: the first two this edition has. */
    val DEFAULTS = listOf(YouTarget.TOOL_ID, "mesh", "recorder", "player", "clips", "files", "terminal", "photos")

    /** What to show: the saved choice where those tools exist, filled up from the defaults (no repeats, never Home's own). */
    fun resolve(saved: String?, available: List<String>): List<String> {
        val chosen = saved.orEmpty().split(',').map { it.trim() }.filter { it in available }.distinct()
        val fill = (DEFAULTS.filter { it in available } + available).filter { it !in chosen }
        return (chosen + fill).distinct().take(COUNT)
    }

    /** [slot] set to [tool]; if [tool] was already in the other slot the two swap. */
    fun choose(current: List<String>, slot: Int, tool: String): List<String> {
        if (slot !in current.indices) return current
        val other = current.indexOf(tool)
        return current.toMutableList().also { if (other >= 0) it[other] = it[slot]; it[slot] = tool }
    }

    fun encode(tabs: List<String>) = tabs.joinToString(",")
}

/** The owner's bottom bar choice, kept on the phone and watched by the bar. */
class BottomTabsStore(context: Context, available: List<String>) {
    private val prefs = context.getSharedPreferences("shell", Context.MODE_PRIVATE)
    private val ids = available
    private val _tabs = MutableStateFlow(BottomTabs.resolve(prefs.getString("tabs", null), ids))
    val tabs: StateFlow<List<String>> = _tabs.asStateFlow()

    fun choose(slot: Int, tool: String) {
        _tabs.value = BottomTabs.choose(_tabs.value, slot, tool)
        prefs.edit().putString("tabs", BottomTabs.encode(_tabs.value)).apply()
    }
}
