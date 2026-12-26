package app.ultimate.launcher

import android.content.Context
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.mesh.DeviceFling
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Always-run behavioural tests for the launcher home screen and settings studio:
 * long letter scrolling, full search list, app hold menu, Look Studio draft/Apply/Undo/Discard, and icon-only favourites.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class LauncherSettingsBehaviourTest {
    @get:Rule val compose = createComposeRule()

    @Before fun clearLockPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("you_lock", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun cleanup() {
        clearLockPrefs()
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        DeviceFling.provider = null
        Snapshot.sendApplyNotifications()
    }

    private fun show(apps: List<String>, favs: List<String> = emptyList()): LauncherRepo {
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext())
        repo.seed(apps.map { HomeApp(it.lowercase(), it) }, favs.map { it.lowercase() })
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        compose.mainClock.advanceTimeBy(1_500)
        return repo
    }

    private fun drag(node: SemanticsNodeInteraction, from: Offset, to: Offset, steps: Int = 24, release: Boolean = true) {
        node.performTouchInput { down(from) }
        frames(2)
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            node.performTouchInput { moveTo(Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)) }
            frames(1)
        }
        if (release) {
            node.performTouchInput { up() }
            frames(2)
        }
    }

    private fun frames(n: Int) = repeat(n) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
    }

    private fun waitUntilDisplayed(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            frames(1)
            runCatching { compose.onNodeWithText(text).assertIsDisplayed() }.isSuccess
        }
    }

    @Test fun aLetterWithManyAppsScrollsInsteadOfOpeningSearch() {
        show(listOf("Alpha", "Zed") + (1..24).map { "Mapper %02d".format(it) })
        val rail = compose.onNodeWithContentDescription("Letter rail: slide to find an app")
        rail.performTouchInput { down(Offset(width * 0.85f, height * 0.40f)) }
        for (i in 1..6) {
            frames(1)
            rail.performTouchInput { moveTo(Offset(width * 0.85f, height * (0.40f + 0.10f * i / 6f))) }
        }
        frames(12)
        rail.performTouchInput { up() }
        waitUntilDisplayed("Mapper 01")
        compose.onNodeWithText("Mapper 01").assertIsDisplayed()
        compose.onNodeWithText("Mapper 24").assertIsNotDisplayed()
        val row = compose.onNodeWithText("Mapper 05")
        var from = Offset.Zero
        row.performTouchInput { from = center }
        // A long swipe: the list sits between the clock and the dock, so it is shorter and has further to scroll.
        drag(row, from, Offset(from.x, from.y - 1_200f), steps = 10)
        drag(compose.onRoot(), Offset(300f, 1_500f), Offset(300f, 300f), steps = 10)
        waitUntilDisplayed("Mapper 24")
        compose.onNodeWithText("Mapper 24").assertIsDisplayed()
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).assertCountEquals(0)
    }

    @Test fun searchListsEveryApp() {
        val repo = show((1..120).map { "App %03d".format(it) })
        repo.update { it.copy(swipeUp = GestureAction.Search) }; frames(4)
        drag(compose.onRoot(), Offset(300f, 1_600f), Offset(300f, 500f), steps = 10)   // from above the dock: a swipe on it only grows the dock
        frames(40)
        compose.mainClock.autoAdvance = true
        compose.onAllNodes(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(hasText("App 120"))
        frames(10)
        compose.onNodeWithText("App 120").assertIsDisplayed()
    }

    @Test fun swipingDownBringsTheShadeAndAPushUpTakesItAway() {
        val repo = show(listOf("Mail", "Maps"))
        drag(compose.onRoot(), Offset(300f, 500f), Offset(300f, 1_700f), steps = 10); frames(40)
        compose.onAllNodes(hasText("Bluetooth")).assertCountEquals(0)
        repo.update { it.copy(swipeDown = GestureAction.Shade) }; frames(4)
        drag(compose.onRoot(), Offset(300f, 500f), Offset(300f, 1_700f), steps = 10); frames(60)
        compose.onNodeWithText("Bluetooth").assertIsDisplayed()
        drag(compose.onRoot(), Offset(300f, 1_700f), Offset(300f, 300f), steps = 10); frames(60)
        compose.onAllNodes(hasText("Bluetooth")).assertCountEquals(0)
    }

    @Test fun holdingAnAppOpensTheMenuWithFavourites() {
        DeviceFling.provider = object : DeviceFling.Provider {
            override fun targets() = listOf(DeviceFling.Target("a", "Galaxy Z Flip6", "fold", near = true))
            override suspend fun app(targetId: String, pkg: String, label: String): String? = null
            override suspend fun text(targetId: String, text: String): String? = null
            override suspend fun file(targetId: String, name: String, mime: String, bytes: ByteArray, progress: (Float) -> Unit): String? = null
        }
        show(listOf("Gmail", "Photos", "Phone", "Maps"), favs = listOf("Photos"))
        val row = compose.onNodeWithText("Photos")
        row.performTouchInput { down(center) }
        frames(40)
        row.performTouchInput { up() }
        frames(30)
        compose.onNodeWithText("Remove from favourites").assertExists()
        compose.onNodeWithText("Send to Galaxy Z Flip6").assertExists()
    }

    @Test fun settingsChangeTheLauncherOnlyAfterApply() {
        val repo = show(listOf("Gmail", "Photos", "Phone", "Maps", "Chrome"), favs = listOf("Gmail", "Photos"))
        compose.onNodeWithContentDescription("Launcher settings").performClick()
        frames(30)
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("System settings").assertIsDisplayed()

        // Pick a colour on Themes: stays in the preview draft until Apply is tapped.
        compose.onNodeWithText("Themes").performClick(); frames(10)
        compose.onNodeWithContentDescription("Sunset").performClick(); frames(10)
        assertEquals(Accent.Aurora, repo.settings.value.accent)
        compose.onNodeWithText("Apply").assertIsDisplayed()

        // Move to Wallpaper and pick Black: still unapplied while navigating across pages.
        compose.onNodeWithContentDescription("Back to settings").performClick(); frames(10)
        compose.onNodeWithText("Wallpaper").performClick(); frames(10)
        compose.onNodeWithText("Black").performClick(); frames(5)
        assertEquals(Accent.Aurora, repo.settings.value.accent)
        assertEquals(Backdrop.Galaxy, repo.settings.value.backdrop)

        // Move to Home screen and pick 12-hour: still unapplied until Apply.
        compose.onNodeWithContentDescription("Back to settings").performClick(); frames(10)
        compose.onNodeWithText("Home screen").performClick(); frames(10)
        compose.onNodeWithText("12-hour").performClick(); frames(5)
        assertEquals(ClockStyle.System, repo.settings.value.clock)

        // Tapping Apply commits the entire draft to the launcher.
        compose.onNodeWithText("Apply").performClick(); frames(10)
        assertEquals(Accent.Sunset, repo.settings.value.accent)
        assertEquals(Backdrop.Black, repo.settings.value.backdrop)
        assertEquals(ClockStyle.H12, repo.settings.value.clock)

        compose.onNodeWithContentDescription("Back to settings").performClick(); frames(10)
        compose.onNodeWithContentDescription("Close settings").performClick(); frames(30)
        compose.onNodeWithText("Settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Launcher settings").assertExists()
    }

    @Test fun settingsUndoAndDiscardLeaveLauncherUnchanged() {
        val repo = show(listOf("Gmail", "Photos", "Phone", "Maps", "Chrome"), favs = listOf("Gmail", "Photos"))
        compose.onNodeWithContentDescription("Launcher settings").performClick(); frames(30)

        // Undo clears pending changes without mutating the saved settings.
        compose.onNodeWithText("Themes").performClick(); frames(10)
        compose.onNodeWithContentDescription("Sunset").performClick(); frames(10)
        assertEquals(Accent.Aurora, repo.settings.value.accent)
        compose.onNodeWithText("Undo").performClick(); frames(10)
        assertEquals(Accent.Aurora, repo.settings.value.accent)
        compose.onNodeWithText("Applied \u2713").assertIsDisplayed()

        // Closing settings with pending changes prompts to Apply or Discard; Discard keeps original settings.
        compose.onNodeWithContentDescription("Sunset").performClick(); frames(10)
        assertEquals(Accent.Aurora, repo.settings.value.accent)
        compose.onNodeWithContentDescription("Back to settings").performClick(); frames(10)
        compose.onNodeWithContentDescription("Close settings").performClick(); frames(10)
        compose.onNodeWithText("Apply your changes?").assertIsDisplayed()
        compose.onNodeWithText("Discard").performClick(); frames(20)
        assertEquals(Accent.Aurora, repo.settings.value.accent)
        compose.onNodeWithText("Settings").assertDoesNotExist()
    }

    @Test fun favouritesCanBeIconsOnly() {
        val repo = show(listOf("Gmail", "Photos", "Phone", "Maps", "Chrome"), favs = listOf("Gmail", "Photos", "Phone", "Maps"))
        repo.update { it.copy(dockLabels = false, dockIcons = IconSize.Large) }
        frames(20)
        compose.onAllNodesWithText("Gmail").assertCountEquals(0)
        compose.onNodeWithContentDescription("Gmail").assertExists()
    }
}
