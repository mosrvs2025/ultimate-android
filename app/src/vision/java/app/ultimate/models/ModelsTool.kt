package app.ultimate.models

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.ai.ModelUse
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.orb.Fresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every model on the phone in one place: what it is for, what it takes, and getting or removing it. */
class ModelsTool : Tool {
    override val id = "models"
    override val title = "AI models"
    override val tagline = "What each download is for, how much space it takes, and removing it"
    override val icon = Icons.Rounded.Memory
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Everything smart that runs on this phone")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = ModelsHome(onExit)
}

/** How one stands just now, read off the main thread. */
internal data class Seen(val stand: Stand, val takes: Long, val used: Long)

@Composable
private fun ModelsHome(onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    val all = remember { Models.all(c.applicationContext as UltimateApp) }
    val within = remember { mutableStateListOf<Pair<Within, Long>>() }
    var seen by remember { mutableStateOf<Map<String, Seen>>(emptyMap()) }; var free by remember { mutableLongStateOf(0L) }
    var said by remember { mutableStateOf<Map<String, String>>(emptyMap()) }; var busy by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bringing by remember { mutableStateOf<Model?>(null) }
    LaunchedEffect(Unit) { Fresh.did(c, "models"); within += withContext(Dispatchers.IO) { Models.within.mapNotNull { w -> w.bytes(c)?.let { w to it } } } }
    // What Android fetched is checked here, whichever page asked for it.
    LaunchedEffect(Unit) {
        while (true) {
            withContext(Dispatchers.IO) {
                val now = all.associate { it.id to Seen(it.stand(c), it.takes(c), ModelUse.last(c, it.id)) }; val room = c.filesDir.usableSpace
                withContext(Dispatchers.Main) { seen = now; free = room }
            }
            for (m in all) if (m.id !in busy && (seen[m.id]?.stand.let { it == Stand.Checking || it is Stand.Getting || it == Stand.Missing })) {
                busy = busy + m.id; scope.launch { try { m.settle(c)?.let { said = said + (m.id to it) } } finally { busy = busy - m.id } }
            }
            delay(800)
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> val m = bringing; bringing = null
        if (uri != null && m != null) scope.launch { busy = busy + m.id; said = said - m.id
            try { if (!m.bring(c, uri) { }) said = said + (m.id to "That isn't the right file, or this phone couldn't run it.") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { said = said + (m.id to "That file couldn't be read.") } finally { busy = busy - m.id } } }
    fun get(m: Model, any: Boolean) { said = said - m.id
        if (m.bytes + 500_000_000L > c.filesDir.usableSpace) said = said + (m.id to "There isn't enough space on the phone.") else { if (any) m.stop(c); m.get(c, any) } }
    ModelsPage(all, seen, free, within, said, onExit, ::get, { m -> m.stop(c); said = said - m.id }, { m -> scope.launch { m.remove(c); said = said - m.id } }, { m -> bringing = m; pick.launch(arrayOf("*/*")) },
        { m -> m.tool?.let { t -> c.startActivity(Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, t)) } },
        { m -> c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Where to get it", m.from.joinToString("\n"))); said = said + (m.id to "Copied. Open it on a device that is online.") })
}

private val inks = listOf(Color(0xFF7C6BFF), Color(0xFF3DDCD0), Color(0xFFFFB454), Color(0xFFFF7FB0), Color(0xFF57E08A), Color(0xFF6FC3FF), Color(0xFFFF8A65), Color(0xFFE6EE9C))

@Composable
internal fun ModelsPage(all: List<Model>, seen: Map<String, Seen>, free: Long, within: List<Pair<Within, Long>>, said: Map<String, String>, onExit: () -> Unit, onGet: (Model, Boolean) -> Unit, onStop: (Model) -> Unit, onRemove: (Model) -> Unit,
    onBring: (Model) -> Unit, onOpen: (Model) -> Unit, onCopy: (Model) -> Unit, now: Long = System.currentTimeMillis()) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var asks by remember { mutableStateOf<Model?>(null) }; var inside by rememberSaveable { mutableStateOf(false) }
    val here = all.filter { (seen[it.id]?.takes ?: 0L) > 0 }; val rest = all - here.toSet(); val total = here.sumOf { seen.getValue(it.id).takes }
    fun ink(m: Model) = inks[all.indexOf(m) % inks.size]
    LazyColumn(Modifier.fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("top") { Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("AI models", color = ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold) } }
        if (seen.isEmpty()) return@LazyColumn
        item("sum") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(ink.copy(alpha = 0.06f)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (here.isEmpty()) "Nothing downloaded yet" else Models.size(total), color = ink, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                Text((if (here.isEmpty()) "" else "in ${here.size} ${if (here.size == 1) "download" else "downloads"}. ") + "${Models.size(free)} free on this phone.", color = dim, fontSize = 14.sp)
                if (total > 0) Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).semantics { contentDescription = here.joinToString { "${it.name} ${Models.size(seen.getValue(it.id).takes)}" } }, Arrangement.spacedBy(2.dp)) {
                    here.forEach { m -> Box(Modifier.weight((seen.getValue(m.id).takes.toFloat() / total).coerceAtLeast(0.02f)).fillMaxHeight().background(ink(m))) } }
                Text("They all work on this phone, without internet. What you say, write or show them stays here.", color = dim, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        if (here.isNotEmpty()) item("h1") { Head("On your phone") }
        items(here, { it.id }) { m -> ModelRow(m, seen.getValue(m.id), ink(m), said[m.id], now, onGet, onStop, { asks = m }, onBring, onOpen, onCopy) }
        if (rest.isNotEmpty()) item("h2") { Head(if (here.isEmpty()) "You can get" else "You can also get") }
        items(rest, { it.id }) { m -> seen[m.id]?.let { ModelRow(m, it, dim.copy(alpha = 0.5f), said[m.id], now, onGet, onStop, { asks = m }, onBring, onOpen, onCopy) } }
        if (within.isNotEmpty()) {
            item("h3") { Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).clickable { inside = !inside }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Inside the app", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text("${within.size} small ones, ${Models.size(within.sumOf { it.second })}. They come with Ultimate and can't be removed.", color = dim, fontSize = 13.sp, lineHeight = 17.sp) }
                Icon(if (inside) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (inside) "Show less" else "Show them", tint = dim) } }
            if (inside) items(within, { "in-" + it.first.file }) { (w, b) -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(w.name, color = ink, fontSize = 15.sp); Text("${w.does}. ${w.by}.", color = dim, fontSize = 13.sp, lineHeight = 17.sp) }; Text(Models.size(b), Modifier.padding(start = 10.dp), color = dim, fontSize = 14.sp) } }
        }
    }
    asks?.let { m -> AlertDialog({ asks = null }, { Button({ asks = null; onRemove(m) }) { Text("Remove") } }, dismissButton = { TextButton({ asks = null }) { Text("Keep it") } }, title = { Text("Remove ${m.name}?") },
        text = { Text("This frees ${Models.size(seen[m.id]?.takes ?: 0L)}. ${m.without} You can get it again whenever you like.") }) }
}

