package app.ultimate.home

import androidx.compose.runtime.Composable
import app.ultimate.UltimateApp
import app.ultimate.launcher.SettingsPage
import app.ultimate.launcher.UnifiedSettingsHost

/** Unified Settings screen (launcher + app preferences, permissions, updates, changelog, crashes, about and notices). */
@Composable
fun AboutScreen(app: UltimateApp, onClose: () -> Unit) {
    UnifiedSettingsHost(app = app, onClose = onClose)
}

/** The About section of the unified Settings screen, drawn directly (used by screenshot tests). */
@Composable
internal fun AboutContent(app: UltimateApp, onClose: () -> Unit) {
    UnifiedSettingsHost(app = app, onClose = onClose, initialPage = SettingsPage.About)
}
