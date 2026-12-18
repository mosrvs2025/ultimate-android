package app.ultimate.audio.edit

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.audio.engine.AudioEntry
import app.ultimate.core.LibraryItem
import app.ultimate.core.Thumb
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.formatBytes
import app.ultimate.core.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Trim, cut, fade and level any audio file (or a video's sound), saving the result as a new file. */
class AudioEditorTool(private val app: UltimateApp) : Tool {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val controller by lazy { EditorController(app) }
    private val store get() = app.audioStore

    override val id = "audioedit"
    override val title = "Audio editor"
    override val tagline = "Trim, cut, fade, make louder and take out pauses, hearing every change"
    override val icon: ImageVector = Icons.Rounded.ContentCut
    override val acceptedMimePrefixes = listOf("audio/")

    override val headline: StateFlow<String> = store.entries.map { list ->
        val n = list.count { it.edited }
        if (n == 0) "Trim, fade, cut pauses" else "$n edit${if (n == 1) "" else "s"} saved"
    }.stateIn(scope, SharingStarted.Eagerly, "Trim, fade, cut pauses")

    override val library: StateFlow<List<LibraryItem>> = store.entries.map { list -> list.filter { it.edited }.map(::toItem) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun toItem(e: AudioEntry) = LibraryItem(
        id = e.id, toolId = id, title = e.displayName,
        subtitle = "Edited · ${e.format.label} · ${formatDuration(e.durationMs)} · ${formatBytes(e.bytes)}",
        createdAt = e.createdAt, bytes = e.bytes, savedBytes = 0, uri = e.uri, thumb = Thumb.Waveform(e.peaks),
        details = listOf("From" to e.sourceName, "Format" to e.format.label, "Duration" to formatDuration(e.durationMs), "Size" to formatBytes(e.bytes)),
        mimeType = e.format.mime,
    )

    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = store.remove(id, deleteFile)
    override fun canRename(item: LibraryItem) = item.uri != null
    override suspend fun rename(id: String, typed: String): Result<String> =
        store.entries.value.firstOrNull { it.id == id }?.let { app.audioManager.rename(it, typed) } ?: Result.failure(IllegalStateException("That result is gone"))
    override suspend fun refresh() = store.refresh()

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val entries by store.entries.collectAsStateWithLifecycle()
        LaunchedEffect(launch) {
            if (!launch.consumed) {
                launch.consumed = true
                when {
                    launch.uris.isNotEmpty() -> controller.open(launch.uris.first())
                    launch.openItemId != null -> controller.openEntry(launch.openItemId)
                }
            }
        }
        EditorScreen(controller, entries, onExit)
    }
}
