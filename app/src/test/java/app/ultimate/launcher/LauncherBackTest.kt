package app.ultimate.launcher

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * End-to-end system Back behaviour in [HomeActivity] and [LauncherHome]:
 * - Back from a settings page returns to the settings list.
 * - Back from the settings list closes settings and returns to the home screen.
 * - Back on the bare home screen keeps the user on home (does not finish the activity).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = app.ultimate.UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class LauncherBackTest {
    val compose = createAndroidComposeRule<HomeActivity>()

    /** The single-tool editions (Squeeze, Audio, Studio, ...) have no launcher: their manifests do not declare [HomeActivity]. */
    private val hasLauncher = object : org.junit.rules.TestRule {
        override fun apply(base: org.junit.runners.model.Statement, d: org.junit.runner.Description) = object : org.junit.runners.model.Statement() {
            override fun evaluate() {
                val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
                val home = android.content.Intent().setClassName(ctx.packageName, HomeActivity::class.java.name)
                org.junit.Assume.assumeTrue("no launcher in this edition", ctx.packageManager.resolveActivity(home, 0) != null)
                base.evaluate()
            }
        }
    }

    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(hasLauncher).around(compose)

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

    @Test fun backWalksOutOfSettingsOneStepAtATimeAndStaysOnHome() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        frames(10)

        // Open launcher settings from the home screen gear, then open a settings page.
        compose.onNodeWithContentDescription("Launcher settings").performClick(); frames(30)
        compose.onNodeWithText("Launcher settings").assertExists()
        compose.onNodeWithText("Themes").performClick(); frames(30)
        compose.onNodeWithText("Launcher settings").assertDoesNotExist()
        compose.onNodeWithText("Themes").assertExists()

        // First Back: settings page -> settings list.
        pressSystemBack()
        compose.onNodeWithText("Launcher settings").assertExists()
        assertFalse("Back from a settings page must not finish HomeActivity", compose.activity.isFinishing)

        // Second Back: settings list -> home screen.
        pressSystemBack()
        compose.onNodeWithText("Launcher settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Launcher settings").assertExists()
        assertFalse("Back from settings list must not finish HomeActivity", compose.activity.isFinishing)

        // Third Back on bare home screen: stays on home, does not finish the activity.
        pressSystemBack()
        compose.onNodeWithContentDescription("Launcher settings").assertExists()
        assertFalse("Back on bare home screen must keep you on home", compose.activity.isFinishing)
    }

    @Test fun backOnBareHomeScreenKeepsYouOnHome() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        frames(10)

        compose.onNodeWithContentDescription("Launcher settings").assertExists()
        pressSystemBack()
        pressSystemBack()
        compose.onNodeWithContentDescription("Launcher settings").assertExists()
        assertFalse("Back on the home screen must not close HomeActivity", compose.activity.isFinishing)
    }
}
