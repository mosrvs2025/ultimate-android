package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page model of the one Settings screen: the app's pages are found by typing, and an edition without the launcher has no launcher pages. */
class SettingsPagesTest {
    private val appPages = listOf(SettingsPage.About, SettingsPage.WhatsNew, SettingsPage.Setup, SettingsPage.Updates, SettingsPage.App, SettingsPage.Export, SettingsPage.Crashes, SettingsPage.Licences)

    @Test fun theSearchBoxFindsTheAppsPagesByKeyword() {
        assertEquals(listOf(SettingsPage.About), SettingsPage.matching("version"))
        assertEquals(listOf(SettingsPage.About), SettingsPage.matching("about"))
        assertEquals(listOf(SettingsPage.WhatsNew), SettingsPage.matching("changelog"))
        assertEquals(listOf(SettingsPage.WhatsNew), SettingsPage.matching("what's new"))
        assertEquals(listOf(SettingsPage.Crashes), SettingsPage.matching("crash"))
        assertEquals(listOf(SettingsPage.Licences), SettingsPage.matching("licence"))
        assertEquals(listOf(SettingsPage.Licences), SettingsPage.matching("license"))
        assertEquals(listOf(SettingsPage.Licences), SettingsPage.matching("open source"))
        assertEquals(listOf(SettingsPage.Setup), SettingsPage.matching("permissions"))
        assertTrue(SettingsPage.Updates in SettingsPage.matching("install"))
        assertTrue(SettingsPage.App in SettingsPage.matching("bottom bar"))
        assertTrue(SettingsPage.App in SettingsPage.matching("local ai"))
        assertEquals(listOf(SettingsPage.Export), SettingsPage.matching("export"))
        assertEquals(listOf(SettingsPage.Export), SettingsPage.matching("json"))
    }

    @Test fun theLauncherPagesComeFirstAndTheAppsPagesAreInEveryEdition() {
        assertEquals(SettingsPage.entries.filter { it != SettingsPage.EdgeGestures && it != SettingsPage.Charging }, SettingsPage.available(launcher = true, updates = true))
        assertTrue(SettingsPage.entries.takeWhile { it.launcherOnly }.size == 10)
        assertTrue(SettingsPage.Charging in SettingsPage.available(launcher = true, updates = true, charging = true)); assertEquals(SettingsPage.Charging, SettingsPage.matching("charging animation").single())
        assertTrue(SettingsPage.EdgeGestures in SettingsPage.available(launcher = true, updates = true, edgeGestures = true))
        appPages.forEach { assertFalse("$it must not be launcher-only", it.launcherOnly) }
    }

    @Test fun withoutTheLauncherOnlyTheAppsPagesAreListedAndSearched() {
        val pages = SettingsPage.available(launcher = false, updates = true)
        assertEquals(appPages, pages)
        assertTrue(SettingsPage.matching("theme", pages).isEmpty())
        assertTrue(SettingsPage.matching("wallpaper", pages).isEmpty())
        assertEquals(listOf(SettingsPage.About), SettingsPage.matching("version", pages))
    }

    @Test fun updatesIsOnlyWhereTheEditionCanInstallADownloadedBuild() {
        assertFalse(SettingsPage.Updates in SettingsPage.available(launcher = true, updates = false))
        assertFalse(SettingsPage.Updates in SettingsPage.available(launcher = false, updates = false))
        assertTrue(SettingsPage.About in SettingsPage.available(launcher = false, updates = false))
    }

    @Test fun backFromAnAppPageGoesToTheListThenCloses() {
        appPages.forEach { p ->
            val list = SettingsBack.next(SettingsBack.State(true, p))
            assertEquals(SettingsBack.State(true, null), list)
            assertEquals(SettingsBack.State(false, null), SettingsBack.next(list))
        }
    }
}
