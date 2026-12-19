package app.ultimate

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ultimate.core.ToolLaunch
import app.ultimate.home.YouTarget
import app.ultimate.search.PaletteMath
import app.ultimate.search.PaletteSources
import kotlinx.coroutines.runBlocking
import app.ultimate.launcher.CardData
import app.ultimate.launcher.HomeCard
import app.ultimate.launcher.HomeCardView
import app.ultimate.launcher.YouGlance
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.ultimate.core.UltimateTheme
import app.ultimate.home.Route
import app.ultimate.home.UltimateRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** System Back from a tool goes back to Home (it used to leave the app from tools without their own Back). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class BackNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun lockedCardAndDirectRouteHideValuesUntilUnlockAndBackRestoresLibrary() {
        val app = compose.activity.application as UltimateApp
        val you = app.tools.firstOrNull { it.id == YouTarget.TOOL_ID } ?: return
        // Exercise reduced motion so Chakra's continuous frame clock can idle under Espresso.
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        app.getSharedPreferences("whats_new", 0).edit().putString("seen", BuildConfig.VERSION_NAME).apply()
        app.youLock.setEnabled(true)
        app.shell.showLibrary()
        compose.setContent {
            UltimateTheme {
                if (app.shell.route.collectAsState().value == Route.Library) {
                    HomeCardView(HomeCard.You, CardData(you = YouGlance(5, 2)), 0L) { id, source ->
                        assertEquals(you.id, id)
                        app.shell.open(you, ToolLaunch(source = source))
                    }
                } else UltimateRoot(app)
            }
        }
        compose.onNodeWithText("Unlock You").assertExists()
        compose.onNodeWithText("5 check-ins", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Chakra").performClick()
        compose.onNodeWithText("You is locked").assertExists()
        compose.onNodeWithText("Seven centers · Today").assertDoesNotExist()
        assertEquals("chakra", (app.shell.route.value as Route.InTool).launch.source)
        compose.runOnIdle { app.youLock.onAuthenticated() }
        compose.onNodeWithText("Seven centers · Today").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(Route.Library, app.shell.route.value)
    }

    @Test fun paletteOpensTheRequestedDestinationWithoutARecordFilter() {
        val app = compose.activity.application as UltimateApp
        assumeTrue(app.tools.any { it.id == YouTarget.TOOL_ID } && app.tools.any { it.id == "tune" })
        val palette = PaletteSources(app)
        for ((query, id, source) in listOf(
            Triple("energy centers", "timeline", "chakra"),
            Triple("journal", "timeline", "today"),
            Triple("battery", "tune", null),
        )) {
            val hits = runBlocking { palette.search(query) }
            val top = requireNotNull(PaletteMath.arrange(hits).first) { query }
            compose.runOnUiThread { top.run() }
            val route = app.shell.route.value as Route.InTool
            assertEquals(query, id, route.tool.id)
            assertEquals(query, source, route.launch.source)
            assertEquals(query, null, route.launch.query)
        }
    }

    @Test fun backFromYouReturnsHome() {
        val app = compose.activity.application as UltimateApp
        val you = app.tools.firstOrNull { it.id == "timeline" }
        assumeTrue(you != null)
        compose.setContent { UltimateTheme { UltimateRoot(app) } }
        compose.runOnUiThread { app.shell.showHome(); app.shell.open(you!!) }
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(Route.Home, app.shell.route.value)
        assertFalse(compose.activity.isFinishing)
    }
}
