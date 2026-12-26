package app.ultimate.timeline

import app.ultimate.health.YouCapture
import app.ultimate.capture.Mode
import app.ultimate.capture.Capture
import androidx.compose.ui.Alignment
import androidx.compose.runtime.collectAsState
import app.ultimate.core.glassFill
import app.ultimate.health.ActivityScreen
import app.ultimate.health.SecureWindowEffect
import app.ultimate.health.YouExportScreen
import app.ultimate.health.YouToday
import app.ultimate.health.YouTodayLens
import app.ultimate.home.YouTarget
import app.ultimate.health.YouLockScreen
import androidx.compose.material3.Switch
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SaveAlt
import app.ultimate.core.alive.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.core.GooeyTabs
import app.ultimate.core.LibraryItem
import app.ultimate.core.ShellActions
import app.ultimate.core.Tool
import app.ultimate.core.ToolBackButton
import app.ultimate.core.ToolLaunch
import app.ultimate.core.copyText
import app.ultimate.footprint.FootprintPart
import app.ultimate.footprint.FootprintReaders
import app.ultimate.footprint.FootprintScreen
import app.ultimate.footprint.Habits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * You: one place for everything the app knows about you. Days (every record, searchable, day by day), Patterns (your
 * week, body, viewing, places) and Privacy (who can see what), plus a summary you can hand to an AI.
 * It keeps the old Timeline id so links into it still work.
 */
class YouTool(private val app: UltimateApp) : Tool {
    override val id = YouTarget.TOOL_ID
    override val title = "You"
    override val tagline = "How you're doing: body, mind, days and what your phone knows"
    override val icon = Icons.Rounded.Face
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Everything about you, searchable").asStateFlow()
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = YouScreen(app, launch.query, onExit, launch.source, launch.lateNight)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YouScreen(app: UltimateApp, query: String?, onExit: () -> Unit, source: String? = null, lateNight: Boolean = false) {
    // Protect private journal entries from Recents screenshots while You is open; restores prior state on exit.
    SecureWindowEffect()
    if (app.youLock.locked) {
        YouLockScreen(app.youLock, onExit)
        return
    }
    var showExport by remember { mutableStateOf(false) }

    if (showExport) {
        BackHandler { showExport = false }
        YouExportScreen(app = app, embedded = false, onClose = { showExport = false })
        return
    }

    val target = YouTarget.from(source)
    val context = LocalContext.current
    // Today first: body, mind and phone life together.
    val tabs = if (BuildConfig.HAS_FOOTPRINT) listOf("Today", "Activity", "Days", "Patterns", "Privacy") else listOf("Today", "Activity", "Days")
    // The Home activity card lands on Activity, check-in shortcuts land on Today, a search lands on Days, and otherwise Today.
    var tab by remember(source, query, lateNight) {
        mutableIntStateOf(when {
            source == "activity" -> tabs.indexOf("Activity")
            target != null -> 0
            query.isNullOrBlank() && source == null && !lateNight -> 0
            else -> tabs.indexOf("Days")
        })
    }
    var aboutMe by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("You") }, navigationIcon = { ToolBackButton(onExit) }, actions = {
            TextButton({ aboutMe = true }) { Icon(Icons.Rounded.AutoAwesome, null); Text("  For your AI") }
            ShellActions()
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, "More options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Lock You") },
                        modifier = Modifier.semantics {
                            stateDescription = if (app.youLock.enabled) "On" else "Off"
                        },
                        trailingIcon = { Switch(checked = app.youLock.enabled, onCheckedChange = null) },
                        onClick = {
                            menuOpen = false
                            if (app.youLock.enabled || app.youLock.available(context)) {
                                app.youLock.setEnabled(!app.youLock.enabled)
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export You & settings (JSON)") },
                        leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                        onClick = {
                            menuOpen = false
                            showExport = true
                        },
                    )
                }
            }
        })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            val filming by Capture.state.collectAsState()
            if (filming.busy && filming.mode == Mode.Screen && !YouCapture.allowed(context))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("You is private, so it's black in your recording.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton({ YouCapture.set(context, true) }) { Text("Show it") }
                }
            if (tabs.size > 1) GooeyTabs(tabs, tab, { tab = it }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            when (tabs[tab]) {
                "Today" -> YouToday(app, initialFocusFullCheckIn = target == YouTarget.CheckIn,
                    initialLens = if (target == YouTarget.Chakra) YouTodayLens.Chakra else YouTodayLens.Today)
                "Activity" -> ActivityScreen(onOpenHealth = { app.tools.firstOrNull { it.id == "health" }?.let { h -> app.shell.open(h) } })
                "Days" -> TimelineScreen(app, query.orEmpty(), onExit, embedded = true, initialSource = source?.let { s -> Source.entries.firstOrNull { it.name == s } }, initialLate = lateNight)
                "Patterns" -> FootprintScreen(app, onExit, part = FootprintPart.Patterns)
                else -> FootprintScreen(app, onExit, part = FootprintPart.Privacy)
            }
        }
    }
    if (aboutMe) AboutMeSheet(app) { aboutMe = false }
}

/** The "About me" summary: read it, then copy it or share it with an AI app. Nothing is sent unless you do. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutMeSheet(app: UltimateApp, onDismiss: () -> Unit) {
    val context = LocalContext.current
    /** Everything read once; the two switches only choose what goes in. */
    var write by remember { mutableStateOf<((Boolean, Boolean) -> String)?>(null) }
    var health by remember { mutableStateOf(true) }; var drives by remember { mutableStateOf(true) }
    var has by remember { mutableStateOf(false to false) }
    val text = remember(write, health, drives) { write?.invoke(health, drives) }
    LaunchedEffect(Unit) {
        write = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val all = TimelineReader.read(app, now - 30 * 86_400_000L)
            val usage = if (BuildConfig.HAS_FOOTPRINT) runCatching { FootprintReaders.usage(app) }.getOrNull() else null
            val label = { pkg: String -> FootprintReaders.label(app, pkg) }
            val rhythm = usage?.let { Habits.sentences(it, label) }.orEmpty()
            val top = usage?.opens?.entries?.sortedByDescending { it.value }?.take(6)?.map { label(it.key) }.orEmpty()
            val deep = DeepReader.find(app, all, now)
            has = deep.any { it.health } to deep.any { it.drives };
            { h: Boolean, d: Boolean -> AboutMe.build(all, rhythm, top, now, deep = deep.filter { (h || !it.health) && (d || !it.drives) }) }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("About me, for your AI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Give this to ChatGPT, Claude, Gemini or Ultimate's own Ask AI so it knows how you live. It's made on your phone from your own records, and goes nowhere unless you share it. Read it first.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (has.first || has.second) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (has.first) FilterChip(health, { health = !health }, { Text("Health") }, leadingIcon = { if (health) Icon(Icons.Rounded.Check, null) })
                if (has.second) FilterChip(drives, { drives = !drives }, { Text("Drives") }, leadingIcon = { if (drives) Icon(Icons.Rounded.Check, null) })
            }
            Text(text ?: "Writing it from your records…", Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).verticalScroll(rememberScrollState()).padding(14.dp),
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            val t = text
            if (t != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button({ copyText(context, "About me", t) }, Modifier.weight(1f)) { Text("Copy") }
                OutlinedButton({ context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share with")) }, Modifier.weight(1f)) { Text("Share") }
            }
        }
    }
}
