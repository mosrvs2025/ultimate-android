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
    fun need(count: Int, rowed: Boolean, row: Float, icon: Float, level: Int, car: Boolean = false): Float = when {
        count == 0 -> 1f
        // In the car, names only when all of them fit. Otherwise every one as a big icon is easier to hit than two names.
        car && rowed && level < ICONS -> row * count
        rowed && level < ICONS -> row * minOf(count, 2)
        else -> icon
    }
    /** The empty room you left above the favourites when you moved them. It gives way before they do: [content] dp of them in [room] dp. */
    fun gap(set: Float, room: Float, content: Float): Float = set.coerceAtMost((room - content).coerceAtLeast(0f))

    /** The biggest icon, up to [most], at which all [count] fit in [width] by [room] dp, and how many go in a row. */
    fun icons(count: Int, width: Float, room: Float, most: Float): Pair<Float, Int> = (1..3).map { rows ->
        val per = (count + rows - 1) / rows.coerceAtLeast(1)
        minOf((width - SPACE * (per - 1)) / per.coerceAtLeast(1) - AROUND, (room - SPACE * (rows - 1)) / rows - AROUND, most) to per.coerceAtLeast(1)
    }.maxByOrNull { it.first }!!.let { (size, per) -> size.coerceAtLeast(24f) to per }
    /** Between two icons, and around one: what makes a finger's room of it. */
    const val SPACE = 8f; const val AROUND = 12f

    /** The least height the dial beside the favourites needs. */
    const val DIAL = 170f
    /** [side]: there is a dial beside the favourites. The cards make room for it too, but the favourites never turn into icons for it. */
    fun next(level: Int, room: Float, need: Float, side: Boolean = false): Int = if (room + 0.5f < need && level < ICONS || side && room < DIAL && level < CARDS) level + 1 else level
}

/** How far home is folded now, remembered for each set of things on it, so coming home doesn't fold it all over again. */
internal class HomeRoom {
    private var known: Any? = null
    private var things = 0
    private var high = 0f
    private val levels = object : LinkedHashMap<Any, Int>() { override fun removeEldestEntry(e: MutableMap.MutableEntry<Any, Int>?) = size > 24 }
    var level by mutableIntStateOf(0); private set
    var music by mutableStateOf(false)
    /** Opened or folded by you; null leaves it to the room there is. */
    var sceneOpen by mutableStateOf<Boolean?>(null)
    var musicOpen by mutableStateOf<Boolean?>(null)

    /**
     * [key] is what is on home, [count] how much of it. With more on it, it stays as folded as it was; with less, or on a screen of another
     * [height] (turned, folded), it opens up again.
     */
    fun shows(key: Any, count: Int, height: Float = 0f) {
        if (key == known) return
        known?.let { levels[it] = level }
        level = levels[key] ?: if (count >= things && known != null && height == high) level else 0
        known = key; things = count; high = height
    }
    /**
     * [names] is what the favourites ask for by name. Once they are icons and there is room for the names again, whatever took it is gone, so
     * everything opens and folds only as far as it really must. That can't go round in circles: icons give nothing else on home more room, so
     * with this much of it the names are never folded in the first place.
     */
    fun settled(room: Float, need: Float, names: Float = Float.MAX_VALUE, side: Boolean = false) { val n = if (level >= RoomMath.ICONS && room >= names + 4f) 0 else RoomMath.next(level, room, need, side); if (n != level) { level = n; known?.let { levels[it] = n } } }

    val sceneFolded get() = !(sceneOpen ?: (level < RoomMath.SCENE))
    val musicSmall get() = !(musicOpen ?: (level < RoomMath.MUSIC))
}

/** Null where nothing has to give way, such as a preview. */
internal val LocalHomeRoom = staticCompositionLocalOf<HomeRoom?> { null }
