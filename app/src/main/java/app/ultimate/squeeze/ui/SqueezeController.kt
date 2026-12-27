package app.ultimate.squeeze.ui

import android.net.Uri
import app.ultimate.UltimateApp
import app.ultimate.squeeze.engine.CompressionManager
import app.ultimate.squeeze.engine.Probed
import app.ultimate.squeeze.engine.VideoProbe
import app.ultimate.squeeze.model.Plan
import app.ultimate.squeeze.model.Calibration
import app.ultimate.squeeze.model.Planner
import app.ultimate.squeeze.model.Mode
import app.ultimate.squeeze.model.Preset
import app.ultimate.orb.Fresh
import app.ultimate.squeeze.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picked video with its plan under the current settings. [probed].source is null when the file cannot be read. */
data class Entry(val probed: Probed, val plan: Plan?)

/** App-lifetime state for the Squeeze tool. It outlives the screen so a library item can open straight into a detail view. */
class SqueezeController(private val app: UltimateApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager = app.squeezeManager
    val capabilities = app.capabilities

    private val picked = MutableStateFlow<List<Probed>>(emptyList())
    private val probing = MutableStateFlow(0)
    val settings = MutableStateFlow(Settings())
    val queue = manager.state
    private val store = app.squeezeLibrary
    val library = store.entries
    val detailId = MutableStateFlow<String?>(null)
    val isProbing: StateFlow<Boolean> = probing.map { it > 0 }.stateIn(scope, SharingStarted.Eagerly, false)

    /** How this phone's encoder lands against plans, learned from past results, so target sizes come out at the size asked for. */
    val calibration: StateFlow<Double> = library.map { list -> Calibration.factor(list.sortedByDescending { it.createdAt }.map { it.plannedBytes to it.after.sizeBytes }) }
        .stateIn(scope, SharingStarted.Eagerly, 1.0)

    val entries: StateFlow<List<Entry>> = combine(picked, settings, calibration) { list, s, k ->
        list.map { p -> Entry(p, p.source?.let { Planner.plan(it, s, capabilities, k) }) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private var generation = 0
    private val reading = mutableSetOf<Uri>()

    fun add(uris: List<Uri>) {
        val batch = generation
        val fresh = uris.distinct().filter { u -> picked.value.none { it.uri == u } && reading.add(u) }
        if (fresh.isEmpty()) return
        probing.update { it + fresh.size }
        scope.launch {
            for (u in fresh) {
                val probed = withContext(Dispatchers.IO) { VideoProbe.probe(app, u) }
                if (batch != generation) return@launch
                reading.remove(u)
                picked.update { it + probed }
                probing.update { it - 1 }
            }
        }
    }

    fun remove(uri: Uri) = picked.update { list -> list.filterNot { it.uri == uri } }

    fun clear() {
        generation++
        reading.clear()
        probing.value = 0
        picked.value = emptyList()
    }

    fun update(change: (Settings) -> Settings) = settings.update(change)

    fun start() {
        if (probing.value > 0 || picked.value.isEmpty()) return
        val config = settings.value
        val pending = picked.value.mapNotNull { video ->
            val src = video.source ?: return@mapNotNull null
            val plan = Planner.plan(src, config, capabilities, calibration.value)
            CompressionManager.Pending(video.uri, video.name, src, plan)
        }
        if (config.mode == Mode.Preset && config.preset == Preset.Smart) Fresh.did(app, "smart")
        if (manager.submit(pending, config)) clear()
        else android.widget.Toast.makeText(app, "Already queued or stopping. Check the queue and try again.", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun frameFile(id: String, before: Boolean) = if (before) store.beforeFrame(id) else store.afterFrame(id)

    fun clipFile(id: String) = store.clipFile(id)

    private var returnToLibrary = false

    fun openDetail(id: String, fromLibrary: Boolean = false) {
        returnToLibrary = fromLibrary
        detailId.value = id
    }

    /** Closes the detail view; if it was opened from the shared Library, leaves the tool so Back lands there. */
    fun closeDetail(onExit: () -> Unit) {
        detailId.value = null
        if (returnToLibrary) {
            returnToLibrary = false
            onExit()
        }
    }

    suspend fun refreshLibrary() = store.refresh()

    suspend fun renameResult(id: String, typed: String) = store.rename(id, typed)

    suspend fun removeFromLibrary(id: String, deleteFile: Boolean) = store.remove(id, deleteFile)

    val log get() = manager.log

    fun retry() = manager.retry()
    fun cancel() = manager.cancel()

    fun dismissResults() = manager.dismiss()
}
