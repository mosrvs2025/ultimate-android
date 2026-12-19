package app.ultimate

import app.ultimate.core.RouteMotion
import app.ultimate.edge.*
import app.ultimate.home.Commands
import app.ultimate.home.YouTarget
import app.ultimate.launcher.SettingsPage
import app.ultimate.orb.chakraAction
import org.junit.Assert.*
import org.junit.Test

class YouShortcutsTest {
    @Test fun aliasesChooseTheRightToolAndLens() {
        for (q in listOf("Chakra", "chakras", "energy centers")) {
            val action = Commands.search(q).first()
            assertEquals(action, Commands.shortcut(q))
            assertEquals(q, "timeline", action.toolId)
            assertEquals(q, YouTarget.Chakra, action.target)
            assertTrue(Commands.available(listOf(action), setOf("health"), false).isEmpty())
        }
        for (q in listOf("check-in", "mood", "journal")) {
            val action = Commands.search(q).first()
            assertEquals(action, Commands.shortcut(q))
            assertEquals(q, "timeline", action.toolId)
            assertEquals(q, YouTarget.Today, action.target)
        }
        for (q in listOf("battery drain", "battery")) assertEquals(q, "tune", Commands.search(q).first().toolId)
        for (q in listOf("replace apps", "declutter", "unused apps")) assertEquals(q, "declutter", Commands.search(q).first().toolId)
    }

    @Test fun shortcutsKeepStableSourceNames() {
        assertEquals("timeline", chakraAction.toolId)
        assertEquals("chakra", chakraAction.source)
        assertEquals(YouTarget.Chakra, YouTarget.from(chakraAction.source))
        assertEquals(YouTarget.CheckIn, YouTarget.from("checkin"))
        assertNull(YouTarget.from("Screenshot"))
        assertNull(YouTarget.from(null))
        val slot = Slot(Edge.RIGHT, Zone.MIDDLE, Direction.STRAIGHT, Variant.SHORT)
        val settings = EdgeSettings().with(slot, SlotAction(EdgeAction.Chakra))
        assertEquals(EdgeAction.Chakra, EdgeSettings.decode(EdgeSettings.encode(settings)).actionFor(slot).action)
    }

    @Test fun exportLabelKeepsTheOldSearchTerms() {
        assertEquals("Export You & settings (JSON)", SettingsPage.Export.title)
        for (q in listOf("export everything", "json", "backup", "journal")) {
            assertTrue(q, SettingsPage.Export in SettingsPage.matching(q))
        }
    }

    @Test fun reducedMotionSkipsBothRouteDurations() {
        assertEquals(0, RouteMotion.duration(false, true))
        assertEquals(0, RouteMotion.duration(false, false))
        assertTrue(RouteMotion.duration(true, true) in 1 until RouteMotion.duration(true, false))
    }
}