@Composable
private fun Head(t: String) = Text(t, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelRow(m: Model, s: Seen, hue: Color, said: String?, now: Long, onGet: (Model, Boolean) -> Unit, onStop: (Model) -> Unit, onRemove: () -> Unit, onBring: (Model) -> Unit, onOpen: (Model) -> Unit, onCopy: (Model) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; var open by rememberSaveable(m.id) { mutableStateOf(false) }; val at = s.stand
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(ink.copy(alpha = 0.05f)).clickable(onClickLabel = if (open) "Show less" else "Show more") { open = !open }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(hue, CircleShape)); Spacer(Modifier.width(10.dp))
            Text(m.name, Modifier.weight(1f), color = ink, fontSize = 17.sp, fontWeight = FontWeight.Medium); Text(Models.size(if (at == Stand.Here) s.takes else m.bytes), color = dim, fontSize = 15.sp)
        }
        Text(m.does, color = dim, fontSize = 14.sp, lineHeight = 19.sp)
        when (at) {
            Stand.Here -> Models.used(s.used, now)?.let { Text(it, color = if (Models.idle(s.used, now)) MaterialTheme.colorScheme.tertiary else dim, fontSize = 13.sp) }
            is Stand.Getting -> { Text(if (at.waits) "Waiting for Wi-Fi" else "Getting it, ${((at.part ?: 0f) * 100).toInt()}%", color = ink, fontSize = 14.sp); LinearProgressIndicator({ at.part ?: 0f }, Modifier.fillMaxWidth()) }
            Stand.Checking -> Text("Checking that it works…", color = ink, fontSize = 14.sp)
            is Stand.Never -> Text(at.why, color = ink, fontSize = 14.sp)
            Stand.Missing -> if (s.takes > 0) Text("Part of an old download is still here.", color = ink, fontSize = 14.sp)
        }
        said?.let { Text(it, color = ink, fontSize = 14.sp) }
        AnimatedVisibility(open) { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Made by: ${m.by}.", color = dim, fontSize = 13.sp, lineHeight = 17.sp); Text("Without it: ${m.without}", color = dim, fontSize = 13.sp, lineHeight = 17.sp)
            if (at == Stand.Here && s.used == 0L) Text("It hasn't been used since version 3.96, when this page began to count.", color = dim, fontSize = 13.sp, lineHeight = 17.sp) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when {
                at == Stand.Here -> { if (m.tool != null) OutlinedButton({ onOpen(m) }) { Text("Open") }; TextButton(onRemove) { Text("Remove") } }
                at is Stand.Getting -> { if (at.waits) OutlinedButton({ onGet(m, true) }) { Text("Use mobile data") }; if (m.stops) TextButton({ onStop(m) }) { Text("Stop") } }
                at == Stand.Missing -> {
                    if (m.fetches) OutlinedButton({ onGet(m, false) }) { Text(if (m.stops) "Get it over Wi-Fi" else "Get it") } else { OutlinedButton({ onBring(m) }) { Text("Choose the file") }; TextButton({ onCopy(m) }) { Text("Copy where to get it") } }
                    if (s.takes > 0) TextButton(onRemove) { Text("Clear it") } }
                at is Stand.Never && s.takes > 0 -> TextButton(onRemove) { Text("Remove") }
            }
        }
    }
}
