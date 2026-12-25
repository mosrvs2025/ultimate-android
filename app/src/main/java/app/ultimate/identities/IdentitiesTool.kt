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

/** On-device environment identities (Home, Work, Car, Gym, Sleeping, Walking, custom places). */
class IdentitiesTool(private val manager: IdentityManager) : Tool {
    override val id = "identities"
    override val title = "Places"
    override val tagline = "Knows if you're home, at work or in the car, and does what you want there"
    override val icon = Icons.Rounded.Radar
    override val acceptedMimePrefixes = emptyList<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _headline = MutableStateFlow("Off")
    override val headline: StateFlow<String> = _headline.asStateFlow()
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()

    init {
        scope.launch {
            manager.state.collect { s ->
                _headline.value = when {
                    !s.config.enabled -> "Off"
                    s.decision.identity.kind == IdentityKind.Unknown -> "I don't know this place yet"
                    else -> HereTalk.title(s.decision)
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
