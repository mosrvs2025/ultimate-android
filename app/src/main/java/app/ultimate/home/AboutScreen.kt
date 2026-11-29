package app.ultimate.home

import androidx.compose.runtime.Composable
import app.ultimate.UltimateApp
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LauncherSettingsSheet
import app.ultimate.launcher.SettingsPage
import app.ultimate.launcher.UnifiedSettingsHost
import app.ultimate.launcher.hasLauncherEdition

/**
 * Unified Settings entry point, kept under the [AboutScreen] name for callers and smoke tests.
 * Renders the exact same canonical [UnifiedSettingsHost] / [LauncherSettingsSheet] composable as the launcher settings.
 */
@Composable
fun AboutScreen(app: UltimateApp, onClose: () -> Unit, initialPage: SettingsPage? = SettingsPage.About) {
    UnifiedSettingsHost(app = app, onClose = onClose, initialPage = initialPage)
}

/** The unified Settings screen opened directly on the About section (used by screenshot tests). */
@Composable
internal fun AboutContent(app: UltimateApp, onClose: () -> Unit) {
    val hasLauncher = hasLauncherEdition(app)
    LauncherSettingsSheet(
        repo = if (hasLauncher) app.launcherRepo else null,
        allApps = emptyList(),
        s = if (hasLauncher) app.launcherRepo.settings.value else LauncherSettings(),
        page = SettingsPage.About,
        onPage = { if (it == null) onClose() },
        onClose = onClose,
        app = app,
        hasLauncher = hasLauncher,
        canPeek = false,
    )
}
