package app.ultimate.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.LocalShellNav
import app.ultimate.core.ShellActions
import app.ultimate.core.ShellNav
import app.ultimate.core.UltimateTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * End-to-end Robolectric verification of the launcher entry point ([HomeActivity] gear) into unified Settings:
 * asserts the canonical [SETTINGS_ROOT_TAG] and "Settings" title, reaches About -> version string,
 * and confirms Back walks About -> hub -> home without finishing [HomeActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class UnifiedSettingsLauncherEntryTest {
    val compose = createAndroidComposeRule<HomeActivity>()

    private val hasLauncherRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val ctx = ApplicationProvider.getApplicationContext<Context>()
                assumeTrue("no launcher in this edition", hasLauncher(ctx))
                base.evaluate()
            }
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(hasLauncherRule).around(compose)

    @After fun cleanup() {
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun frames(n: Int = 20) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    private fun pressSystemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        Snapshot.sendApplyNotifications()
        frames(20)
    }

    @Test fun launcherGearOpensUnifiedSettingsAndReachesAboutVersion() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        frames(10)

        compose.onNodeWithContentDescription("Launcher settings").performClick()
        frames(30)

        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()

        // Scroll the hub list to About and open it without blocking on autoAdvance.
        repeat(4) {
            if (compose.onAllNodesWithText("About").fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithTag(SETTINGS_HUB_LIST_TAG).performTouchInput { swipeUp() }
                frames(15)
            }
        }
        compose.onNodeWithText("About").performClick()
        frames(20)

        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("About").assertIsDisplayed()
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        compose.onNodeWithText("Copy details").assertIsDisplayed()

        // Back: About -> hub -> home without finishing HomeActivity.
        pressSystemBack()
        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        assertFalse(compose.activity.isFinishing)

        pressSystemBack()
        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertDoesNotExist()
        compose.onNodeWithContentDescription("Launcher settings").assertExists()
        assertFalse(compose.activity.isFinishing)
    }
}

/**
 * End-to-end Robolectric verification of the in-app entry point ([MainActivity] -> "About and settings" button):
 * asserts the exact same unified Settings root ([SETTINGS_ROOT_TAG] and "Settings" title), reaches About -> version string,
 * and proves Back walks section -> hub -> closed without finishing [MainActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class UnifiedSettingsInAppEntryTest {
    val compose = createAndroidComposeRule<MainActivity>()

    /** Marks What's new as already seen so HomeScreen is ready immediately without a first-run dialog in the way. */
    private val markWhatsNewSeen = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val ctx = ApplicationProvider.getApplicationContext<Context>()
                ctx.getSharedPreferences("whats_new", Context.MODE_PRIVATE)
                    .edit().putString("seen", BuildConfig.VERSION_NAME).commit()
                base.evaluate()
            }
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(markWhatsNewSeen).around(compose)

    @After fun cleanup() {
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun frames(n: Int = 20) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    private fun pressSystemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        Snapshot.sendApplyNotifications()
        frames(20)
    }

    @Test fun inAppEntryOpensSameUnifiedSettingsAndBackWalksSectionToHubToClosed() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        frames(10)

        compose.onNodeWithContentDescription("About and settings").performClick()
        Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        frames(30)

        // Same canonical root test tag and title as the HomeActivity gear entry.
        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()

        // Scroll the hub list to About and open it.
        repeat(4) {
            if (compose.onAllNodesWithText("About").fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithTag(SETTINGS_HUB_LIST_TAG).performTouchInput { swipeUp() }
                frames(15)
            }
        }
        compose.onNodeWithText("About").performClick()
        frames(20)

        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("About").assertIsDisplayed()
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        compose.onNodeWithText("Copy details").assertIsDisplayed()

        // First Back: section -> hub; MainActivity must NOT finish.
        pressSystemBack()
        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        assertFalse("Back from section to hub must not finish MainActivity", compose.activity.isFinishing)

        // Second Back: hub -> closed (returns to caller screen); MainActivity must NOT finish.
        pressSystemBack()
        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertDoesNotExist()
        compose.onNodeWithContentDescription("About and settings").assertExists()
        assertFalse("Back closing settings must not finish MainActivity", compose.activity.isFinishing)
    }
}

