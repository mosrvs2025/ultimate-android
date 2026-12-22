package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLinesTest {
    private val apps = listOf("Netflix", "Maps", "Notes", "Opera", "Messages").map { HomeApp(it.lowercase(), it) }

    @Test fun oneListRunsFromEachLetterIntoTheNext() {
        val lines = AppLines.of(apps, AppSort.AZ)
        assertEquals(listOf("M Maps", "Messages", "N Netflix", "Notes", "O Opera"), lines.map { (if (it.first) "${it.letter} " else "") + it.app.label })
        assertEquals(mapOf('M' to 0, 'N' to 2, 'O' to 4), AppLines.starts(lines))
    }

    @Test fun onlyWholeRowsShow() {
        assertEquals(2, LauncherMath.whole(listOf(50, 50, 50), 4, 150)); assertEquals(3, LauncherMath.whole(listOf(50, 50, 50), 4, 158))
        assertEquals("never an empty space where your apps were", 1, LauncherMath.whole(listOf(50, 50), 4, 20)); assertEquals(0, LauncherMath.whole(emptyList(), 4, 20))
    }

    @Test fun anOpenListClosesWithAShortPull() {
        assertTrue(DesktopMath.drawerOpens(0.4f, 0f)); assertFalse("pulled down from open", DesktopMath.drawerOpens(0.7f, 0f, from = 1f))
        assertTrue("barely moved", DesktopMath.drawerOpens(0.95f, 0f, from = 1f)); assertFalse("flicked down", DesktopMath.drawerOpens(0.95f, 900f, from = 1f))
    }
}
