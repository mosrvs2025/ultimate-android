package app.ultimate.launcher

import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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
import app.ultimate.home.AboutInfo
import app.ultimate.home.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

/**
 * Robolectric verification for the Settings follow-up: live status lines on the Settings hub (reached by backing out of
 * About from the in-app entry, and opened directly) and the About page (fact rows, non-duplicated device
 * name, Privacy below them, and side-by-side Copy details / Usage report actions).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class SettingsFollowupTest {
    @get:Rule val compose: ComposeTestRule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()

    @Before fun resetCrashes() {
        app.insights.clearCrashes()
    }

    @After fun cleanup() {
        app.insights.clearCrashes()
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun frames(n: Int = 20) = repeat(n) { compose.mainClock.advanceTimeByFrame() }
    private fun settle() { Snapshot.sendApplyNotifications(); Shadows.shadowOf(Looper.getMainLooper()).idle(); frames(30) }

    private fun inSettings(text: String) = hasText(text) and !hasSetTextAction() and hasAnyAncestor(hasTestTag(SettingsTags.ROOT))
    /** The page only holds what is near the screen, and the clock is stopped: scroll a little, move the clock, look again. */
    private fun downTo(text: String) {
        var n = 0
        while (compose.onAllNodes(inSettings(text)).fetchSemanticsNodes().isEmpty()) {
            assertTrue("not on the page: $text", n++ < 60)
            compose.onNode(hasScrollAction() and hasTestTag(SettingsTags.PAGE)).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 700f) }; settle(); frames(20)
        }
    }
    private fun searchBox() = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(SettingsTags.SEARCH)))

    private fun hasTextMatching(pattern: Regex): SemanticsMatcher = SemanticsMatcher("text matches ${pattern.pattern}") { node ->
        node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { pattern.matches(it.text) }
    }

    @Test fun settingsHubShowsLiveStatusLinesAfterBackingFromAbout() {
        compose.mainClock.autoAdvance = false
        val edition = AboutInfo.editionName(BuildConfig.FLAVOR)
        val expectedDevice = AboutInfo.deviceLine(Build.MANUFACTURER, Build.MODEL)
        val expectedAppLine = hubSubtitle(
            SettingsPage.App,
            edition,
            BuildConfig.VERSION_NAME,
            hasLocalAi = app.localAi != null,
            multiTool = app.tools.size > 1,
            setupGranted = 0,
            setupTotal = 0,
            updateVersion = null,
            crashCount = 0,
        )

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { UltimateTheme { AppSettings(app, SettingsPage.About, onClose = {}) } } }
            settle()

            // In-app entry lands on About: the version and its buttons, then what's new, then this phone and Privacy.
            compose.onNodeWithTag(SettingsTags.TITLE).assertTextEquals("What's new & version")
            for (t in listOf("Version ${BuildConfig.VERSION_NAME}", "Copy details", "Report for Claude", "New in ${BuildConfig.VERSION_NAME}")) compose.onNode(inSettings(t)).assertExists()
            for (t in listOf("Device", expectedDevice, "System", "Internet permission", "Privacy")) downTo(t)
            compose.onNode(inSettings("robolectric robolectric")).assertDoesNotExist()

            // Press Back from About to open the unified Settings hub.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            settle()
            compose.onNodeWithTag(SettingsTags.TITLE).assertTextEquals("Settings")

            // Use the hub search box to surface each app page row without scrolling over LookHero's live preview animation.
            val search = searchBox()

            // Permissions & setup live status line matching "{granted} of {total} allowed on this phone".
            search.performTextClearance(); search.performTextInput("permissions"); frames(10)
            compose.onNode(inSettings("Permissions & setup")).assertExists()
            compose.onNode(hasTextMatching(Regex("\\d+ of \\d+ allowed on this phone")) and hasAnyAncestor(hasTestTag(SettingsTags.ROOT))).assertExists()

            // Crashes & reports live status line when no crashes exist.
            search.performTextClearance(); search.performTextInput("crash"); frames(10)
            compose.onNode(inSettings("Crashes & reports")).assertExists()
            compose.onNode(inSettings("No crashes · usage report")).assertExists()

            // About live status line containing edition name, VERSION_NAME, and "device and privacy".
            search.performTextClearance(); search.performTextInput("about"); frames(10)
            compose.onNode(inSettings("What's new & version")).assertExists()
            compose.onNode(inSettings("$edition ${BuildConfig.VERSION_NAME} · try new things, history")).assertExists()

            // What's new live status line.
            search.performTextClearance(); search.performTextInput("changelog"); frames(10)
            compose.onNode(inSettings("What's new & version")).assertExists()

            // App and AI live status line.
            search.performTextClearance(); search.performTextInput("habits"); frames(10)
            compose.onNode(inSettings("App and AI")).assertExists()
            compose.onNode(inSettings(expectedAppLine)).assertExists()
        }
    }

    @Test fun settingsHubOpenedDirectlyShowsLiveLinesAndCrashCountAndAboutOpensReport() {
        compose.mainClock.autoAdvance = false
        val edition = AboutInfo.editionName(BuildConfig.FLAVOR)
        val crashFile = File(app.filesDir, "crashes.json")
        val twoCrashes = JSONArray().apply {
            repeat(2) { i ->
                put(JSONObject().put("at", 1_700_000_000_000L + i).put("version", BuildConfig.VERSION_NAME).put("type", "java.lang.IllegalStateException").put("message", "boom $i").put("frames", JSONArray()))
            }
        }
        crashFile.writeText(twoCrashes.toString())

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { UltimateTheme { AppSettings(app, null, onClose = {}, launcher = false) } } }
            settle()

            val list = compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag(SettingsTags.ROOT)))
            list.performScrollToNode(hasText("What's new & version")); frames(5)
            compose.onNode(inSettings("$edition ${BuildConfig.VERSION_NAME} · try new things, history")).assertExists()

            list.performScrollToNode(hasText("Permissions & setup")); frames(5)
            compose.onNode(hasTextMatching(Regex("\\d+ of \\d+ allowed on this phone")) and hasAnyAncestor(hasTestTag(SettingsTags.ROOT))).assertExists()

            list.performScrollToNode(hasText("Crashes & reports")); frames(5)
            compose.onNode(inSettings("2 recent · usage report")).assertExists()

            // Open About from the hub and tap Usage report to verify the report dialog opens.
            list.performScrollToNode(hasText("What's new & version")); frames(5)
            compose.onNode(inSettings("What's new & version")).performClick(); settle()
            compose.onNode(inSettings("Report for Claude")).performClick(); settle()
            compose.onNode(hasText("Help shape Ultimate")).assertExists()
        }
    }
}
