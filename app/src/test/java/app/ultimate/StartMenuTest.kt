package app.ultimate

import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.SettingsCodec
import app.ultimate.launcher.StartMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartMenuTest {
    private val there = ('a'..'z').map { it.toString() }.toSet()

    @Test fun yourOwnAppsFirstEachOnce() {
        assertEquals(listOf("b", "a", "c"), StartMath.pinned(listOf("b", "gone", "a"), listOf("a", "c"), there))
        assertEquals(StartMath.PINNED, StartMath.pinned(emptyList(), there.toList(), there).size)
    }

    @Test fun latelyNeverRepeatsWhatIsPinned() = assertEquals(listOf("x", "y"), StartMath.lately(listOf("x", "a", "gone", "y", "x"), listOf("a"), there))

    @Test fun theTaskbarIsAChoiceAndIsKept() {
        assertFalse(LauncherSettings().taskbar)
        val kept = SettingsCodec.extras(LauncherSettings(taskbar = true)); assertTrue(SettingsCodec.withExtras(LauncherSettings()) { kept[it] }.taskbar)
    }
}
