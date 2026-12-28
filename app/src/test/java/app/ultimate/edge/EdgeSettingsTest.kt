package app.ultimate.edge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Edge gestures' settings: the default map, per-zone overrides, storage round trip, layout and the battery check. */
class EdgeSettingsTest {
    @Test fun defaultsFollowMoesOneHandOperationSetup() {
        val s = EdgeSettings()
        fun a(e: Edge, d: Direction, v: Variant) = s.actionFor(Slot(e, Zone.TOP, d, v)).action
        assertEquals(EdgeAction.Screenshot, a(Edge.RIGHT, Direction.STRAIGHT, Variant.SHORT))
        assertEquals(EdgeAction.QuickTools, a(Edge.RIGHT, Direction.STRAIGHT, Variant.HOLD))
        assertEquals(EdgeAction.Flashlight, a(Edge.RIGHT, Direction.DIAGONAL_UP, Variant.SHORT))
        assertEquals(EdgeAction.AppDrawer, a(Edge.RIGHT, Direction.DIAGONAL_UP, Variant.HOLD))
        assertEquals(EdgeAction.RecentList, a(Edge.RIGHT, Direction.DIAGONAL_DOWN, Variant.HOLD))
        assertEquals(EdgeAction.RecordScreen, a(Edge.RIGHT, Direction.DIAGONAL_DOWN, Variant.SHORT))
        assertEquals(EdgeAction.Back, a(Edge.LEFT, Direction.STRAIGHT, Variant.SHORT))
        assertEquals(EdgeAction.Paste, a(Edge.LEFT, Direction.DIAGONAL_UP, Variant.SHORT))
        // Every slot has something by default, and every one of the 36 is reachable.
        Edge.entries.forEach { e -> Zone.entries.forEach { z -> Direction.entries.forEach { d -> Variant.entries.forEach { v ->
            assertTrue(EdgeSettings.default(Slot(e, z, d, v)).action != EdgeAction.None) } } } }
    }

    @Test fun allZonesSameSharesOneChoiceAndOffKeepsZonesApart() {
        val slotTop = Slot(Edge.RIGHT, Zone.TOP, Direction.STRAIGHT, Variant.SHORT)
        val shared = EdgeSettings().with(slotTop, SlotAction(EdgeAction.Home))
        assertEquals(EdgeAction.Home, shared.actionFor(slotTop.copy(zone = Zone.BOTTOM)).action)
        val apart = EdgeSettings(allZonesSame = false).with(slotTop, SlotAction(EdgeAction.Home))
        assertEquals(EdgeAction.Home, apart.actionFor(slotTop).action)
        assertEquals(EdgeAction.Screenshot, apart.actionFor(slotTop.copy(zone = Zone.BOTTOM)).action)
    }

    @Test fun storageRoundTripAndBadValuesFallBack() {
        val s = EdgeSettings(leftOn = false, zonesOn = setOf(Zone.TOP, Zone.BOTTOM), handleWidthDp = 20, sensitivity = 1.3f, holdMs = 400, haptics = false,
            showHandle = true, colour = GooColour.EMBER, allZonesSame = false, drawerApps = listOf("a.b", "c.d"))
            .with(Slot(Edge.LEFT, Zone.TOP, Direction.DIAGONAL_DOWN, Variant.HOLD), SlotAction(EdgeAction.LaunchApp, "com.example.cam"))
        assertEquals(s, EdgeSettings.decode(EdgeSettings.encode(s)))
        val bad = EdgeSettings.decode(mapOf("width" to "999", "sens" to "x", "hold" to "1", "colour" to "PLAID", "slot.RIGHT.MIDDLE.STRAIGHT.SHORT" to "Teleport", "zones" to "TOP,NOPE"))
        assertEquals(EdgeSettings.WIDTH_MAX, bad.handleWidthDp); assertEquals(1f, bad.sensitivity); assertEquals(EdgeSettings.HOLD_MIN, bad.holdMs)
        assertEquals(GooColour.ICE, bad.colour); assertTrue(bad.map.isEmpty()); assertEquals(setOf(Zone.TOP), bad.zonesOn)
    }

    @Test fun lastAppsArePinnedOnesFirstThenTheLastUsed() {
        val used = mapOf("a" to 10L, "b" to 30L, "c" to 20L, "never" to 0L, "home" to 99L)
        assertEquals(listOf("b", "c", "a"), RecentApps.order(used, emptyList(), setOf("home")))
        assertEquals("pinned stays on top, also when it wasn't used", listOf("z", "a", "b", "c"), RecentApps.order(used, listOf("z", "a"), setOf("home")))
        assertEquals(listOf("a", "b"), RecentApps.order(used, listOf("a", "home"), setOf("home"), most = 2))
        assertEquals(emptyList<String>(), RecentApps.order(emptyMap(), emptyList(), emptySet()))
    }

    @Test fun launchAppLabelsNameTheApp() {
        assertEquals("Open Camera", SlotAction(EdgeAction.LaunchApp, "com.sec.camera").label { "Camera" })
        assertEquals("Open camera", SlotAction(EdgeAction.LaunchApp, "com.sec.camera").label())
        assertEquals("Flashlight", SlotAction(EdgeAction.Flashlight).label())
    }

