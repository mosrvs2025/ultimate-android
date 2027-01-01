package app.ultimate

import app.ultimate.hid.HidReports
import app.ultimate.hid.TouchBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TouchBarTest {
    private fun key(layout: String, label: String) = TouchBar.layouts.first { it.name == layout }.keys.first { it.label == label }

    @Test fun theWindowsShortcutsAreTheRealOnes() {
        assertEquals(TouchBar.Press("Copy", HidReports.CTRL, 0x06), key("Edit", "Copy"))
        assertEquals(TouchBar.Press("Start", HidReports.META, 0), key("Windows", "Start"))
        assertEquals(TouchBar.Press("Snip", HidReports.META or HidReports.SHIFT, 0x16), key("Windows", "Snip"))
        assertEquals(TouchBar.Press("Reload", 0, 0x3E), key("Web", "Reload"))
        assertEquals(TouchBar.Press("Zoom in", HidReports.CTRL, 0x2E), key("Web", "Zoom in"))
        assertEquals(0x45, key("F keys", "F12").code)
    }

    @Test fun everyKeyIsOneTheComputerWasToldAbout() = (TouchBar.layouts.flatMap { it.keys }).forEach { assertTrue(it.label, it.code in 0..0x65 && (it.code != 0 || it.mods != 0 || it.media != null)) }

    @Test fun yourOwnButtons() {
        val b = TouchBar.own("Shot", false, true, false, true, "s")!!
        assertEquals(TouchBar.Press("Shot", HidReports.META or HidReports.SHIFT, 0x16), b)
        assertNull(TouchBar.own("", true, false, false, false, "a")); assertNull(TouchBar.own("x", false, false, false, false, "")); assertNull(TouchBar.own("x", true, false, false, false, "nope"))
        assertNotNull(TouchBar.own("Menu", false, false, false, true, ""))
        assertEquals(listOf(b), TouchBar.read(TouchBar.save(listOf(b)))); assertTrue(TouchBar.read("not json").isEmpty()); assertTrue(TouchBar.read(null).isEmpty())
    }

    @Test fun aSliderStepsEveryTwentiethAndBrightnessHasItsOwnBit() {
        assertEquals(0, TouchBar.steps(0.04f)); assertEquals(2, TouchBar.steps(0.11f)); assertEquals(-2, TouchBar.steps(-0.11f))
        assertEquals(0x40, HidReports.media(HidReports.Media.BrightnessUp)[0][0].toInt() and 0xFF); assertEquals(0x80, HidReports.media(HidReports.Media.BrightnessDown)[0][0].toInt() and 0xFF)
    }
}
