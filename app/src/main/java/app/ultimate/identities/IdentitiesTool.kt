package app.ultimate.identities

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.runtime.Composable
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** On-device environment identities (Home, Work, Car, Gym, Sleeping, Walking, custom places). */
class IdentitiesTool(private val manager: IdentityManager) : Tool {
    override val id = "identities"
    override val title = "Identities"
    override val tagline = "On-device environment identities from your sensors"
    override val icon = Icons.Rounded.Radar
    override val acceptedMimePrefixes = emptyList<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _headline = MutableStateFlow("Off · opt-in on-device sensing")
    override val headline: StateFlow<String> = _headline.asStateFlow()
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()

    init {
        scope.launch {
            manager.state.collect { s ->
                _headline.value = when {
                    !s.config.enabled -> "Off · opt-in on-device sensing"
                    s.decision.identity.kind == IdentityKind.Unknown -> "Unknown · ${s.places.size} learned place${if (s.places.size == 1) "" else "s"}"
                    else -> "${s.decision.identity.label} (${(s.decision.confidence * 100.0).roundToInt()}%) · on-device"
                }
            }
        }
    }

    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = manager.refreshNow()

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = IdentitiesScreen(manager, onExit)
}
