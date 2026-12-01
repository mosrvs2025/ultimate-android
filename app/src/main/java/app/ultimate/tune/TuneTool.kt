package app.ultimate.tune

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.relativeTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Unrooted speed, battery, display, storage, and thermal coach. */
class TuneTool(private val manager: TuneManager) : Tool {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    override val id = "tune"
    override val title = "Tune"
    override val tagline = "Battery timeline, heat, display & usage coach — no root"
    override val icon = Icons.Rounded.Tune
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = manager.lastScore.map { last ->
        last?.let { (score, at) ->
            "$score/100 · ${TuneEngine.verdict(score).substringBefore(',')} · ${relativeTime(at)}"
        } ?: "Battery timeline, drain & settings coach"
    }.stateIn(scope, SharingStarted.Eagerly, "Battery timeline, drain & settings coach")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = manager.refresh()
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = TuneScreen(manager, onExit)
}