/**
 * Unified Settings search, edition visibility (no-launcher mode), and pure model tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class UnifiedSettingsTest {
    @get:Rule val compose = createComposeRule()

    @After fun cleanup() {
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun frames(n: Int = 20) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    @Test fun hubSearchFindsNewSectionsByKeyword() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val repo = LauncherRepo(app)
        repo.seed(listOf(HomeApp("mail", "Mail")), listOf("mail"))

        compose.mainClock.autoAdvance = false
        compose.setContent {
            UltimateTheme {
                val page = remember { mutableStateOf<SettingsPage?>(null) }
                LauncherSettingsSheet(
                    repo = repo,
                    allApps = listOf(HomeApp("mail", "Mail")),
                    s = LauncherSettings(),
                    page = page.value,
                    onPage = { page.value = it },
                    onClose = {},
                    app = app,
                    hasLauncher = true,
                    hasUpdates = true,
                )
            }
        }
        frames(20)

        fun assertQueryFinds(query: String, expected: String, absent: String = "Wallpaper") {
            compose.onNode(hasSetTextAction()).performTextClearance()
            frames(5)
            compose.onNode(hasSetTextAction()).performTextInput(query)
            frames(10)
            compose.onNodeWithText(expected).assertIsDisplayed()
            compose.onAllNodesWithText(absent).assertCountEquals(0)
        }

        assertQueryFinds("version", "About")
        assertQueryFinds("changelog", "What's new")
        assertQueryFinds("crash", "Crashes & report")
        assertQueryFinds("licence", "Open-source notices")
        assertQueryFinds("license", "Open-source notices")
        assertQueryFinds("permissions", "Permissions & setup")
        assertQueryFinds("updates", "Updates")
    }

    @Test fun noLauncherEditionOpensSettingsAndHidesLauncherOnlyPages() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        compose.setContent {
            UltimateTheme {
                UnifiedSettingsHost(
                    app = app,
                    onClose = {},
                    hasLauncherOverride = false,
                    hasUpdatesOverride = false,
                )
            }
        }

        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("System settings").assertIsDisplayed()
        compose.onNodeWithText("General").assertIsDisplayed()
        compose.onNodeWithText("Permissions & setup").assertIsDisplayed()
        compose.onNodeWithText("What's new").assertIsDisplayed()
        compose.onNodeWithText("Crashes & report").assertIsDisplayed()
        compose.onNodeWithText("About").assertIsDisplayed()

        // Scroll to verify Open-source notices is present too.
        compose.onNodeWithTag(SETTINGS_HUB_LIST_TAG).performScrollToNode(hasText("Open-source notices"))
        compose.onNodeWithText("Open-source notices").assertIsDisplayed()

        // Launcher-only pages and Updates (when hasUpdates = false) must be hidden.
        listOf("Themes", "Wallpaper", "Home screen", "Favourites", "App list", "Gestures", "Search", "Updates", "Your look").forEach { hidden ->
            compose.onAllNodesWithText(hidden).assertCountEquals(0)
        }

        // Searching for a launcher-only keyword must not reveal hidden launcher pages.
        compose.onNode(hasSetTextAction()).performTextInput("wallpaper")
        compose.onAllNodesWithText("Wallpaper").assertCountEquals(0)
        compose.onNodeWithText("Nothing matches \"wallpaper\".").assertIsDisplayed()

        // Clearing search and tapping About still shows the full About details.
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNodeWithTag(SETTINGS_HUB_LIST_TAG).performScrollToNode(hasText("About"))
        compose.onNodeWithText("About").performClick()
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        compose.onNodeWithText("Copy details").assertIsDisplayed()
    }

    @Test fun hasLauncherReflectsManifestDeclaration() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val expected = ctx.packageManager.resolveActivity(Intent().setClassName(ctx.packageName, HomeActivity::class.java.name), 0) != null
        assertEquals(expected, hasLauncher(ctx))

        // Removing HomeActivity from the package manager simulates a single-tool edition without a launcher.
        val homeComponent = ComponentName(ctx.packageName, HomeActivity::class.java.name)
        Shadows.shadowOf(ctx.packageManager).removeActivity(homeComponent)
        assertFalse("editions without HomeActivity in their manifest must report hasLauncher = false", hasLauncher(ctx))
    }

    @Test fun standaloneShellNavOpenAboutOpensUnifiedSettings() {
        val ultimateApp = ApplicationProvider.getApplicationContext<UltimateApp>()
        compose.setContent {
            UltimateTheme {
                val show = remember { mutableStateOf(false) }
                val nav = ShellNav(
                    standalone = true,
                    openLibrary = {},
                    openActivity = {},
                    openAbout = { show.value = true },
                )
                androidx.compose.runtime.CompositionLocalProvider(LocalShellNav provides nav) {
                    androidx.compose.foundation.layout.Box {
                        androidx.compose.foundation.layout.Row { ShellActions() }
                        if (show.value) {
                            UnifiedSettingsHost(
                                app = ultimateApp,
                                onClose = { show.value = false },
                                hasLauncherOverride = false,
                                hasUpdatesOverride = false,
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithContentDescription("About and settings").performClick()
        compose.onNodeWithTag(SETTINGS_ROOT_TAG).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onAllNodesWithText("Themes").assertCountEquals(0)
        compose.onNodeWithText("About").performClick()
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
    }

    @Test fun pageAvailabilityAndKeywordMatchingCoverAllUnifiedSections() {
        val noLauncher = SettingsPage.available(hasLauncher = false, hasUpdates = false)
        assertTrue(noLauncher.none { it.launcherOnly })
        assertFalse(SettingsPage.Updates in noLauncher)
        assertTrue(SettingsPage.About in noLauncher)
        assertTrue(SettingsPage.WhatsNew in noLauncher)
        assertTrue(SettingsPage.Permissions in noLauncher)
        assertTrue(SettingsPage.Crashes in noLauncher)
        assertTrue(SettingsPage.Notices in noLauncher)
        assertTrue(SettingsPage.General in noLauncher)

        // Searching within no-launcher pages never surfaces launcher-only pages.
        assertTrue(SettingsPage.matching("wallpaper", noLauncher).isEmpty())
        assertTrue(SettingsPage.matching("gesture", noLauncher).isEmpty())

        // Required keywords match the right sections.
        assertTrue(SettingsPage.About in SettingsPage.matching("version"))
        assertTrue(SettingsPage.WhatsNew in SettingsPage.matching("changelog"))
        assertTrue(SettingsPage.Crashes in SettingsPage.matching("crash"))
        assertTrue(SettingsPage.Notices in SettingsPage.matching("licence"))
        assertTrue(SettingsPage.Notices in SettingsPage.matching("license"))
        assertTrue(SettingsPage.Permissions in SettingsPage.matching("permissions"))
        assertTrue(SettingsPage.Updates in SettingsPage.matching("update"))
        assertTrue(SettingsPage.General in SettingsPage.matching("habits"))
        assertTrue(SettingsPage.General in SettingsPage.matching("bottom bar"))
        assertTrue(SettingsPage.General in SettingsPage.matching("local ai"))
    }
}
