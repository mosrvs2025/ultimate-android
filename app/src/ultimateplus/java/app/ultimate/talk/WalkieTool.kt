package app.ultimate.talk

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsVoice
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.TextButton
import app.ultimate.mesh.MeshManager
import app.ultimate.morse.MorseTo
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Fresh
import app.ultimate.orb.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Hold Alfie and talk: your voice comes out of your other phones. */
class WalkieTool(host: UltimateApp) : Tool {
    init { MorseTo.phones = { MeshManager.get(host).let { m -> m.state.value.let { s -> s.peers.filter { it.id in s.alive }.map { MorseTo.Phone(it.id, m.label(it)) } } } }; MorseTo.send = { id, words -> TalkHub.get(host).morse(id, words) } }
    override val id = "walkie"
    override val title = "Walkie-talkie"
    override val tagline = "Hold Alfie and talk. Your voice comes out of your other phones, at home or far away"
    override val icon = Icons.Rounded.SettingsVoice
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Hold and talk")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = Walkie(onExit)
}

/** Someone to talk to. [here] false when it can't be reached now. */
internal data class Ear(val id: String, val name: String, val here: Boolean)

@Composable
private fun Walkie(onExit: () -> Unit) { BackHandler(onBack = onExit); val c = LocalContext.current; val hub = remember { TalkHub.get(c) }; val s by hub.state.collectAsState(); val mesh = remember { MeshManager.get(c) }; val m by mesh.state.collectAsState()
    var watch by remember { mutableStateOf(hub.watchHere) }; LaunchedEffect(Unit) { while (true) { watch = hub.watchHere; delay(2_000) } }
    var only by remember { mutableStateOf<String?>(null) }; var said by remember { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> said = if (ok) "Now hold him and talk." else "He needs the microphone to carry your voice. It's on only while you hold him." }
    DisposableEffect(Unit) { hub.open = true; hub.seen(); onDispose { hub.open = false; hub.end() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hub.open = false; hub.end() }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.open = true; hub.seen() }
    val ears = m.peers.map { Ear(it.id, mesh.label(it), it.id in m.alive) } + if (watch) listOf(Ear(WATCH, "Your watch", true)) else emptyList()
    fun open(tool: String) = c.startActivity(Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, tool))
    WalkieFace(s.copy(problem = s.problem ?: said), ears, m.running, only, { hub.level }, { only = it }, onDown = {
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.RECORD_AUDIO)
        else { said = null; val to = ears.filter { it.here && (only == null || it.id == only) }; if (to.isEmpty()) said = "Nobody is there right now." else { Fresh.did(c, "walkie"); hub.begin(to.map { it.id }.filter { it != WATCH }.toSet(), to.any { it.id == WATCH }) } }
    }, onUp = hub::end, onAgain = hub::again, onForget = hub::forget, onOpen = ::open, onExit = onExit) }

private const val WATCH = "watch"
private val Mine = Color(0xFFFF7A9A); private val Theirs = Color(0xFF39D0C3)

