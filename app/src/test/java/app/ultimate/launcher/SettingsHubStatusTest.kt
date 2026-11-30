package app.ultimate.launcher

import app.ultimate.home.AboutInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure JVM unit tests for the Settings follow-up helpers: device-line deduplication and live hub subtitles. */
class SettingsHubStatusTest {
    @Test fun deviceLineJoinsManufacturerAndModelWhenTheyDiffer() {
        assertEquals("Samsung SM-S918U", AboutInfo.deviceLine("Samsung", "SM-S918U"))
        assertEquals("Google Pixel 9", AboutInfo.deviceLine("  Google ", " Pixel 9  "))
    }

    @Test fun deviceLineDoesNotRepeatManufacturerWhenModelAlreadyStartsWithIt() {
        assertEquals("robolectric", AboutInfo.deviceLine("robolectric", "robolectric"))
        assertEquals("Robolectric", AboutInfo.deviceLine("robolectric", "Robolectric"))
        assertEquals("Samsung Galaxy S24", AboutInfo.deviceLine("samsung", "Samsung Galaxy S24"))
    }

    @Test fun deviceLineHandlesEmptyOrMissingModelAndManufacturer() {
        assertEquals("Google", AboutInfo.deviceLine("Google", ""))
        assertEquals("Google", AboutInfo.deviceLine("Google", "   "))
        assertEquals("Google", AboutInfo.deviceLine("Google", null))
        assertEquals("Pixel 9", AboutInfo.deviceLine("", "Pixel 9"))
        assertEquals("Pixel 9", AboutInfo.deviceLine("   ", "Pixel 9"))
        assertEquals("Pixel 9", AboutInfo.deviceLine(null, "Pixel 9"))
        assertEquals("Android device", AboutInfo.deviceLine("", ""))
        assertEquals("Android device", AboutInfo.deviceLine("  ", "  "))
        assertEquals("Android device", AboutInfo.deviceLine(null, null))
    }

    @Test fun hubSubtitleFormatsPermissionsSetupCountsOrFallsBackToStatic() {
        assertEquals(
            "1 of 8 allowed on this phone",
            hubSubtitle(SettingsPage.Setup, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 1, setupTotal = 8, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "8 of 8 allowed on this phone",
            hubSubtitle(SettingsPage.Setup, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 8, setupTotal = 8, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            SettingsPage.Setup.subtitle,
            hubSubtitle(SettingsPage.Setup, "Squeeze", "2.46.0", hasLocalAi = false, multiTool = false, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
    }

    @Test fun hubSubtitleFormatsUpdatesPresentOrFallsBackToStatic() {
        assertEquals(
            "Version 2.47.0 ready to install",
            hubSubtitle(SettingsPage.Updates, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = "2.47.0", crashCount = 0),
        )
        assertEquals(
            SettingsPage.Updates.subtitle,
            hubSubtitle(SettingsPage.Updates, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
    }

    @Test fun hubSubtitleFormatsWhatsNewCrashesAndAbout() {
        assertEquals(
            "Recent updates · v2.46.0",
            hubSubtitle(SettingsPage.WhatsNew, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "No crashes · usage report",
            hubSubtitle(SettingsPage.Crashes, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "3 recent · usage report",
            hubSubtitle(SettingsPage.Crashes, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 3),
        )
        assertEquals(
            "Ultimate+ 2.46.0 · device and privacy",
            hubSubtitle(SettingsPage.About, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "Ultimate 2.46.0 · device and privacy",
            hubSubtitle(SettingsPage.About, "Ultimate", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
    }

    @Test fun hubSubtitleReflectsEditionCapabilitiesForAppAndAi() {
        assertEquals(
            "Local AI, habit learning and bottom bar",
            hubSubtitle(SettingsPage.App, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "Local AI and habit learning",
            hubSubtitle(SettingsPage.App, "SingleAI", "2.46.0", hasLocalAi = true, multiTool = false, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "Habit learning and bottom bar",
            hubSubtitle(SettingsPage.App, "MultiNoAI", "2.46.0", hasLocalAi = false, multiTool = true, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
        assertEquals(
            "Habit learning on this phone",
            hubSubtitle(SettingsPage.App, "Squeeze", "2.46.0", hasLocalAi = false, multiTool = false, setupGranted = 0, setupTotal = 0, updateVersion = null, crashCount = 0),
        )
    }

    @Test fun launcherPagesAndLicencesKeepTheirStaticSubtitles() {
        val unchanged = SettingsPage.entries.filter { it.launcherOnly } + SettingsPage.Licences
        unchanged.forEach { page ->
            assertEquals(
                page.subtitle,
                hubSubtitle(page, "Ultimate+", "2.46.0", hasLocalAi = true, multiTool = true, setupGranted = 2, setupTotal = 8, updateVersion = "2.47.0", crashCount = 2),
            )
        }
    }
}
