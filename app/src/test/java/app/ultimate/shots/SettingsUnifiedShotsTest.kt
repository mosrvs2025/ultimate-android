package app.ultimate.shots

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.home.AppSettings
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LookPreset
import app.ultimate.launcher.Looks
import app.ultimate.launcher.SettingsPage
import app.ultimate.launcher.SettingsTags
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The one Settings screen on a Fold's outer screen: the list of pages (in the Pulse and Paper looks), the About and What's new pages,
 * the search box finding the app's pages, and the list as an edition without the launcher has it. Renderings, not photos.
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class SettingsUnifiedShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private fun shot(name: String, look: LookPreset, page: SettingsPage?, launcher: Boolean = true, typed: String? = null) {
        assumeTrue(dir != null)
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val repo = LauncherRepo.shared(app)
        val apps = listOf("Gmail", "Phone", "Photos", "Maps", "Spotify", "YouTube", "Chrome", "Messages", "Camera", "Clock", "Notes").map { HomeApp(it.lowercase(), it) }
        repo.seed(apps, listOf("gmail", "phone", "photos", "maps", "spotify"))
        repo.update { look.apply(it) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { AppSettings(app, page, onClose = {}, launcher = launcher) } }
        compose.mainClock.advanceTimeBy(1_500)
        if (typed != null) { compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(SettingsTags.SEARCH))).performTextInput(typed); compose.mainClock.advanceTimeBy(600) }
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    @Test fun hubPulse() = shot("settings-unified-hub-pulse", Looks.pulse, null)
    @Test fun aboutPulse() = shot("settings-unified-about-pulse", Looks.pulse, SettingsPage.About)
    @Test fun whatsNewPulse() = shot("settings-unified-whatsnew-pulse", Looks.pulse, SettingsPage.WhatsNew)
    @Test fun searchPulse() = shot("settings-unified-search-pulse", Looks.pulse, null, typed = "update")
    @Test fun hubPaper() = shot("settings-unified-hub-paper", Looks.paper, null)
    @Test fun noLauncherPulse() = shot("settings-unified-no-launcher-pulse", Looks.pulse, null, launcher = false)
}
