package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopTest {
    private fun app(label: String) = HomeApp("pkg.$label", label)

    @Test fun gridFitsSevenOnAPhoneAndMoreOnAFold() {
        assertEquals(7, DesktopMath.cols(370f))
        assertTrue(DesktopMath.cols(700f) > 7)
        assertEquals(4, DesktopMath.cols(100f))
        assertEquals(1, DesktopMath.rows(20f))
        assertEquals(6, DesktopMath.rows(400f))
    }

    @Test fun drawerSectionsRunAToZWithHashLast() {
        val s = DesktopMath.sections(listOf(app("bing"), app("Amazon"), app("9GAG"), app("apple"), app("Zoom")))
        assertEquals(listOf('A', 'B', 'Z', '#'), s.map { it.first })
        assertEquals(listOf("Amazon", "apple"), s[0].second.map { it.label })
    }

    @Test fun indexPicksTheLetterUnderTheFinger() {
        val l = listOf('A', 'B', 'C', 'D')
        assertEquals('A', DesktopMath.letterAt(0f, 400f, l))
        assertEquals('C', DesktopMath.letterAt(250f, 400f, l))
        assertEquals('D', DesktopMath.letterAt(999f, 400f, l))
        assertNull(DesktopMath.letterAt(10f, 400f, emptyList()))
    }

    @Test fun recentMovesToTheFrontWithoutRepeats() {
        assertEquals(listOf("c", "a", "b"), DesktopMath.pushRecent(listOf("a", "b", "c"), "c"))
        assertEquals(8, DesktopMath.pushRecent(List(8) { "x$it" }, "new").size)
    }

    @Test fun widgetHeightsStaySensible() {
        assertEquals(72f, DesktopMath.widgetHeight(10f, 800f), 0f)
        assertEquals(320f, DesktopMath.widgetHeight(900f, 800f), 0f)
        assertEquals(180f, DesktopMath.widgetHeight(180f, 800f), 0f)
    }

    @Test fun drawerOpensOnAFlickOrAFarPull() {
        assertTrue(DesktopMath.drawerOpens(0.1f, -1500f))
        assertTrue(DesktopMath.drawerOpens(0.5f, 0f))
        assertFalse(DesktopMath.drawerOpens(0.5f, 1200f))
        assertFalse(DesktopMath.drawerOpens(0.1f, 0f))
    }

    @Test fun pinchShrinksHomeOnTheWayToTheStyles() {
        assertEquals(0f, PinchMath.progress(1f), 0f)
        assertEquals(1f, PinchMath.progress(0.72f), 1e-5f)
        assertEquals(0f, PinchMath.progress(1.3f), 0f)
        assertEquals(1f, PinchMath.homeScale(0f), 0f)
        assertEquals(0.86f, PinchMath.homeScale(1f), 1e-5f)
    }

    @Test fun placedWidgetsSurviveBeingWrittenDown() {
        assertEquals(listOf(PlacedWidget(12, 180), PlacedWidget(14, 72)), HomeWidgets.decode("12:180,14:10,12:90,junk,x:1"))
        assertTrue(HomeWidgets.decode(null).isEmpty())
    }

    @Test fun desktopIsAStyleAndALook() {
        assertTrue(HomeStyle.Desktop in HomeStyle.entries)
        assertTrue(Looks.all.any { it.id == "desktop" })
    }
}