@Composable
internal fun WalkieFace(s: TalkHub.State, ears: List<Ear>, on: Boolean, only: String?, level: () -> Float, onOnly: (String?) -> Unit, onDown: () -> Unit, onUp: () -> Unit, onAgain: (Said) -> Unit, onForget: () -> Unit, onOpen: (String) -> Unit, onExit: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val feel = LocalHapticFeedback.current; val here = ears.filter { it.here }
    val down by rememberUpdatedState(onDown); val up by rememberUpdatedState(onUp); var talking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Walkie-talkie", Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleLarge); IconButton({ onOpen("morse") }) { Icon(Icons.Rounded.MoreHoriz, "Morse code", tint = ink) } }
        if (ears.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (ears.size > 1) FilterChip(only == null, { onOnly(null) }, { Text("Everyone") })
            ears.forEach { e -> FilterChip(only == e.id || ears.size == 1, { onOnly(if (only == e.id) null else e.id) }, { Text(if (e.here) e.name else "${e.name}, away") }, enabled = e.here) } }
        val waves = remember { FloatArray(5) }; var tick by remember { mutableLongStateOf(0L) }; val busy = s.speaking || s.from != null
        LaunchedEffect(busy) { if (busy) while (true) { withFrameMillis { t -> for (i in waves.indices.reversed()) waves[i] += ((if (i == 0) level() else waves[i - 1]) - waves[i]) * 0.28f; tick = t } } else { waves.fill(0f); tick = 0 } }
        val press by animateFloatAsState(if (s.speaking) 0.9f else 1f, spring(0.5f, 300f), label = "press"); val tint = if (s.from != null) Theirs else Mine
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { tick; val r = size.minDimension * 0.27f; if (busy) for (i in waves.indices) drawCircle(tint.copy(alpha = 0.42f - i * 0.075f), r * (1.06f + i * 0.17f + waves[i] * 0.30f), style = Stroke((5 - i * 0.7f).dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = if (busy) 0.38f else 0.14f), Color.Transparent), radius = r * 1.7f), r * 1.7f) }
            BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) { val d = minOf(maxWidth, maxHeight) * 0.5f * press
                BuddyFace(Buddy.look(LocalContext.current), when { s.speaking -> Mood.Listening; s.from != null -> Mood.Talking; here.isEmpty() -> Mood.Sleepy; else -> Mood.Calm }, Modifier.size(d)
                    .semantics { role = Role.Button; contentDescription = if (talking) "Stop talking" else "Talk"; onClick { if (s.speaking) up() else down(); true } }
                    .pointerInput(here.isEmpty()) { detectTapGestures(onPress = { feel.performHapticFeedback(HapticFeedbackType.LongPress); talking = true; down(); tryAwaitRelease(); up(); talking = false; feel.performHapticFeedback(HapticFeedbackType.TextHandleMove) }) }, level = level) } }
        val failed = s.sent.filterValues { it != null }
        Text(when { s.speaking -> "Talk now. Let go when you're done"; s.from != null -> s.from; s.problem != null -> s.problem; !on -> "Connect your phones first"; here.isEmpty() -> "Nobody is there right now"
            failed.isNotEmpty() -> failed.entries.joinToString("\n") { (k, v) -> "${ears.firstOrNull { it.id == k }?.name ?: "That phone"}: $v" }; s.sent.isNotEmpty() -> "It arrived"; else -> "Hold him and talk" }, color = ink, fontSize = 19.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Text(when { !on || here.isEmpty() && ears.isEmpty() -> "Your other phones need Ultimate+ with the same pairing code. With Tailscale on both it also works away from home."; only != null -> "Only ${ears.firstOrNull { it.id == only }?.name ?: ""} hears you"; else -> "Up to a minute at a time. Nothing is saved to a file" }, Modifier.padding(top = 4.dp, bottom = 10.dp), color = dim, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (!on) Button({ onOpen("mesh") }) { Text("Connect my phones") }
        if (s.said.isNotEmpty()) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text("Heard", Modifier.weight(1f), color = dim, fontSize = 14.sp); TextButton(onForget) { Text("Clear") } }
            s.said.take(3).forEach { h -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (h.sound != null) Modifier.clickable(onClickLabel = "Hear it again") { onAgain(h) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(h.words ?: h.who, color = ink, fontSize = 16.sp, fontWeight = if (h.heard) FontWeight.Normal else FontWeight.Bold); Text((if (h.words != null) "${h.who}, in Morse, " else if (h.heard) "" else "Not heard yet, ") + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(h.at)) + if (h.sound != null) ", ${h.seconds.toInt().coerceAtLeast(1)} s" else "", color = dim, fontSize = 13.sp) }
                if (h.sound != null) Icon(Icons.Rounded.PlayArrow, null, tint = Theirs) } } }
        Spacer(Modifier.height(16.dp)) } }
