package app.ultimate

import app.ultimate.home.BottomTabs
import org.junit.Assert.assertEquals
import org.junit.Test

/** The two tool places on the bottom bar. */
class BottomTabsTest {
    private val plus = listOf("timeline", "recorder", "mesh", "files", "clips", "terminal")

    @Test fun defaultsPreferYouThenTheFirstAvailableTool() {
        assertEquals(listOf("mesh", "recorder"), BottomTabs.resolve(null, plus - "timeline"))
        assertEquals(listOf("timeline", "mesh"), BottomTabs.resolve(null, plus))
        assertEquals(listOf("timeline", "recorder"), BottomTabs.resolve(null, plus - "mesh"))
        assertEquals("an edition without Mesh fills from the next defaults", listOf("recorder", "clips"), BottomTabs.resolve(null, listOf("recorder", "clips", "studio")))
        assertEquals(listOf("studio"), BottomTabs.resolve(null, listOf("studio")))
    }

    @Test fun aSavedChoiceIsKeptAndToolsThatAreGoneAreReplaced() {
        assertEquals(listOf("mesh", "recorder"), BottomTabs.resolve("mesh,recorder", plus))
        assertEquals(listOf("terminal", "files"), BottomTabs.resolve("terminal,files", plus))
        assertEquals(listOf("terminal", "timeline"), BottomTabs.resolve("terminal,teleporter", plus))
        assertEquals("no repeats", listOf("files", "timeline"), BottomTabs.resolve("files,files", plus))
    }

    @Test fun choosingAToolAlreadyInTheOtherPlaceSwapsThem() {
        assertEquals(listOf("files", "recorder"), BottomTabs.choose(listOf("mesh", "recorder"), 0, "files"))
        assertEquals(listOf("recorder", "mesh"), BottomTabs.choose(listOf("mesh", "recorder"), 0, "recorder"))
        assertEquals(listOf("mesh", "recorder"), BottomTabs.choose(listOf("mesh", "recorder"), 5, "files"))
    }
}
