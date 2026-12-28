package app.ultimate.frame

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.MainActivity
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Switch
import app.ultimate.journal.JournalPage
import app.ultimate.journal.JournalStore
import app.ultimate.mesh.DeviceFling
import app.ultimate.orb.Fresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A phone you don't use any more, on its charger, showing your pictures. */
class FrameTool : Tool {
    override val id = "frame"
    override val title = "Living Frame"
    override val tagline = "A phone on its charger becomes a picture frame you can send photos to"
    override val icon = Icons.Rounded.FilterFrames
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Give a spare phone a new life")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val c = LocalContext.current; val store = remember { FrameStore.get(c) }; var targets by remember { mutableStateOf(DeviceFling.targets()) }
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { FrameStore.read(c); store.load() } }; LaunchedEffect(Unit) { while (true) { targets = DeviceFling.targets(); delay(1_500) } }
        FrameScreen(store, targets.filter { !it.id.startsWith("web:") }, app.ultimate.BuildConfig.HAS_NETWORK, onExit) }
}

@Composable
internal fun FrameScreen(store: FrameStore, targets: List<DeviceFling.Target>, sends: Boolean, onExit: () -> Unit, fixed: Long? = null, first: Slide? = null) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val pics by store.all.collectAsState(); val look by FrameStore.look.collectAsState(); val l = pics.orEmpty(); var busy by remember { mutableStateOf<String?>(null) }; var part by remember { mutableStateOf<Float?>(null) }; var said by remember { mutableStateOf<String?>(null) }
    var pages by remember { mutableStateOf(emptyList<JournalPage>()) }; LaunchedEffect(look.stars) { pages = if (look.stars && !JournalStore.locked(c)) withContext(Dispatchers.IO) { JournalStore.get(c).load() } else emptyList() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { got -> if (got.isNotEmpty()) scope.launch { var lost = 0
        got.forEachIndexed { i, u -> busy = "Adding ${i + 1} of ${got.size}"; part = i / got.size.toFloat(); if (store.add(c, u) == null) lost++ }; busy = null; part = null; said = if (lost > 0) "$lost of them couldn't be read." else null; if (lost < got.size) Fresh.did(c, "frame") } }
    var to by remember { mutableStateOf<DeviceFling.Target?>(null) }
    val give = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { got -> val t = to; if (got.isNotEmpty() && t != null) scope.launch { said = send(c, t, got) { i, p -> busy = "Sending ${i + 1} of ${got.size} to ${t.name}"; part = (i + p) / got.size }; busy = null; part = null } }
    fun ask() = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    BackHandler(onBack = onExit); val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Living Frame", color = ink, style = MaterialTheme.typography.titleLarge) }
        // The frame itself, not a picture of one.
        Box(Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(28.dp)).background(Color.Black).clickable(role = Role.Button, onClickLabel = "Start the frame") { FrameActivity.open(c) }) {
            if (pics != null) FrameShow(l, look, pages, store::file, fixed = fixed, first = first)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (l.isEmpty()) Button({ pick.launch(ask()) }, Modifier.weight(1f), enabled = busy == null) { Icon(Icons.Rounded.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text("Add pictures") }
            else { Button({ FrameActivity.open(c) }, Modifier.weight(1f)) { Icon(Icons.Rounded.Fullscreen, null); Spacer(Modifier.width(8.dp)); Text("Start") }; OutlinedButton({ pick.launch(ask()) }, Modifier.weight(1f), enabled = busy == null) { Icon(Icons.Rounded.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text("Add") } }
        }
        busy?.let { Text(it, color = ink, fontSize = 15.sp); LinearProgressIndicator({ part ?: 0f }, Modifier.fillMaxWidth()) }; said?.let { Text(it, color = ink, fontSize = 15.sp) }
        if (l.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(l, key = { it.name }) { p -> Thumb(store, p) { scope.launch(Dispatchers.IO) { store.remove(p.name) } } } }
        if (sends) { Text("Send to another phone's frame", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (targets.isEmpty()) { Text("Your other phones show up here once Octopus Mesh is on, there and here.", color = dim, fontSize = 14.sp); OutlinedButton({ c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, "mesh")) }) { Text("Open Octopus Mesh") } }
            else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { targets.forEach { t -> OutlinedButton({ to = t; give.launch(ask()) }, enabled = busy == null) { Text(t.name) } } } }
        Text("On its own", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text("Choose Living Frame as the phone's screen saver, and it starts whenever the phone charges. In a dark room it dims to the time.", color = dim, fontSize = 14.sp)
        OutlinedButton({ saver(c) }) { Text("Choose it as screen saver") }
        Text("Each picture stays", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FramePlan.PACES.forEach { s -> FilterChip(look.seconds == s, { FrameStore.set(c, look.copy(seconds = s)) }, { Text(if (s < 60) "$s seconds" else if (s == 60) "1 minute" else "${s / 60} minutes") }) } }
        Choice("Time and weather", "In a corner, somewhere else with every picture", look.clock) { FrameStore.set(c, look.copy(clock = it)) }
        Choice("The sky outside", "Sun, moon and weather as they are, between the pictures", look.sky) { FrameStore.set(c, look.copy(sky = it)) }
        val lock = remember { JournalStore.locked(c) }
        Choice("Your month in stars", if (lock) "Your journal is locked, so its stars stay private" else "One star for each day in your journal. Never what you wrote", look.stars && !lock, !lock) { FrameStore.set(c, look.copy(stars = it)) }
        Text("The frame keeps small copies on this phone. Your own pictures aren't touched, and where they were taken isn't kept.", Modifier.padding(bottom = 24.dp), color = dim, fontSize = 13.sp)
    }
}

/** Null-safe and honest: it says how many arrived. */
private suspend fun send(c: Context, t: DeviceFling.Target, l: List<Uri>, at: (Int, Float) -> Unit): String { var ok = 0; var why: String? = null
    l.forEachIndexed { i, u -> at(i, 0f); val s = FrameStore.small(c, u); val e = if (s == null) "a picture couldn't be read" else DeviceFling.provider?.frame(t.id, s.first, s.second) { at(i, it) } ?: if (DeviceFling.provider == null) "Octopus Mesh is off" else null; if (e == null) ok++ else why = e }
    if (ok > 0) Fresh.did(c, "frame"); return if (why == null) (if (ok == 1) "It's on ${t.name}'s frame now." else "All $ok are on ${t.name}'s frame now.") else if (ok == 0) "That didn't work: $why." else "$ok of ${l.size} arrived. The rest didn't: $why." }

/** Android has a page for it, though not every phone maker shows it. */
private fun saver(c: Context) { runCatching { c.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Toast.makeText(c, "Look for Screen saver in the phone's Display settings", Toast.LENGTH_LONG).show() } }

@Composable
private fun Choice(title: String, about: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f)) { Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp); Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }; Switch(on, set, enabled = enabled) }

@Composable
private fun Thumb(store: FrameStore, p: FramePic, gone: () -> Unit) { var b by remember(p.name) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(p.name) { b = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(store.file(p.name).path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap() }.getOrNull() } }
    Box(Modifier.size(92.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) { b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.align(Alignment.TopEnd).size(40.dp).clickable(role = Role.Button, onClickLabel = "Take it off the frame", onClick = gone), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Take it off the frame", Modifier.size(24.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(4.dp), tint = Color.White) } } }
