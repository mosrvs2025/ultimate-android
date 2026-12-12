package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskPagesTest {
    private val search = BoardItem.Search
    private val battery = BoardItem.Card(HomeCard.Battery)
    private val music = BoardItem.Widget(21, 180)

    @Test fun keepsPagesAndHomeThroughStorage() {
        val d = Desk(listOf(listOf(search, battery), emptyList(), listOf(music)), home = 2)
        assertEquals("h:2|s,c:Battery||w:21:180", DeskPages.encode(d))
        assertEquals(d, DeskPages.decode(DeskPages.encode(d)))
        assertEquals(Desk(), DeskPages.decode(null))
        assertEquals(Desk(), DeskPages.decode(""))
        // Junk is dropped rather than failing, and a page that cannot be read is an empty page.
        assertEquals(Desk(listOf(listOf(search), emptyList()), Desk.AUTO), DeskPages.decode("h:x|s,s,zz|q:1"))
    }

    @Test fun searchBarIsOnePerPage() {
        assertEquals(listOf(search), HomeBoard.decode("s,s"))
        assertTrue(HomeBoard.canAddSearch(listOf(battery)))
        assertEquals(false, HomeBoard.canAddSearch(listOf(battery, search)))
        assertEquals("c:Battery,s", HomeBoard.encode(HomeBoard.add(listOf(search, battery), search)))
    }

    @Test fun appsFlowAroundWhatSitsOnTop() {
        // 4 columns, 5 rows; page 1 has a board two rows tall: 12 there, then 20 a page.
        assertEquals(listOf(0 until 12, 12 until 32, 32 until 40), DeskPages.flow(40, 4, 5, listOf(2), made = 1))
        // A board taller than the page leaves no room for icons there; the apps start on the next page.
        assertEquals(listOf(0 until 0, 0 until 10), DeskPages.flow(10, 4, 5, listOf(9), made = 1))
        // Pages you made stay even when the apps do not need them.
        assertEquals(listOf(0 until 3, 3 until 3, 3 until 3), DeskPages.flow(3, 4, 5, emptyList(), made = 3))
        // With no apps at all there is still one page.
        assertEquals(listOf(0 until 0), DeskPages.flow(0, 4, 5, emptyList(), made = 0))
    }

    @Test fun boardRows() {
        assertEquals(0, DeskPages.rowsFor(0f))
        assertEquals(1, DeskPages.rowsFor(52f))   // a search bar and its gap fit in one 66 dp row
        assertEquals(2, DeskPages.rowsFor(110f))
        assertEquals(172f, DeskPages.guessHeight(listOf(search, battery)), 0.01f)
    }

    @Test fun addingAndRemovingPages() {
        val (d1, n) = DeskPages.addPage(Desk(), shown = 3)
        assertEquals(4, n); assertEquals(4, d1.pages.size)
        val d2 = DeskPages.edit(d1, 2) { HomeBoard.add(it, music) }.copy(home = 4)
        assertEquals(listOf(music), DeskPages.boardOf(d2, 2))
        // Removing page 2 takes its widget; the home page (4) moves down with its page; trailing empty pages go.
        val d3 = DeskPages.removePage(d2, 2)
        assertEquals(3, d3.home)
        assertEquals(emptyList<List<BoardItem>>(), d3.pages)
        // Removing the home page sends Home back to automatic.
        assertEquals(Desk.AUTO, DeskPages.removePage(d2, 4).home)
        // Today (0) cannot be removed this way.
        assertEquals(d2, DeskPages.removePage(d2, 0))
    }

    @Test fun editingAPageThatDoesNotExistYetMakesIt() {
        val d = DeskPages.edit(Desk(), 3) { it + search }
        assertEquals(listOf(emptyList(), emptyList(), listOf(search)), d.pages)
        assertEquals(Desk(), DeskPages.edit(Desk(), 0) { it + search })
    }

    @Test fun widgetsAndCardsAcrossPages() {
        val d = Desk(listOf(listOf(battery), listOf(music, search)))
        assertEquals(setOf(21), DeskPages.widgetIds(d))
        assertEquals(setOf(HomeCard.Battery), DeskPages.cards(d))
        assertEquals(listOf(listOf(battery), listOf(search)), DeskPages.dropWidget(d, 21).pages)
        assertEquals(220, (DeskPages.resizeWidget(d, 21, 40).pages[1][0] as BoardItem.Widget).heightDp)
    }

    @Test fun whichPageHomeOpens() {
        assertEquals(0, DeskPages.homePage(Desk(), todayEmpty = false, count = 3))
        assertEquals(1, DeskPages.homePage(Desk(), todayEmpty = true, count = 3))
        assertEquals(2, DeskPages.homePage(Desk(home = 2), todayEmpty = false, count = 3))
        // A chosen page that no longer exists falls back.
        assertEquals(0, DeskPages.homePage(Desk(home = 7), todayEmpty = false, count = 3))
    }
}
