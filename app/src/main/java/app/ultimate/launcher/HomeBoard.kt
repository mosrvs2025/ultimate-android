package app.ultimate.launcher

/** One thing on a Desktop page: an Android app widget, one of Ultimate's own cards, or a search bar. */
sealed interface BoardItem {
    val key: String
    /** A search bar: tap to search every app, or the mic to say it. */
    data object Search : BoardItem { override val key get() = "s" }
    data class Widget(val id: Int, val heightDp: Int) : BoardItem { override val key get() = "w$id" }
    data class Card(val card: HomeCard) : BoardItem { override val key get() = "c${card.name}" }
}

/**
 * The Today page of the Desktop home: widgets and cards in one list, in the order you put them. Pure, so the storage and every edit
 * is tested; [HomeWidgets] keeps it on the phone.
 */
object HomeBoard {
    const val MIN_H = 72
    const val MAX_H = 420

    /** "c:Devices,w:12:180" — cards by name, widgets by id and height. */
    fun encode(items: List<BoardItem>): String = items.joinToString(",") { i ->
        when (i) { is BoardItem.Widget -> "w:${i.id}:${i.heightDp}"; is BoardItem.Card -> "c:${i.card.name}"; BoardItem.Search -> "s" }
    }

    /** Back from [encode]; unreadable parts and repeats are dropped. */
    fun decode(s: String?): List<BoardItem> = s.orEmpty().split(',').mapNotNull { part ->
        val f = part.trim().split(':')
        when (f.firstOrNull()) {
            "w" -> f.getOrNull(1)?.toIntOrNull()?.let { id -> BoardItem.Widget(id, f.getOrNull(2)?.toIntOrNull()?.coerceIn(MIN_H, MAX_H) ?: 160) }
            "c" -> HomeCard.entries.firstOrNull { it.name == f.getOrNull(1) }?.let { BoardItem.Card(it) }
            "s" -> BoardItem.Search
            else -> null
        }
    }.distinctBy { it.key }

    /**
     * The first Today page, from what was already set up: the Devices card (where the mesh exists), the cards switched on for the
     * home screen, then the widgets that sat on top of the app grid.
     */
    fun initial(widgets: List<PlacedWidget>, cards: Set<HomeCard>, mesh: Boolean): List<BoardItem> {
        val c = buildList {
            if (mesh) add(HomeCard.Devices)
            HomeCard.entries.filter { it in cards && it != HomeCard.Devices }.forEach { add(it) }
            if (isEmpty()) add(HomeCard.Battery)
        }
        return c.map { BoardItem.Card(it) } + widgets.map { BoardItem.Widget(it.id, it.heightDp) }
    }

    fun add(items: List<BoardItem>, item: BoardItem): List<BoardItem> = items.filter { it.key != item.key } + item

    fun remove(items: List<BoardItem>, key: String): List<BoardItem> = items.filter { it.key != key }

    fun move(items: List<BoardItem>, key: String, by: Int): List<BoardItem> {
        val l = items.toMutableList(); val i = l.indexOfFirst { it.key == key }; val j = i + by
        if (i < 0 || j !in l.indices) return items
        l.add(j, l.removeAt(i)); return l
    }

    /** Whether a search bar can still go on this page (one per page). */
    fun canAddSearch(items: List<BoardItem>): Boolean = items.none { it is BoardItem.Search }

    fun resize(items: List<BoardItem>, widgetId: Int, by: Int): List<BoardItem> =
        items.map { if (it is BoardItem.Widget && it.id == widgetId) it.copy(heightDp = (it.heightDp + by).coerceIn(MIN_H, MAX_H)) else it }

    fun cards(items: List<BoardItem>): Set<HomeCard> = items.filterIsInstance<BoardItem.Card>().map { it.card }.toSet()

    /** Cards that can still be added: not already there, and Devices only where the mesh exists. */
    fun addableCards(items: List<BoardItem>, mesh: Boolean): List<HomeCard> =
        HomeCard.entries.filter { it !in cards(items) && (mesh || it != HomeCard.Devices) }
}
