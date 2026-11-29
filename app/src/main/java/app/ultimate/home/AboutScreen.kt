package app.ultimate.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import app.ultimate.UltimateApp
import app.ultimate.launcher.HomeActivity
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LauncherSettingsSheet
import app.ultimate.launcher.LookStudio
import app.ultimate.launcher.PendingCloseDialog
import app.ultimate.launcher.SettingsBack
import app.ultimate.launcher.SettingsPage

/**
 * The one Settings screen, opened from inside Ultimate: the settings button on Home and the info button of a single-tool edition
 * ([app.ultimate.core.ShellNav.openAbout]) both call [Shell.showAbout], and [UltimateRoot] draws this over whatever is open. It is the same
 * [LauncherSettingsSheet] the home screen's gear opens, on the same settings (one [LauncherRepo] for the whole app), and it lands on the
 * About page. Back goes from a page to the list of pages, and from the list back to the tool or Home it was opened over.
 */
@Composable
fun AboutScreen(app: UltimateApp, onClose: () -> Unit) = AppSettings(app, SettingsPage.About, onClose)

/** The same as [AboutScreen]; kept for the screenshots that draw it on its own. */
@Composable
internal fun AboutContent(app: UltimateApp, onClose: () -> Unit) = AppSettings(app, SettingsPage.About, onClose)

/**
 * Settings opened from inside the app, starting on [start] (null for the list of pages). [launcher] says whether this edition has the
 * home screen (the single-tool editions don't, and their Settings leaves its pages out). Owns the page, the draft of unapplied looks and
 * the one Back handler, as the home screen does when it opens settings itself.
 */
@Composable
internal fun AppSettings(app: UltimateApp, start: SettingsPage?, onClose: () -> Unit, launcher: Boolean = remember { HomeActivity.inThisEdition(app) }) {
    val repo = remember { LauncherRepo.shared(app) }
    LaunchedEffect(launcher) { if (launcher && repo.apps.value.isEmpty()) runCatching { repo.load() } }
    val apps by repo.apps.collectAsState()
    val own by repo.settings.collectAsState()
    var page by rememberSaveable { mutableStateOf(start) }
    var draft by remember { mutableStateOf<LauncherSettings?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    fun leave(next: SettingsBack.State) {
        if (next.open) { page = next.page; return }
        if (LookStudio.pending(draft, own)) confirmClose = true else onClose()
    }
    BackHandler { leave(SettingsBack.next(SettingsBack.State(true, page))) }
    // Drawn over the app: the box takes every touch that lands on it, so nothing underneath can be tapped through it.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
        LauncherSettingsSheet(repo, apps, own, page, onPage = { page = it }, onClose = { leave(SettingsBack.State(false, null)) },
            draft = draft, onDraft = { draft = it }, launcher = launcher, canPeek = false)
    }
    if (confirmClose) PendingCloseDialog(
        onApply = { draft?.let { d -> repo.update { LookStudio.commit(d, it) } }; draft = null; confirmClose = false; onClose() },
        onDiscard = { draft = null; confirmClose = false; onClose() },
        onDismiss = { confirmClose = false },
    )
}
