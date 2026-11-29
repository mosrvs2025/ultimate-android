package app.ultimate.shots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LauncherSettingsSheet
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.launcher.Looks
import app.ultimate.launcher.SettingsPage
import app.ultimate.launcher.WallpaperInk
import app.ultimate.launcher.tokens
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Roborazzi renderings for unified Settings (2.45.0):
 * hub in Pulse and Paper looks, About section, What's new section, hub search matching new sections,
 * and no-launcher single-tool edition view. Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class SettingsUnifiedShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    @After fun cleanup() {
        WallpaperInk.backdropLight(false)
        WallpaperInk.set(emptyList())
        Snapshot.sendApplyNotifications()
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        val out = dir!!.apply { mkdirs() }.resolve("$name.png")
        compose.onRoot().captureRoboImage(
            out.path,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
            ),
        )
    }

    private fun render(
        name: String,
        page: SettingsPage?,
        look: LookTokens,
        settings: LauncherSettings,
        hasLauncher: Boolean = true,
        hasUpdates: Boolean = hasLauncher,
        initialQuery: String = "",
    ) {
        assumeTrue(dir != null)
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        Shadows.shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).apply {
            firstInstallTime = System.currentTimeMillis() - 10 * 86_400_000L
            lastUpdateTime = System.currentTimeMillis() - 86_400_000L
        }
        val apps = listOf("Gmail", "Phone", "Photos", "Maps", "Spotify", "YouTube", "Chrome", "Messages", "Camera", "Clock", "Notes")
            .map { HomeApp(it.lowercase(), it) }
        val repo = if (hasLauncher) {
            LauncherRepo(app).apply {
                seed(apps, listOf("gmail", "phone", "photos", "maps", "spotify"))
                update { settings }
            }
        } else {
            null
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            UltimateTheme {
                CompositionLocalProvider(LocalLook provides look) {
                    LauncherSettingsSheet(
                        repo = repo,
                        allApps = if (hasLauncher) apps else emptyList(),
                        s = settings,
                        page = page,
                        onPage = {},
                        onClose = {},
                        app = app,
                        hasLauncher = hasLauncher,
                        hasUpdates = hasUpdates,
                        initialQuery = initialQuery,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        repeat(10) { compose.mainClock.advanceTimeByFrame() }
        save(name)
    }

    @Test fun settingsUnifiedHubPulse() {
        val pulse = Looks.pulse.apply(LauncherSettings())
        render("settings-unified-hub-pulse", page = null, look = LookTokens.Pulse, settings = pulse)
    }

    @Test fun settingsUnifiedAboutPulse() {
        val pulse = Looks.pulse.apply(LauncherSettings())
        render("settings-unified-about-pulse", page = SettingsPage.About, look = LookTokens.Pulse, settings = pulse)
    }

    @Test fun settingsUnifiedWhatsNewPulse() {
        val pulse = Looks.pulse.apply(LauncherSettings())
        render("settings-unified-whatsnew-pulse", page = SettingsPage.WhatsNew, look = LookTokens.Pulse, settings = pulse)
    }

    @Test fun settingsUnifiedSearchPulse() {
        val pulse = Looks.pulse.apply(LauncherSettings())
        render("settings-unified-search-pulse", page = null, look = LookTokens.Pulse, settings = pulse, initialQuery = "version")
    }

    @Test fun settingsUnifiedHubPaper() {
        val paper = Looks.paper.apply(LauncherSettings())
        render("settings-unified-hub-paper", page = null, look = paper.tokens(), settings = paper)
    }

    @Test fun settingsUnifiedNoLauncherPulse() {
        val pulse = Looks.pulse.apply(LauncherSettings())
        render(
            "settings-unified-no-launcher-pulse",
            page = null,
            look = LookTokens.Pulse,
            settings = pulse,
            hasLauncher = false,
            hasUpdates = false,
        )
    }
}
