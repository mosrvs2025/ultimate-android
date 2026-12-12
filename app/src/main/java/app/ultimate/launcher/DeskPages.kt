package app.ultimate.launcher

/**
 * The Desktop's pages after Today, the way phone launchers lay them out: each page can carry widgets, cards and a search bar at the top,
 * and the apps flow through whatever room is left, page after page. You can add empty pages, remove one, and choose which page Home
 * opens on. Pure, so the storage and every edit is tested; [HomeWidgets] keeps it on the phone.
 *
 * Page numbers count Today as 0: [pages]`[0]` is what sits on top of page 1, the first page of apps.
 */
data class Desk(val pages: List<List<BoardItem>> = emptyList(), val home: Int = AUTO) {
    companion object { const val AUTO = -1 }
}

object DeskPages {
    /** "h:2|c:Battery,w:12:180||s" — the home page, then each app page's board ("" for a page with only apps). */
    fun encode(d: Desk): String = (listOf("h:${d.home}") + d.pages.map { HomeBoard.encode(it) }).joinToString("|")

    /** Back from [encode]; anything unreadable gives an empty desk rather than an error. */
    fun decode(s: String?): Desk {
        if (s.isNullOrBlank()) return Desk()
        val parts = s.split('|')
        val home = parts.first().takeIf { it.startsWith("h:") }?.removePrefix("h:")?.toIntOrNull() ?: Desk.AUTO
        val pages = parts.drop(if (parts.first().startsWith("h:")) 1 else 0).map { HomeBoard.decode(it) }
        return Desk(pages, home.coerceAtLeast(Desk.AUTO))
    }

    /** The board of page [page] (1 or more; Today's is kept apart). */
    fun boardOf(d: Desk, page: Int): List<BoardItem> = d.pages.getOrNull(page - 1).orEmpty()

    /** [d] with page [page]'s board changed by [f], adding empty pages up to it if it did not exist yet. */
    fun edit(d: Desk, page: Int, f: (List<BoardItem>) -> List<BoardItem>): Desk {
        if (page < 1) return d
        val l = d.pages.toMutableList()
        while (l.size < page) l.add(emptyList())
        l[page - 1] = f(l[page - 1])
        return d.copy(pages = l)
    }

    /** A new empty page after the last one there is ([shown] app pages are on screen now). Returns the desk and the new page's number. */
    fun addPage(d: Desk, shown: Int): Pair<Desk, Int> {
        val l = d.pages.toMutableList()
        while (l.size < shown) l.add(emptyList())
        l.add(emptyList())
        return d.copy(pages = l) to l.size
    }

    /**
     * Takes page [page] away with what sits on it. The apps it showed move on to the pages left (they are never removed). Home moves
     * with its page, or goes back to automatic if it was the one removed.
     */
    fun removePage(d: Desk, page: Int): Desk {
        if (page < 1) return d
        val l = d.pages.toMutableList()
        if (page - 1 in l.indices) l.removeAt(page - 1)
        val home = when { d.home == page -> Desk.AUTO; d.home > page -> d.home - 1; else -> d.home }
        return Desk(l.dropLastWhile { it.isEmpty() }, home)
    }

    /** The widgets placed anywhere on the desk's app pages. */
    fun widgetIds(d: Desk): Set<Int> = d.pages.flatten().filterIsInstance<BoardItem.Widget>().map { it.id }.toSet()

    /** Takes a widget off whichever page has it. */
    fun dropWidget(d: Desk, id: Int): Desk = d.copy(pages = d.pages.map { b -> b.filterNot { it is BoardItem.Widget && it.id == id } })

    fun resizeWidget(d: Desk, id: Int, by: Int): Desk = d.copy(pages = d.pages.map { HomeBoard.resize(it, id, by) })

    /** Every card on the app pages, so they are kept up to date like Today's. */
    fun cards(d: Desk): Set<HomeCard> = d.pages.flatMap { HomeBoard.cards(it) }.toSet()

    /** The page Home opens: the one you chose if it still exists, else Today when something is on it, else the first page of apps. */
    fun homePage(d: Desk, todayEmpty: Boolean, count: Int): Int = when {
        d.home in 0 until count -> d.home
        todayEmpty -> 1.coerceAtMost(count - 1)
        else -> 0
    }

    /**
     * How the apps fall across the pages: page i has [rows] rows of [cols] icons less the rows its board takes ([boardRows]`[i]`), and
     * there are as many pages as the apps need, and never fewer than the pages you made ([made]). Each range is the apps on that page.
     */
    fun flow(apps: Int, cols: Int, rows: Int, boardRows: List<Int>, made: Int): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var at = 0
        var i = 0
        while ((at < apps || i < made || i == 0) && i < 200) {
            val room = (rows - boardRows.getOrElse(i) { 0 }).coerceAtLeast(0) * cols
            val end = (at + room).coerceAtMost(apps)
            out.add(at until end)
            at = end; i++
        }
        return out
    }

    /** A first guess at how tall a board is, before it is drawn: widgets as tall as they are set, a search bar, cards about a row and a half. */
    fun guessHeight(items: List<BoardItem>): Float = items.sumOf { i ->
        when (i) { is BoardItem.Widget -> i.heightDp; BoardItem.Search -> 52; is BoardItem.Card -> if (i.card == HomeCard.Devices) 220 else 110 }.toDouble()
    }.toFloat() + 10f * (items.size - 1).coerceAtLeast(0)

    /** How many rows of icons a board of [heightDp] (with its gaps) covers, at [rowDp] a row. A page with nothing on top gives 0. */
    fun rowsFor(heightDp: Float, rowDp: Float = 66f): Int = if (heightDp <= 0f) 0 else kotlin.math.ceil((heightDp + 10f) / rowDp).toInt()
}
