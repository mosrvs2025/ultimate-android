package app.ultimate.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.home.AppSettings
import app.ultimate.home.Route
import app.ultimate.home.UltimateRoot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * The one Settings screen, end to end: the home screen's gear and the app's own settings button open the same screen (same root, same
 * title, the same list of pages) and both reach its About page; Back from the app's entry goes page, list, closed without leaving the app;
 * the search box finds the app's pages; and an edition without the launcher still gets Settings, without the launcher's pages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class SettingsUnifiedTest {
    @get:Rule val compose: ComposeTestRule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private val version = "Version ${BuildConfig.VERSION_NAME}"

    @Before fun noWelcomeDialog() {
        // A fresh install greets you with a dialog over the app; these tests are about what is under it.
        app.getSharedPreferences("whats_new", Context.MODE_PRIVATE).edit().putString("seen", BuildConfig.VERSION_NAME).commit()
    }

    @After fun cleanup() {
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun frames(n: Int = 20) = repeat(n) { compose.mainClock.advanceTimeByFrame() }
    private fun settle() { Snapshot.sendApplyNotifications(); Shadows.shadowOf(Looper.getMainLooper()).idle(); frames(30) }

    private fun hasLauncher(): Boolean = HomeActivity.inThisEdition(app)

    /** A row or line of the Settings screen with exactly [text] (not what was typed into its search box). */
    private fun inSettings(text: String) = hasText(text) and !hasSetTextAction() and hasAnyAncestor(hasTestTag(SettingsTags.ROOT))
    private fun title(): SemanticsNodeInteraction = compose.onNodeWithTag(SettingsTags.TITLE)
    /** The text field of the search box on the list of pages. */
    private fun searchBox(): SemanticsNodeInteraction = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(SettingsTags.SEARCH)))

    /**
     * The pages the list offers, in order: every page this edition has is found by typing its name into the search box (scrolling the
     * long list over the live home screen never settles in the simulator, so each page is brought up by search instead), and then the
     * box is emptied again.
     */
    private fun hubPages(): List<String> {
        val pages = SettingsPage.available(hasLauncher(), BuildConfig.HAS_FILES).map { p ->
            searchBox().performTextClearance(); searchBox().performTextInput(p.title); frames(5)
            compose.onNode(inSettings(p.title)).assertExists()
            p.title
        }
        searchBox().performTextClearance(); frames(5)
        return pages
    }

    /** From the list, find About by typing and open it: its version line is there. */
    private fun openAboutBySearching() {
        searchBox().performTextClearance(); searchBox().performTextInput("version"); frames(10)
        compose.onNode(inSettings("About")).performClick(); settle()
        title().assertTextEquals("About")
        compose.onNode(inSettings(version)).assertExists()
    }

    private fun pressBack(activity: ComponentActivity) {
        activity.onBackPressedDispatcher.onBackPressed()
        settle()
    }

    @Test fun theHomeScreenGearAndTheAppsSettingsButtonOpenTheSameSettings() {
        assumeTrue("no launcher in this edition", hasLauncher())
        compose.mainClock.autoAdvance = false

        // From the home screen: the gear opens Settings.
        val fromHome: List<String>
        ActivityScenario.launch(HomeActivity::class.java).use { home ->
            compose.mainClock.advanceTimeBy(1_500); frames(10)
            compose.onNodeWithContentDescription("Launcher settings").performClick(); settle()
            compose.onNodeWithTag(SettingsTags.ROOT).assertExists()
            title().assertTextEquals("Settings")
            fromHome = hubPages()
            openAboutBySearching()
            home.onActivity { pressBack(it) }
            title().assertTextEquals("Settings")
        }

        // From inside the app: the settings button on Home opens the same screen, on its About page.
        ActivityScenario.launch(ComponentActivity::class.java).use { s ->
            s.onActivity { it.setContent { UltimateTheme { UltimateRoot(app) } } }
            compose.mainClock.advanceTimeBy(1_500); frames(10)
            compose.onNodeWithTag(SettingsTags.ROOT).assertDoesNotExist()
            compose.onNodeWithContentDescription("About and settings").performClick(); settle()
            compose.onNodeWithTag(SettingsTags.ROOT).assertExists()
            title().assertTextEquals("About")
            compose.onNode(inSettings(version)).assertExists()
            s.onActivity { pressBack(it) }
            title().assertTextEquals("Settings")
            val fromApp = hubPages()
            assertEquals("the same pages, in the same order, from either way in", fromHome, fromApp)
            openAboutBySearching()
        }
    }

    @Test fun backFromTheAppsEntryGoesPageThenListThenClosesWithoutLeavingTheApp() {
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(ComponentActivity::class.java).use { s ->
            s.onActivity { it.setContent { UltimateTheme { UltimateRoot(app) } } }
            compose.mainClock.advanceTimeBy(1_500); frames(10)
            compose.onNodeWithContentDescription("About and settings").performClick(); settle()
            title().assertTextEquals("About")

            // Back: About -> the list of pages.
            s.onActivity { pressBack(it); assertFalse("Back from a settings page must not finish the app", it.isFinishing) }
            title().assertTextEquals("Settings")
            compose.onNode(inSettings("System settings")).assertExists()
            assertTrue(app.shell.about.value)

            // Back: the list -> closed, back on Home where it was opened.
            s.onActivity { pressBack(it); assertFalse("Back from the settings list must not finish the app", it.isFinishing) }
            compose.onNodeWithTag(SettingsTags.ROOT).assertDoesNotExist()
            assertFalse(app.shell.about.value)
            assertEquals(Route.Home, app.shell.route.value)
            compose.onNodeWithContentDescription("About and settings").assertExists()

            // The same button opens it again, and the arrow in its header closes it the same way.
            compose.onNodeWithContentDescription("About and settings").performClick(); settle()
            compose.onNodeWithContentDescription("Back to settings").performClick(); settle()
            compose.onNodeWithContentDescription("Close settings").performClick(); settle()
            compose.onNodeWithTag(SettingsTags.ROOT).assertDoesNotExist()
            s.onActivity { assertFalse(it.isFinishing) }
        }
    }

    @Test fun theSearchBoxFindsTheAppsPages() {
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(ComponentActivity::class.java).use { s ->
            s.onActivity { it.setContent { UltimateTheme { AppSettings(app, null, onClose = {}) } } }
            compose.mainClock.advanceTimeBy(1_500); frames(10)
            title().assertTextEquals("Settings")
            val search = searchBox()
            fun typed(q: String, finds: String, notFound: List<String>) {
                search.performTextClearance(); search.performTextInput(q); frames(10)
                compose.onNode(inSettings(finds)).assertExists()
                notFound.forEach { compose.onNode(inSettings(it)).assertDoesNotExist() }
            }
            typed("version", "About", listOf("What's new", "Themes", "Crashes & reports"))
            typed("changelog", "What's new", listOf("About", "Themes"))
            typed("crash", "Crashes & reports", listOf("About", "What's new"))
            typed("licence", "Open-source notices", listOf("About"))
            typed("license", "Open-source notices", listOf("About"))
            typed("permissions", "Permissions & setup", listOf("About", "Gestures"))
            // The home screen's pages are still found the same way where the edition has them.
            if (hasLauncher()) typed("wallp", "Wallpaper", listOf("About"))
            // Enter opens the first match.
            search.performTextClearance(); search.performTextInput("changelog"); frames(5)
            compose.onNode(hasContentDescription("Open") and hasAnyAncestor(hasTestTag(SettingsTags.SEARCH))).performClick(); settle()
            title().assertTextEquals("What's new")
            compose.onNode(inSettings(BuildConfig.VERSION_NAME + "  ·  this one")).assertExists()
        }
    }

    @Test fun anEditionWithoutTheLauncherStillHasSettingsWithoutTheLauncherPages() {
        // The single-tool editions don't declare HomeActivity; switching it off here makes this build look the same to Settings.
        app.packageManager.setComponentEnabledSetting(ComponentName(app, HomeActivity::class.java), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        assertFalse("with HomeActivity gone the edition has no launcher", HomeActivity.inThisEdition(app))
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(ComponentActivity::class.java).use { s ->
            s.onActivity { it.setContent { UltimateTheme { UltimateRoot(app) } } }
            compose.mainClock.advanceTimeBy(1_500); frames(10)
            compose.runOnUiThread { app.shell.showAbout() } // what the settings button, and a single-tool edition's info button, do
            settle()
            title().assertTextEquals("About")
            compose.onNode(inSettings(version)).assertExists()
            s.onActivity { pressBack(it) }
            title().assertTextEquals("Settings")

            val list = compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag(SettingsTags.ROOT)))
            SettingsPage.available(launcher = false, updates = BuildConfig.HAS_FILES).forEach { p ->
                list.performScrollToNode(hasText(p.title)); frames(3)
                compose.onNode(inSettings(p.title)).assertExists()
            }
            SettingsPage.entries.filter { it.launcherOnly }.forEach { p -> compose.onNode(inSettings(p.title)).assertDoesNotExist() }
            compose.onNode(inSettings("Your look")).assertDoesNotExist()
            // Nor does typing find them.
            searchBox().performTextInput("theme"); frames(10)
            compose.onNode(inSettings("Nothing matches \"theme\".")).assertExists()
        }
    }
}
