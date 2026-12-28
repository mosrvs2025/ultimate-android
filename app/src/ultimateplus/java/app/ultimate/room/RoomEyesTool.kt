package app.ultimate.room

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.air.AirActions
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import app.ultimate.mesh.MeshManager
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Two of your phones watch the room from different sides, so you can point at things and touch spots in the air. */
class RoomEyesTool(private val app: UltimateApp) : Tool {
    override val id = "roomeyes"
    override val title = "Room tracking"
    override val tagline = "Two phones see you in 3D: point at a phone, or put buttons in the air"
    override val icon = Icons.Rounded.Sensors
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Buttons in the air")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val c = LocalContext.current; var role by rememberSaveable { mutableStateOf("") }; var front by rememberSaveable { mutableStateOf(false) }; var trouble by remember { mutableStateOf<String?>(null) }; val mesh = remember { MeshManager.get(app) }; val net by mesh.state.collectAsStateWithLifecycle()
        var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }; var want by remember { mutableStateOf("") }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; if (it) role = want }
        BackHandler { if (role == "") onExit() else role = "" }
        val screen = LocalView.current; DisposableEffect(role) { screen.keepScreenOn = role != ""; onDispose { screen.keepScreenOn = false } }
        fun choose(r: String) { want = r; if (allowed) role = r else ask.launch(Manifest.permission.CAMERA) }
        fun startMesh() { val code = mesh.store.loadCode(); if (code != null) mesh.start(code) else app.tools.firstOrNull { it.id == "mesh" }?.let { app.shell.open(it) } }
        when (role) {
            "" -> RoomStart(net.running, onExit, ::startMesh) { choose(it) }
            "help" -> { var sees by remember { mutableStateOf(false) }; val asked by EyeHelp.asked.collectAsStateWithLifecycle(); var now by remember { mutableStateOf(0L) }; LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
                // Only while you can see this page.
                LifecycleResumeEffect(Unit) { EyeHelp.set(true); onPauseOrDispose { EyeHelp.set(false) } }
                RoomHelping(net.running, asked?.takeIf { now - it.second < 4_000 }?.first, sees, trouble, { role = "" }, { front = !front }, ::startMesh) { m -> EyeCamera(front, m, { trouble = it }) { l -> sees = l != null; if (l != null) EyeHelp.saw(l) } } }
            else -> { val track = remember { RoomTrack(app) }; val st by track.state.collectAsStateWithLifecycle(); LifecycleResumeEffect(Unit) { track.start(); onPauseOrDispose { track.stop() } }
                var count by remember { mutableIntStateOf(0) }; var made by remember { mutableStateOf<V3?>(null) }; var missed by remember { mutableStateOf(false) }; LaunchedEffect(count) { if (count > 0) { delay(1_000); count-- } }
                RoomMain(st, trouble, count, missed, { role = "" }, { front = !front; track.walkAgain() }, ::startMesh, track::walkAgain, { missed = false; count = 5; track.holdHere(5_000) { p -> made = p; missed = p == null } }, { s -> track.spots(st.spots - s) }) { m -> EyeCamera(front, m, { trouble = it }, track::saw) }
                made?.let { p -> SpotDo({ made = null }) { action, name -> track.spots(st.spots + AirSpot(UUID.randomUUID().toString().take(8), name, p, action)); made = null } } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(onBack: () -> Unit, onFlip: (() -> Unit)?, content: @Composable () -> Unit) = Scaffold(topBar = { TopAppBar(title = { Text("Room tracking") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }, actions = { if (onFlip != null) IconButton(onFlip) { Icon(Icons.Rounded.Cameraswitch, "Use the other camera") } }) }) { pad ->
    Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(14.dp)) { content() } }

@Composable private fun Big(t: String, s: String) { Text(t, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold); Text(s, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
internal fun RoomStart(mesh: Boolean, onExit: () -> Unit, onMesh: () -> Unit, onRole: (String) -> Unit) = Page(onExit, null) {
    Big("Two phones, one room", "Stand two phones in different spots, both looking at you. Together they know where your hands are.")
    @Composable fun Choice(title: String, says: String, role: String) = Card(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable { onRole(role) }) { Column(Modifier.padding(20.dp), Arrangement.spacedBy(4.dp)) { Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold); Text(says, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    Choice("This is my main phone", "You see the room here, and it does the work.", "main"); Choice("This phone helps", "Open this page on your other phone and pick this one.", "help")
    if (!mesh) { Text("Your phones talk over Octopus Mesh, and it's off on this one.", style = MaterialTheme.typography.bodyMedium); Button(onMesh) { Text("Turn on Octopus Mesh") } }
    Text("The cameras run only while this page is open. Your phones share where your joints are, never a picture. Plug them in if you use it for long.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun Lens(modifier: Modifier, sees: Boolean, trouble: String?, small: Boolean = false, camera: @Composable (Modifier) -> Unit) = Box(modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black)) { camera(Modifier.fillMaxSize())
    val ink = if (sees && trouble == null) Color(0xFF7FF0DC) else Color(0xFFFFC46B)
    if (small && trouble == null) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(12.dp).background(ink, RoundedCornerShape(50)).semantics { contentDescription = if (sees) "Sees you" else "Can't see you" }) else Text(trouble ?: if (sees) "Sees you" else "Can't see you", Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color(0xB3000000), RoundedCornerShape(50)).padding(12.dp, 5.dp), color = ink, style = MaterialTheme.typography.labelLarge) }

@Composable
internal fun RoomHelping(mesh: Boolean, by: String?, sees: Boolean, trouble: String?, onBack: () -> Unit, onFlip: () -> Unit, onMesh: () -> Unit, camera: @Composable (Modifier) -> Unit) = Page(onBack, onFlip) {
    Big(if (by != null) "Helping $by" else "Ready to help", if (by != null) "Leave this page open. Don't move this phone." else if (mesh) "Now open Room tracking on your main phone." else "It needs Octopus Mesh to reach your main phone.")
    if (!mesh) Button(onMesh) { Text("Turn on Octopus Mesh") }; Lens(Modifier.fillMaxWidth().aspectRatio(3f / 4f), sees, trouble, camera = camera)
}

@Composable
internal fun RoomMain(st: RoomTrack.State, trouble: String?, count: Int, missed: Boolean, onBack: () -> Unit, onFlip: () -> Unit, onMesh: () -> Unit, onWalk: () -> Unit, onSpot: () -> Unit, onDrop: (AirSpot) -> Unit, camera: @Composable (Modifier) -> Unit) = Page(onBack, onFlip) {
    val helper = st.helpers.firstOrNull { it.id !in st.places } ?: st.helpers.firstOrNull(); val on = st.phase == RoomTrack.Phase.On
    Column(Modifier.heightIn(min = 104.dp), Arrangement.spacedBy(4.dp)) { when {
        !st.mesh -> Big("Turn on Octopus Mesh", "It's how your phones talk to each other.")
        st.phase == RoomTrack.Phase.Alone -> Big("Open this on your other phone", (if (st.others.isEmpty()) "Open Octopus Mesh there too, with the same code. Then" else "I can reach ${st.others.joinToString(" and ")}. There,") + " open Room tracking and tap This phone helps.")
        st.phase == RoomTrack.Phase.Walk -> Big(if (!st.seesYou) "This phone can't see you" else if (helper?.seesYou == false) "${helper.name} can't see you" else "Walk around", st.walk.tip + ". It takes about 20 seconds.")
        count > 0 -> Big("Hold your hand there: $count", "Put it where the button should be, and keep it still.")
        st.moved -> Big("A phone was moved", "Walk around again so I know where it is. Your spots may have to be made again.")
        st.said != null -> Big(st.said, "")
        missed -> Big("I lost your hand", "Hold it still where both phones can see it, and try again.")
        st.spots.isEmpty() -> Big("I can see you", "Point at a phone to pick it. Or put a button in the air.")
        else -> Big("I can see you", "Rest your hand in a spot, or point at a phone to pick it.") } }
    if (!st.mesh) Button(onMesh) { Text("Turn on Octopus Mesh") }
    if (st.phase == RoomTrack.Phase.Walk) LinearProgressIndicator({ st.walk.part }, Modifier.fillMaxWidth())
    // The camera is one and the same in both places, so changing phase never restarts it.
    Box(Modifier.fillMaxWidth()) {
        if (on) RoomView(st.body, st.floor, listOf(RoomPhone("This phone", EyePlace.FIRST, st.pointing == RoomTrack.ME)) + st.places.map { (id, p) -> RoomPhone(st.helpers.firstOrNull { it.id == id }?.name ?: "Other phone", p, st.pointing == id) }, st.spots, st.near, st.filling, Modifier.fillMaxWidth().aspectRatio(0.86f).clip(RoundedCornerShape(28.dp)).background(Color(0xFF080D1F)))
        Lens(if (on) Modifier.align(Alignment.TopEnd).padding(10.dp).width(84.dp).aspectRatio(3f / 4f) else Modifier.fillMaxWidth().aspectRatio(3f / 4f), st.seesYou, trouble, on, camera) }
    if (on) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onSpot, enabled = count == 0 && !st.moved) { Text("Put a button in the air") }; TextButton(onWalk) { Text("Walk again") } }
        st.spots.forEach { s -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); IconButton({ onDrop(s) }) { Icon(Icons.Rounded.Close, "Remove ${s.name}") } } }
        Text("The wand works on the phone you point at.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** What the new spot does. */
@Composable
internal fun SpotDo(onNo: () -> Unit, onPick: (String, String) -> Unit) = AlertDialog(onNo, {}, dismissButton = { TextButton(onNo) { Text("Never mind") } }, title = { Text("What should this spot do?") }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { AirActions.CHOICES.filter { it.first != "none" }.forEach { (k, n) -> Text(n, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(k, n) }.padding(12.dp, 13.dp), style = MaterialTheme.typography.bodyLarge) } } })
