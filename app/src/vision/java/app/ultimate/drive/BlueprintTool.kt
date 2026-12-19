package app.ultimate.drive

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.flow.MutableStateFlow

/** Sensitive sessions are deliberately excluded from the general media library. */
@androidx.annotation.Keep
class BlueprintTool(@Suppress("UNUSED_PARAMETER") app: UltimateApp) : Tool {
    override val id = "blueprint"
    override val title = "Blueprint"
    override val tagline = "Capture a photo, video or moment with a private sensor timeline"
    override val icon = Icons.Rounded.Camera
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Photo · video · signals")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        Box(Modifier.fillMaxSize().systemBarsPadding()) { BlueprintScreen(onExit) }
    }
}