    @Test fun neighbouringZonesMergeIntoOneStrip() {
        assertEquals(1, EdgeLayout.spans(Zone.entries.toSet(), ZoneSplit()).size)
        assertEquals(2, EdgeLayout.spans(setOf(Zone.TOP, Zone.BOTTOM), ZoneSplit()).size)
        assertEquals(0, EdgeLayout.spans(emptySet(), ZoneSplit()).size)
        assertEquals(2, EdgeLayout.windowCount(EdgeSettings()))
        assertEquals(1, EdgeLayout.windowCount(EdgeSettings(leftOn = false)))
        assertEquals(0.15f to 0.85f, EdgeLayout.spans(Zone.entries.toSet(), ZoneSplit()).single())
    }

    @Test fun oneSwitchTakesEveryStripAwayAndKeepsYourSwipes() {
        val s = EdgeSettings(top = TopPull.WHOLE, leftOn = false); val off = s.copy(on = false)
        assertEquals(2, EdgeLayout.windowCount(s)); assertEquals(0, EdgeLayout.windowCount(off)); assertFalse(off.live(Edge.RIGHT)); assertTrue(off.edgeOn(Edge.RIGHT)); assertEquals(TopPull.OFF, off.liveTop)
        assertEquals(off, EdgeSettings.decode(EdgeSettings.encode(off))); assertEquals(s, off.copy(on = true)); assertTrue(EdgeSettings.decode(emptyMap()).on)
        assertTrue(EdgeBatteryCheck.facts(off, true, 0).first().text.startsWith("Switched off"))
    }

    @Test fun theRealScreenIsOffUntilYouTurnItOn() {
        assertFalse(EdgeSettings().realScreen); assertFalse(EdgeSettings.decode(emptyMap()).realScreen)
        val s = EdgeSettings(realScreen = true); assertEquals(s, EdgeSettings.decode(EdgeSettings.encode(s)))
        assertFalse("no swipe goes Home to begin with", s.goesHome)
        val home = s.with(Slot(Edge.LEFT, Zone.MIDDLE, Direction.DIAGONAL_UP, Variant.SHORT), SlotAction(EdgeAction.Home)); assertTrue(home.goesHome); assertFalse(home.copy(leftOn = false).goesHome)
    }

    @Test fun batteryCheckTellsTheTruth() {
        val off = EdgeBatteryCheck.facts(EdgeSettings(), serviceOn = false, windowsNow = -1)
        assertTrue(off.first().text.startsWith("Off"))
        val on = EdgeBatteryCheck.facts(EdgeSettings(), serviceOn = true, windowsNow = 2)
        assertTrue(on.first().text.contains("2 thin strips"))
        assertTrue(on.any { it.text.contains("wakelocks") })
        assertTrue(on.all { it.ok })
        assertFalse(EdgeBatteryCheck.facts(EdgeSettings(handleWidthDp = 30), true, 2).all { it.ok })
    }

    @Test fun everyActionIsInAGroupAndHasALabel() {
        val grouped = EdgeAction.grouped().flatMap { it.second }
        assertEquals(EdgeAction.entries.toSet(), grouped.toSet())
        EdgeAction.entries.forEach { assertTrue(it.label.isNotBlank()) }
        assertEquals(Need.WRITE_SETTINGS, EdgeAction.Brightness.needs)
    }

    @Test fun `twelve buttons, and any of them can be another`() {
        assertEquals(12, QuickTool.FIRST.size); assertTrue(QuickTool.Screenshot in QuickTool.FIRST && QuickTool.Record in QuickTool.FIRST && QuickTool.Close in QuickTool.FIRST)
        val l = QuickTool.put(QuickTool.FIRST, QuickTool.Timeout, QuickTool.Split); assertEquals(12, l.toSet().size); assertEquals(QuickTool.FIRST.indexOf(QuickTool.Timeout), l.indexOf(QuickTool.Split)); assertFalse(QuickTool.Timeout in l)
        val both = QuickTool.put(QuickTool.FIRST, QuickTool.Wifi, QuickTool.Torch); assertEquals(QuickTool.Torch, both.first()); assertEquals(12, both.toSet().size)
        assertEquals(l, QuickTool.read(QuickTool.write(l))); assertEquals(QuickTool.FIRST, QuickTool.read("Wifi,Nonsense")); assertEquals(QuickTool.FIRST, QuickTool.read(null))
    }
    @Test fun `the screen stays on a step longer each tap, then starts over`() {
        assertEquals(60_000L, ScreenTimeout.next(30_000)); assertEquals(30_000L, ScreenTimeout.next(600_000)); assertEquals(30_000L, ScreenTimeout.next(15_000)); assertEquals("30 s", ScreenTimeout.says(30_000)); assertEquals("10 min", ScreenTimeout.says(600_000)); assertEquals("Stays on", ScreenTimeout.says(Int.MAX_VALUE.toLong()))
    }
}
