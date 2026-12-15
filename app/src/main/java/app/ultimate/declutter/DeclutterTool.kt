package app.ultimate.declutter

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Declutter: one merged cleanup screen combining unused apps (Storage › Apps to drop) and
 * replaceable apps (Pluck › Cleanup) with a review deck, 90-day Kept memory, APK backup and
 * PackageManager-verified uninstalls.
 */
class DeclutterTool(private val app: UltimateApp) : Tool {
    override val id = "declutter"
    override val title = "Declutter"
    override val tagline = "Drop unused apps and ones Ultimate already does"
    override val icon: ImageVector = Icons.Rounded.DeleteSweep
    override val acceptedMimePrefixes: List<String> = emptyList()
    override val headline: StateFlow<String> = MutableStateFlow("Review unused & replaceable apps").asStateFlow()
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()

    /**
     * Review progress lives here, not in Compose `remember`, so it survives leaving Declutter (for example
     * "Try it first" opening another tool) and activity recreation while the process is alive.
     */
    internal val session = DeclutterSession()

    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val pile = when (launch.query?.lowercase()) {
            "pile:notused" -> DeclutterPile.NotUsed
            "pile:replaceable" -> DeclutterPile.Replaceable
            else -> null
        }
        DeclutterScreen(app = app, onExit = onExit, initialPile = pile, session = session)
    }
}

/**
 * In-memory Declutter session: deck, summary, removal queue and the in-flight uninstall prompt.
 * Never persisted to disk, so a process restart can't replay an uninstall.
 */
internal class DeclutterSession {
    val ui = mutableStateOf(DeclutterUiState(loading = true))
    val waitingForBatchBackup = mutableStateOf(false)
    val waitingForSingleBackupPkg = mutableStateOf<String?>(null)
    val activeUninstallPkg = mutableStateOf<String?>(null)
}
