package app.ultimate.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * When home has more to show than fits, things get smaller one after another, until the favourites fit above the dock again. A step at a time
 * and in a fixed order, so it is always the same thing that gives way first. What was folded by itself opens again on a tap, and then the next
 * thing gives way instead.
 */
internal object RoomMath {
    const val SCENE = 1; const val MUSIC = 2; const val CARDS = 3; const val ICONS = 4
    /** The height the favourites ask for: two whole rows (or the one there is), or a row of icons. In dp. */
    fun need(count: Int, rowed: Boolean, row: Float, icon: Float, level: Int): Float = when {
        count == 0 -> 1f
        rowed && level < ICONS -> row * minOf(count, 2)
        else -> icon
    }
    fun next(level: Int, room: Float, need: Float): Int = if (room + 0.5f < need && level < ICONS) level + 1 else level
}

/** How far home is folded now, remembered for each set of things on it, so coming home doesn't fold it all over again. */
internal class HomeRoom {
    private var known: Any? = null
    private var things = 0
    private val levels = object : LinkedHashMap<Any, Int>() { override fun removeEldestEntry(e: MutableMap.MutableEntry<Any, Int>?) = size > 24 }
    var level by mutableIntStateOf(0); private set
    var music by mutableStateOf(false)
    /** Opened or folded by you; null leaves it to the room there is. */
    var sceneOpen by mutableStateOf<Boolean?>(null)
    var musicOpen by mutableStateOf<Boolean?>(null)

    /** [key] is what is on home, [count] how much of it. With more on it, it stays as folded as it was; with less, it opens up again. */
    fun shows(key: Any, count: Int) {
        if (key == known) return
        level = levels[key] ?: if (count >= things && known != null) level else 0
        known = key; things = count
    }
    fun settled(room: Float, need: Float) { val n = RoomMath.next(level, room, need); if (n != level) { level = n; known?.let { levels[it] = n } } }

    val sceneFolded get() = !(sceneOpen ?: (level < RoomMath.SCENE))
    val musicSmall get() = !(musicOpen ?: (level < RoomMath.MUSIC))
}

/** Null where nothing has to give way, such as a preview. */
internal val LocalHomeRoom = staticCompositionLocalOf<HomeRoom?> { null }
