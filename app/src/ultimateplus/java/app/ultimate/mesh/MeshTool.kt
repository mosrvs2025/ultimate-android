package app.ultimate.mesh
import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.Switch
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.orSay
import app.ultimate.mesh.home.NetworkPolicy
import app.ultimate.drive.SceneLink

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import app.ultimate.core.alive.TopAppBar
import app.ultimate.core.alive.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.LibraryItem
import app.ultimate.core.LiquidInput
import app.ultimate.core.LiquidSync
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Registered reflectively from main so offline editions, which have no INTERNET permission, never include it. */
class MeshTool(context: Context) : Tool {
    private val manager = MeshManager.get(context)
    init { SceneLink.transport = SceneTransportPlus(context.applicationContext,manager) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    override val id = "mesh"
    override val title = "Octopus Mesh"
    override val tagline = "Your devices find each other, share sensors and work"
    override val icon = Icons.Rounded.Hub
    override val headline = manager.state.map { s -> if (s.running) "LIVE · ${s.alive.size} arm(s) connected" else "Off · pair devices with a code" }
        .stateIn(scope, SharingStarted.Eagerly, "Off · pair devices with a code")
    override val library = MutableStateFlow<List<LibraryItem>>(emptyList())
    override val acceptedMimePrefixes = emptyList<String>()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    init { scope.launch { manager.resumeIfWasOn() } }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val s by manager.state.collectAsState()
        val context = LocalContext.current
        var code by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        var showCode by remember { mutableStateOf(false) }
        var pendingRange by remember { mutableStateOf<String?>(null) }
        var pendingHouse by remember { mutableStateOf(false) }
        val askAudioForRange = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            pendingRange?.let { id -> if (ok) manager.measureDistance(id) }; pendingRange = null
            if (pendingHouse && ok) manager.mapHouse(); pendingHouse = false
        }
        val askAudioForLend = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { manager.setLends(true) }
        val camNode = remember { CameraNode.get(context) }
        val camStatus by camNode.status.collectAsState()
        val camGrants by camNode.grantList.collectAsState()
        val camStarters by camNode.starters.collectAsState()
        var overlayOk by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { overlayOk = android.provider.Settings.canDrawOverlays(context) }
        var camProblems by remember { mutableStateOf(emptyList<app.ultimate.mesh.home.ArmProblem>()) }
        val viewerCode = remember { runCatching { ViewerKeys.code() }.getOrDefault("unavailable") }
        fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        // Arming is a local, explicit tap. Every precondition is checked here and shown if it fails; nothing is armed on a denial.
        fun tryArm() {
            val problems = app.ultimate.mesh.home.ArmPrecheck.check(granted(Manifest.permission.CAMERA), camNode.status.value.config.audio, granted(Manifest.permission.RECORD_AUDIO),
                CameraNodeService.notificationsUsable(context), manager.state.value.running || manager.store.loadCode() != null)
            camProblems = problems
            if (problems.isEmpty() && !camNode.arm()) camProblems = listOf(app.ultimate.mesh.home.ArmProblem.NOTIFICATIONS_BLOCKED)
        }
        val askCameraPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tryArm() }
        fun requestArm() {
            val need = buildList {
                if (!granted(Manifest.permission.CAMERA)) add(Manifest.permission.CAMERA)
                if (camNode.status.value.config.audio && !granted(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (need.isEmpty()) tryArm() else askCameraPerms.launch(need.toTypedArray())
        }
        val camActions = CameraModeActions(
            onArm = ::requestArm, onStop = { camNode.disarm(); camProblems = emptyList() },
            onName = { n -> camNode.controller.updateConfig { it.copy(name = n) } },
            onQuality = { q -> camNode.controller.updateConfig { it.copy(quality = q) } },
            onAudio = { a -> camNode.controller.updateConfig { it.copy(audio = a) } },
            onAway = { a -> camNode.controller.updateConfig { it.copy(policy = if (a) NetworkPolicy.PRIVATE_NETWORK else NetworkPolicy.LOCAL_ONLY) } },
            onApprove = { camNode.grants.approve(it) }, onRevoke = { camNode.grants.revoke(it) }, onForget = { camNode.grants.forget(it) },
            onOpenSettings = { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context) },
            starters = camStarters, onMayStart = { fp, on -> camNode.setMayStart(fp, on) },
            canStartInBackground = overlayOk,
            onAllowBackgroundStart = { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.fromParts("package", context.packageName, null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context) },
        )
        val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { manager.startBluetooth() }
        val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { manager.start(code) }
        fun hasAudio() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // The simple camera screens (see CamerasEasy): "camera" = this phone films, "watch" = this phone shows the others.
        var camMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        var more by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        var tools by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        // The device whose hub is open (everything you can do with that one device), or null for the overview.
        var hubPeer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        var camSettings by remember { mutableStateOf(false) }
        var renaming by remember { mutableStateOf<String?>(null) }
        var joining by remember { mutableStateOf<String?>(null) }
        var armWhenUp by remember { mutableStateOf(false) }
        var askAfterJoin by remember { mutableStateOf<String?>(null) }
        var pairQr by remember { mutableStateOf<String?>(null) }
        val uiScope = rememberCoroutineScope()
        fun startMesh(c: String) {
            code = c
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else manager.start(c)
        }
        // A camera start that had to wait for the mesh: arm as soon as it is up (the owner tapped Start or scanned a code a moment ago).
        LaunchedEffect(armWhenUp, s.running, s.error) {
            if (armWhenUp && s.running) { armWhenUp = false; joining = null; requestArm() }
            else if (armWhenUp && s.error != null) { armWhenUp = false; joining = null }
        }
        fun myPairingQr(c: String): String? = runCatching {
            val key = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ViewerKeys.signer().publicKey)
            app.ultimate.mesh.home.CameraPairing.encode(app.ultimate.mesh.home.CameraPairing.Ticket(c, key, Build.MODEL))
        }.getOrNull()
        androidx.activity.compose.BackHandler(camMode != null || hubPeer != null) { if (camMode != null) camMode = null else hubPeer = null }
        var codeShown by remember { mutableStateOf(false) }
        var shownCode by remember { mutableStateOf<String?>(null) }
        var meshScanning by remember { mutableStateOf(false) }
        // This phone's code for another phone to scan: the mesh code it is on (or remembers, or a new one, starting the mesh with it).
        fun showMyCode() {
            val c = s.code ?: manager.store.loadCode() ?: app.ultimate.mesh.home.CameraPairing.newCode()
            if (!s.running) { joining = "Starting the mesh…"; startMesh(c) }
            shownCode = c; pairQr = myPairingQr(c); codeShown = true
        }
        // Another phone's code was scanned: join its mesh (restarting with that code if this phone was on another one), let that phone
        // watch this one, and, on the camera screen, start the camera once connected.
        fun joinScanned(t: app.ultimate.mesh.home.CameraPairing.Ticket, thenArm: Boolean, askCamera: Boolean = !thenArm) {
            camNode.grants.preApprove(t.viewerKey, t.viewerName)
            // Scanned from My cameras: the other phone is the camera, so ask it to start as soon as it is connected (it still has to tap Start).
            if (askCamera) askAfterJoin = t.viewerName
            if (s.running && s.code == t.code) { if (thenArm) requestArm(); return }
            uiScope.launch {
                joining = "Connecting to ${app.ultimate.mesh.home.DeviceNames.friendly(t.viewerName)}…"
                if (manager.state.value.running) { manager.stop(); var waited = 0; while (manager.state.value.running && waited < 50) { kotlinx.coroutines.delay(100); waited++ } }
                armWhenUp = thenArm; startMesh(t.code)
            }
        }
        LaunchedEffect(s.running, armWhenUp, s.error) { if ((s.running || s.error != null) && !armWhenUp) joining = null }
        val link = LinkInfo(s.running, s.peers.filter { it.id in s.alive }.map { manager.label(it) }, joining)
        LaunchedEffect(askAfterJoin, s.alive, s.peers) {
            val want = askAfterJoin ?: return@LaunchedEffect
            val p = s.peers.firstOrNull { it.id in s.alive && it.name == want } ?: return@LaunchedEffect
            askAfterJoin = null
            if (!p.profile.camOn) manager.askCamera(p.id)
        }
        // Starts this phone's camera: only ever from a tap here (Start camera, or Start in the ask below).
        fun startCameraHere() {
            if (s.running) requestArm()
            else {
                // No mesh yet: start it (with the code this phone has, or a new one) and the camera right after.
                val c = s.code ?: manager.store.loadCode() ?: app.ultimate.mesh.home.CameraPairing.newCode()
                joining = "Starting the mesh…"; armWhenUp = true; startMesh(c)
            }
        }
        // Another of your phones asked for this camera while this screen is open: ask right here.
        val askedBy by CamAsks.pending.collectAsState()
        val asking = askedBy?.let { CamAsks.current() }
        LaunchedEffect(askedBy, camStatus.state.armed) { if (askedBy != null && (camStatus.state.armed || asking == null)) CamAsks.pending.value = null }
        asking?.takeIf { !camStatus.state.armed }?.let { who ->
            CameraAskDialog(who, onStart = { CamAsks.pending.value = null; camMode = "camera"; startCameraHere() }, onNotNow = { CamAsks.pending.value = null })
        }
        if (codeShown) CodeDialog(pairQr, shownCode) { codeShown = false }
        // Connecting another phone from the main screen: scan its code and join its mesh, nothing else (no camera is asked to start).
        if (meshScanning) { CodeScanner({ t -> joinScanned(t, thenArm = false, askCamera = false) }) { meshScanning = false }; return }
        if (camSettings) CameraSettingsDialog({ camSettings = false }) { CameraModeCard(camStatus, camGrants, camProblems, viewerCode, camActions) }
        renaming?.let { id -> val p = s.peers.firstOrNull { it.id == id }
            if (p == null) renaming = null else RenameDialog(manager.label(p), p.name, onSave = { manager.setNickname(id, it); renaming = null }, onClose = { renaming = null }) }
        if (camMode == "camera") {
            CameraPhoneScreen(camStatus, camGrants, camProblems, link,
                busy = s.error?.takeIf { !s.running }?.let { "Couldn't start the mesh: $it" },
                a = CameraPhoneActions(
                    onStart = ::startCameraHere,
                    onStop = { camNode.disarm(); camProblems = emptyList() },
                    onPaired = { t -> joinScanned(t, thenArm = true) },
                    onApprove = { camNode.grants.approve(it) }, onDeny = { camNode.grants.forget(it) },
                    onClose = { camMode = null }, onSettings = { camSettings = true },
                    onShowCode = ::showMyCode,
                ))
            return
        }
        if (camMode == "watch") {
            val server = (context.applicationContext as app.ultimate.UltimateApp).sendServer
            // Coming back to watch: rejoin the mesh with the code this phone already has.
            LaunchedEffect(Unit) { if (!manager.state.value.running) manager.store.loadCode()?.let { startMesh(it) } }
            Box(Modifier.fillMaxSize()) {
            WatchScreen(manager, server, link, WatchActions(
                onClose = { camMode = null },
                onShowCode = ::showMyCode,
                onScanned = { t -> joinScanned(t, thenArm = false) },
                onWatch = { manager.viewCamera(it) }, onStopWatching = { manager.stopViewingCamera(it) }, onDismissNotice = { manager.dismissNotice(it) },
                onOpenHub = { id -> camMode = null; hubPeer = id },
            ))
            MeshToast(s.toast) { manager.dismissToast() }
            }
            return
        }
        val sendSrv = (context.applicationContext as app.ultimate.UltimateApp).sendServer
        val camTickNow by sendSrv.camTick.collectAsState()
        val liveTracks by LiveTracks.tracks.collectAsState()
        val mutedPeers by LiveTracks.muted.collectAsState()
        hubPeer?.let { id ->
            val p = s.peers.firstOrNull { it.id == id }
            if (p == null) { hubPeer = null; return@let }
            val alive = p.id in s.alive
            val tick = camTickNow
            val picture = if (tick >= 0 && p.id in s.viewing) sendSrv.cams.get(manager.camId(p.id)) else null
            val r = s.remote
            Box(Modifier.fillMaxSize()) {
            DeviceHub(p, HubView(
                label = manager.label(p),
                status = if (alive) "Connected via ${Reach.via(p.host).label} · ${p.rttMs.toInt()} ms" else "Out of reach",
                alive = alive, camOn = p.profile.camOn, watching = p.id in s.viewing, liveVideo = liveTracks[p.id]?.video != null, picture = picture,
                quality = s.camQuality[p.id], muted = p.id in mutedPeers, asked = p.id in s.asked, camNote = s.camNotes[p.id],
                torchLit = RemoteMath.torchLit(p.profile.torch, s.torchTapped[p.id], System.currentTimeMillis()), ringing = p.id in s.ringing,
                recording = r != null && r.peerId == p.id && (r.phase == MeshManager.RemoteRecording.Phase.Starting || r.phase == MeshManager.RemoteRecording.Phase.Recording),
                battery = p.battery?.let { b -> (if (b <= 1.0) b * 100 else b).toInt() },
                distance = s.distances[p.id]?.let { "%.1f m away (measured by sound)".format(it.first) } ?: s.bleBands[p.id]?.let { "Bluetooth: ${it.label}" },
                health = if (p.profile.camOn) cameraHealthLine(p.profile.health) else null,
                about = p.profile.describe(),
            ), HubActions(
                onClose = { hubPeer = null }, onRename = { renaming = p.id },
                onWatch = { on -> if (on) manager.viewCamera(p.id) else manager.stopViewingCamera(p.id) },
                onAskCamera = { manager.askCamera(p.id) }, onStopCamera = { manager.stopRemoteCamera(p.id) },
                onQuality = { q -> manager.setCamQuality(p.id, q) }, onMute = { m -> LiveTracks.setMuted(p.id, m) },
                onFlip = { manager.flipCamera(p.id) },
                onSnapshot = {
                    val cam = sendSrv.cams.get(manager.camId(p.id))
                    val saved = cam?.let { CamSnapshot.save(context, manager.label(p), it.frame) }
                    android.widget.Toast.makeText(context, if (saved != null) "Saved to Pictures/Ultimate" else "No picture to save yet", android.widget.Toast.LENGTH_SHORT).show()
                },
                onTorch = { on -> manager.torch(p.id, on) }, onRing = { on -> manager.ring(p.id, on) },
                onSay = { t -> manager.say(p.id, t) }, onClip = { t -> manager.sendClip(p.id, t) },
                onRange = { if (hasAudio()) manager.measureDistance(p.id) else { pendingRange = p.id; askAudioForRange.launch(Manifest.permission.RECORD_AUDIO) } },
                onRecord = { start -> if (start) manager.recordOn(p.id) else manager.stopRemoteRecording() },
            )) {
                s.remote?.takeIf { it.peerId == p.id }?.let { rr -> RemotePanel(rr, onStop = { manager.stopRemoteRecording() }, onSave = {
                    val name = manager.saveRecordingCsv()
                    android.widget.Toast.makeText(context, if (name != null) "Saved $name to Downloads/Ultimate" else "Couldn't save the recording", android.widget.Toast.LENGTH_SHORT).show()
                }, onDismiss = { manager.dismissRemote() }) }
                if (s.range !is MeshManager.RangeState.Idle) RangePanel(s.range) { manager.clearRange() }
            }
            MeshToast(s.toast) { manager.dismissToast() }
            }
            return
        }
        // A clock for the device remotes: a tapped button trusts the tap for a few seconds, then what the device reports.
        var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1_000); nowMs = System.currentTimeMillis() } }
        // A "wants to see this camera" notification opens straight on the camera screen.
        LaunchedEffect(launch) { if (launch.source == "camera" && !launch.consumed) { launch.consumed = true; camMode = "camera" } }
        // From the home screen's Devices card: straight to that device's controls.
        LaunchedEffect(launch) { MeshDevices.hubOf(launch.source)?.let { id -> if (!launch.consumed) { launch.consumed = true; camMode = null; hubPeer = id } } }
        Scaffold(topBar = {
            TopAppBar(title = { Text("Octopus Mesh") }, navigationIcon = {
                IconButton(onClick = onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            })
        }) { pad ->
          Box(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (s.running) item { LiveBar(s) { manager.stop() } }
                // The octopus: one arm per device, pointing where the device map put it and reaching as far as it really is. Tap an arm to open that device.
                item { OctopusCanvas(s, s.peers.associate { it.id to manager.label(it) }, onTap = { hubPeer = it }, Modifier.fillMaxWidth().height(280.dp)) }
                if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) item {
                    CameraChoice(camStatus.state.armed, s.peers.count { it.id in s.alive && it.profile.camOn }, onCamera = { camMode = "camera" }, onWatch = { camMode = "watch" })
                }
                // No shared Wi-Fi (in the car): one phone makes a network, the others join it.
                item { CarNetworkSection() }
                if (!s.running) item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // The quick way: one phone shows its code, the other scans it. Both end up on the same mesh, already trusted.
                        Text("Connect your other phone", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text("On one phone tap Show my code, on the other tap Scan a code. That's it: no typing.", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(::showMyCode, Modifier.weight(1f)) { Text("Show my code") }
                            OutlinedButton({ meshScanning = true }, Modifier.weight(1f)) { Text("Scan a code") }
                        }
                        Text("Or type it yourself", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                        Text("Type the same pairing code on each of your devices. Only devices with the code can see this phone or send it anything, and everything they exchange is encrypted with it. Nothing listens until you press Start.",
                            style = MaterialTheme.typography.bodySmall)
                        if (code.trim().length >= 6) { val bits = MeshWire.codeBits(code.trim()); Text(if (bits < 40) "This code is short enough to be guessed by someone who records your Wi-Fi. A longer one (a few words) is much safer." else "Code strength: good.", style = MaterialTheme.typography.labelSmall, color = if (bits < 40) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
                        LiquidInput(code, { code = it }, "Pairing code (6 or more)", {
                                if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else manager.start(code)
                            }, sendLabel = "Start", sendEnabled = code.trim().length >= 6)
                        s.code?.let { Text("This phone remembers a code. Start with it by typing it again, or forget it.", style = MaterialTheme.typography.labelSmall) }
                        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        if (s.known.isNotEmpty()) TextButton({ manager.forgetEverything() }) { Text("Forget the code and ${s.known.size} known device(s)") }
                        Text("Works best when your phones are on the same Wi-Fi. No Wi-Fi? Use Car network above.", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    // Your devices: one compact row each. Tap to open everything you can do with it.
                    item { Text("Your devices", Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    if (s.peers.isEmpty()) item {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No other devices yet. Tap Show my code here and Scan a code on your other phone.", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(::showMyCode, Modifier.weight(1f)) { Text("Show my code") }
                                OutlinedButton({ meshScanning = true }, Modifier.weight(1f)) { Text("Scan a code") }
                            }
                        }
                    } else item {
                        TextButton({ codeShown = false; showMyCode() }, Modifier.padding(horizontal = 8.dp)) { Text("Add another device") }
                    }
                    items(s.peers, key = { "row-" + it.id }) { p ->
                        DeviceRow(manager.label(p), deviceLine(p, s, liveTracks[p.id]?.video != null), p.id in s.alive, p.id in s.viewing && p.profile.camOn) { hubPeer = p.id }
                    }
                    if (s.strangersNearby.isNotEmpty()) item {
                        Text("${s.strangersNearby.size} device(s) with your code are nearby over Bluetooth (${s.strangersNearby.first().label}) but not reachable over Wi-Fi. Put both phones on the same Wi-Fi, or turn on a hotspot on one and join it from the other.",
                            Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    item { ThisPhone(s, showCode, { showCode = !showCode },
                        onLend = { on -> if (on && !hasAudio()) askAudioForLend.launch(Manifest.permission.RECORD_AUDIO) else manager.setLends(on) },
                        onStopRecording = { manager.stopLocalRecording() },
                        onAccept = { manager.setAccepts(it) },
                        onBluetooth = { if (Build.VERSION.SDK_INT >= 31) askBluetooth.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) else askBluetooth.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)) }) }
                    item { MeshSummary(s) }
                }
                // Things you use now and then, folded away until you want them.
                item { Accordion("More tools", "Add any screen · Map my devices · Away from home", tools) { tools = !tools } }
                if (tools) {
                    item { Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { AnyScreenCard() } }
                    if (s.running) item {
                        LaunchedEffect(Unit) { manager.loadHouse() }
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            var tracking by remember { mutableStateOf(false) }
                            androidx.compose.runtime.DisposableEffect(tracking) { manager.trackYou(tracking); onDispose { manager.trackYou(false) } }
                            HouseMapCard(s.house, s.peers.count { it.id in s.alive }, s.peers.filter { it.id in s.alive }.all { it.profile.lends },
                                onMap = { if (hasAudio()) manager.mapHouse() else { pendingHouse = true; askAudioForRange.launch(Manifest.permission.RECORD_AUDIO) } },
                                you = s.you, youNote = s.youNote, tracking = tracking, onTrack = { tracking = it })
                        }
                    }
                    item { AnywhereCard(manager) }
                }
                // Developer tools only: everyday camera settings live behind the gear on the camera screen.
                item { Accordion("Advanced", "Developer tools: share-work tests, add by address, log", more) { more = !more } }
                if (more) {
                    if (s.running) item {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Share work", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { manager.run(20_000) }) { Text("Reflex task") }
                                FilledTonalButton(onClick = { manager.run(3_000_000) }) { Text("Heavy task") }
                                FilledTonalButton(onClick = { manager.run(1_500_000, 12) }) { Text("Burst ×12") }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(address, { address = it }, label = { Text("Add by address (ip:port)") }, singleLine = true, modifier = Modifier.weight(1f))
                                TextButton(onClick = { manager.addAddress(address); address = "" }, enabled = address.isNotBlank()) { Text("Add") }
                            }
                            Text("Key ${s.fingerprint} · this phone ${"%.1f".format(s.capacity)} units/ms · port ${s.port}" +
                                (s.stats?.let { " · sent ${it.sent} recv ${it.received} refused ${it.rejected}" } ?: ""),
                                style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                    items(s.log) { Text(it, Modifier.padding(horizontal = 16.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            MeshToast(s.toast) { manager.dismissToast() }
          }
        }
    }

    /** "Live · 75% · in the same room": one line saying how a device is right now. */
    private fun deviceLine(p: MeshNode.Peer, s: MeshManager.State, live: Boolean): String {
        if (p.id !in s.alive) return "Out of reach"
        val cam = when { p.profile.camOn && p.id in s.viewing -> if (live) "Live" else "Watching"; p.profile.camOn -> "Camera on"; else -> "Connected" }
        val battery = p.battery?.let { b -> "${(if (b <= 1.0) b * 100 else b).toInt()}%" }
        val near = s.distances[p.id]?.let { "%.1f m".format(it.first) } ?: s.bleBands[p.id]?.label
        return listOfNotNull(cam, battery, near).joinToString(" · ")
    }

    @Composable private fun NoticeCard(text: String, onDismiss: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            TextButton(onDismiss) { Text("OK") }
        }
    }

    @Composable private fun ThisPhone(s: MeshManager.State, showCode: Boolean, onToggleCode: () -> Unit, onLend: (Boolean) -> Unit, onStopRecording: () -> Unit, onBluetooth: () -> Unit, onAccept: (Boolean) -> Unit = {}) {
        Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("This phone: ${app.ultimate.mesh.home.DeviceNames.friendly(s.selfName)}", style = MaterialTheme.typography.titleSmall)
            Text(s.profile.describe(), style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lend this phone to my other devices", style = MaterialTheme.typography.bodyMedium)
                    Text("Lets your paired devices record this phone's motion sensors and measure distance to it with sound. Off, it is never asked. Every use shows here, in the notification and in Live now.",
                        style = MaterialTheme.typography.labelSmall)
                }
                Switch(s.lends, onLend)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Accept what my devices send", style = MaterialTheme.typography.bodyMedium)
                    Text("Apps, links and files you fling from your other phones (drag an app on the home screen, or Share › Send to my other phone). Each one arrives as a notification; nothing opens by itself. Files go to Downloads/Ultimate.",
                        style = MaterialTheme.typography.labelSmall)
                }
                Switch(s.accepts, onAccept)
            }
            s.recordingFor?.let { who ->
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recording this phone's motion for $who", Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onStopRecording) { Text("Stop") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.bleNote ?: if (s.bleBands.isNotEmpty() || s.strangersNearby.isNotEmpty()) "Bluetooth: listening and advertising" else "Bluetooth: on", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                if (s.bleNote != null) TextButton(onBluetooth) { Text("Allow Bluetooth") }
            }
            s.code?.let { c -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pairing code: " + if (showCode) c else "••••••", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                TextButton(onToggleCode) { Text(if (showCode) "Hide" else "Show") }
            } }
        }
    }

    @Composable private fun MeshSummary(s: MeshManager.State) {
        val live = s.peers.filter { it.id in s.alive }
        val text = when {
            !s.running -> ""
            live.isEmpty() -> "Only this phone so far. Each phone you add brings its own sensors, microphone, speaker and processor."
            else -> "${live.size + 1} devices working together · about ${"%.1f".format(s.meshPower)}× this phone's speed on shared tasks · " +
                "${live.count { it.profile.canRecordMotion } + (if (s.lends && s.profile.canRecordMotion) 1 else 0)} can record motion, ${live.count { it.profile.canRange }} can be measured by sound"
        }
        if (text.isNotEmpty()) Text(text, Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodySmall)
    }

    private fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

    @Composable private fun RemotePanel(r: MeshManager.RemoteRecording, onStop: () -> Unit, onSave: () -> Unit, onDismiss: () -> Unit) {
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Motion recording on ${r.peerName}", style = MaterialTheme.typography.titleSmall)
                Text(when (r.phase) {
                    MeshManager.RemoteRecording.Phase.Starting -> "Starting…"
                    MeshManager.RemoteRecording.Phase.Recording -> "Recording · ${clock(r.ms)} · ${r.rows} readings"
                    MeshManager.RemoteRecording.Phase.Stopping -> "Stopping…"
                    MeshManager.RemoteRecording.Phase.Fetching -> "Receiving the recording · ${r.fetched} of ${r.total}"
                    MeshManager.RemoteRecording.Phase.Done -> "Done · ${clock(r.ms)} · ${r.rows} readings"
                    MeshManager.RemoteRecording.Phase.Failed -> "Failed"
                }, style = MaterialTheme.typography.bodyMedium)
                if (r.phase == MeshManager.RemoteRecording.Phase.Fetching && r.total > 0) LinearProgressIndicator(progress = { r.fetched / r.total.toFloat() }, Modifier.fillMaxWidth())
                if (r.phase == MeshManager.RemoteRecording.Phase.Recording || r.phase == MeshManager.RemoteRecording.Phase.Done) {
                    Text("ESTIMATE · ${r.reps} repetitions in ${r.sets.size} set(s) · active ${clock((r.activeSeconds * 1000).toLong())} · intensity ${"%.1f".format(r.rms)} m/s²", style = MaterialTheme.typography.bodySmall)
                    r.sets.forEachIndexed { i, st ->
                        Text("Set ${i + 1}: ${st.reps} reps" + (if (st.perMinute > 0) " at about ${st.perMinute.toInt()} a minute" else "") + " · from ${clock((st.startS * 1000).toLong())} for ${st.endS.toInt() - st.startS.toInt()} s", style = MaterialTheme.typography.labelSmall)
                    }
                    if (r.keptInMovement) Text("Kept in Movement, where it can be analysed further and asked about.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Counted from how the phone moved, not which exercise it was; it depends on where the phone sat and has not been checked against a human count.", style = MaterialTheme.typography.labelSmall)
                }
                r.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.phase == MeshManager.RemoteRecording.Phase.Recording) Button(onStop) { Text("Stop and save") }
                    if (r.phase == MeshManager.RemoteRecording.Phase.Done) Button(onSave) { Text("Save as CSV") }
                    if (r.phase != MeshManager.RemoteRecording.Phase.Fetching && r.phase != MeshManager.RemoteRecording.Phase.Stopping) TextButton(onDismiss) { Text(if (r.phase == MeshManager.RemoteRecording.Phase.Recording) "Hide" else "Close") }
                }
            }
        }
    }

    @Composable private fun RangePanel(state: MeshManager.RangeState, onClose: () -> Unit) {
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (state) {
                    is MeshManager.RangeState.Measuring -> { Text("Measuring distance to ${state.peerName}…", style = MaterialTheme.typography.titleSmall); Text("Run ${state.run} of ${state.of}. Both phones play a high chirp you should barely hear. Keep them still and the media volume up.", style = MaterialTheme.typography.bodySmall); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    is MeshManager.RangeState.Result -> {
                        Text("${"%.2f".format(state.metres)} m to ${state.peerName}", style = MaterialTheme.typography.headlineSmall)
                        Text("MEASURED with sound · ${state.runs} run(s)" + (if (state.runs > 1) " · spread ${(state.spreadMetres * 100).toInt()} cm" else "") + " · ${if (state.confidence == PeerRange.Confidence.Good) "clear" else "rough"}", style = MaterialTheme.typography.labelMedium)
                        Text(state.note + ". Timing resolves a few millimetres; real accuracy depends on the room and on how far each phone's speaker and microphone reach, and has not been verified on these phones.", style = MaterialTheme.typography.labelSmall)
                        TextButton(onClose) { Text("Close") }
                    }
                    is MeshManager.RangeState.Failed -> {
                        Text("Couldn't measure the distance to ${state.peerName}", style = MaterialTheme.typography.titleSmall)
                        Text(state.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton(onClose) { Text("Close") }
                    }
                    MeshManager.RangeState.Idle -> Unit
                }
            }
        }
    }

    @Composable private fun LiveBar(s: MeshManager.State, onStop: () -> Unit) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF3A0D2E)).padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics { contentDescription = "Mesh is live and listening on the local network" },
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(Color(0xFFFF4F9A), RoundedCornerShape(5.dp)))
            Spacer(Modifier.width(8.dp))
            Text("MESH LIVE · listening on Wi-Fi · ${s.alive.size} connected" + if (s.busy > 0) " · ${s.busy} running" else "",
                color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onStop) { Text("Disconnect", color = Color(0xFFFFB3D1)) }
        }
    }

    /**
     * The phone is the mantle; each of your devices is an arm. Arms point where your device map placed that device and reach as far as it
     * is (measured by sound, else Bluetooth); without a map an arm keeps its own place in the fan and the caption says so. The tip
     * glows faster when the link answers quickly, work travels along the arm as light, and tapping an arm opens that device.
     */
    @Composable private fun OctopusCanvas(s: MeshManager.State, names: Map<String, String>, onTap: (String) -> Unit, modifier: Modifier) {
        val t by rememberInfiniteTransition(label = "sway").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6_000, easing = LinearEasing)), label = "t")
        val skin = if (s.running) Color(0xFFFF6FA8) else Color(0xFF6B6B7A)
        val positions = ((s.house as? MeshManager.HouseState.Done)?.result as? HouseLayout.Result.Map)?.at?.mapValues { (_, p) -> p.x to p.y }.orEmpty()
        val arms = remember(s.peers, positions, s.distances, s.bleBands, s.selfId) {
            OctopusMath.arms(s.selfId, s.peers.map { it.id to it.rttMs }, positions, s.distances, s.bleBands, System.currentTimeMillis())
        }
        val density = androidx.compose.ui.platform.LocalDensity.current
        BoxWithConstraints(modifier.background(Color(0xFF0D0B14))) {
            val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
            val c = Offset(w / 2, h * 0.40f)
            val longest = minOf(w / 2, h * 0.58f) * 0.88f
            // Where each arm ends (without its sway), for the names and for taps.
            val tips = arms.associate { a -> a.id to Offset(c.x + cos(a.angle).toFloat() * longest * a.reach.toFloat(), c.y + sin(a.angle).toFloat() * longest * a.reach.toFloat()) }
            val reach = with(density) { 56.dp.toPx() }
            Canvas(Modifier.fillMaxSize().pointerInput(tips) {
                detectTapGestures { pos -> tips.minByOrNull { (it.value - pos).getDistance() }?.takeIf { (it.value - pos).getDistance() < reach }?.let { onTap(it.key) } }
            }) {
                val now = System.currentTimeMillis()
                // Faint stubs fill out the octopus when you have few devices: shape only, nothing to tap.
                for (i in arms.size until 6) {
                    val ang = OctopusMath.slot(i, 6).toFloat()
                    tentacle(c, Offset(c.x + cos(ang) * 40f, c.y + sin(ang) * 40f + 20f), Offset(c.x + cos(ang) * longest * 0.35f, c.y + sin(ang) * longest * 0.35f), skin.copy(alpha = 0.15f), base = 12f)
                }
                arms.forEachIndexed { i, a ->
                    val peer = s.peers.firstOrNull { it.id == a.id }
                    val alive = a.id in s.alive
                    val tip = tips.getValue(a.id)
                    val sway = sin(t + i * 0.9f) * (if (alive) 14f else 4f)
                    val normal = Offset(-sin(a.angle).toFloat(), cos(a.angle).toFloat())
                    val end = if (alive) tip + normal * sway else tip + Offset(0f, longest * 0.12f)
                    val ctrl = Offset((c.x + end.x) / 2, (c.y + end.y) / 2) - normal * (sway * 2 + 24f)
                    val color = if (alive) skin else Color(0xFF55505E)
                    tentacle(c, ctrl, end, color, base = 16f + (peer?.capacity?.toFloat()?.coerceIn(0f, 30f) ?: 0f) * 0.4f)
                    val glow = if (alive) 0.5f + 0.5f * sin(t * a.pulseHz.toFloat() * 4f) else 0f
                    drawCircle(Color(0xFFFFF2A8).copy(alpha = 0.25f + 0.35f * glow), 18f + 6f * glow, end)
                    drawCircle(color, 11f, end)
                    s.flows.filter { it.to == a.id }.forEach { f ->
                        val k = ((now - f.at) / 900f).coerceIn(0f, 1f)
                        drawCircle(Color(0xFFFFF2A8).copy(alpha = 1 - k), 9f, bez(c, ctrl, end, k))
                    }
                }
                val pulse = 1f + 0.04f * sin(t * 2)
                drawCircle(skin.copy(alpha = 0.25f), 70f * pulse, c)
                drawCircle(skin, 52f * pulse, c)
                if (s.flows.any { it.to == s.selfId }) drawCircle(Color(0xFFFFF2A8), 18f, c)
                drawCircle(Color(0xFF0D0B14), 7f, Offset(c.x - 18f, c.y - 10f)); drawCircle(Color(0xFF0D0B14), 7f, Offset(c.x + 18f, c.y - 10f))
            }
            // Names at the tips, so you know which arm is which before you tap it.
            arms.forEach { a ->
                val tip = tips.getValue(a.id)
                Text(names[a.id] ?: a.id, Modifier.offset { androidx.compose.ui.unit.IntOffset((tip.x - 60.dp.toPx()).toInt(), (tip.y + 14.dp.toPx()).toInt()) }.width(120.dp),
                    color = if (a.id in s.alive) Color.White else Color(0xFF9A94A6), fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
            }
            if (arms.isNotEmpty()) Text(if (arms.any { it.placed }) "Arms point where your device map put each device. Tap one to open it."
                else "Arm length shows how far each device is. Map your devices (More tools) to point the arms. Tap an arm to open it.",
                Modifier.align(Alignment.BottomCenter).padding(8.dp), color = Color(0xFF9A94A6), fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }

    private fun bez(a: Offset, c: Offset, b: Offset, k: Float): Offset {
        val u = 1 - k
        return Offset(u * u * a.x + 2 * u * k * c.x + k * k * b.x, u * u * a.y + 2 * u * k * c.y + k * k * b.y)
    }

    /** A tapering arm drawn as overlapping discs: cheap, and reads as flesh rather than a network edge. */
    private fun DrawScope.tentacle(a: Offset, c: Offset, b: Offset, color: Color, base: Float) {
        val steps = 28
        for (j in 0..steps) {
            val k = j / steps.toFloat()
            drawCircle(color, base * (1 - k * 0.8f), bez(a, c, b, k))
        }
    }

    /**
     * Reaching your devices when they are not on the same Wi-Fi: this phone's addresses, whether it is on a private network of your
     * own (Tailscale or another VPN), and how to set that up. Ultimate runs no server: the devices talk directly over that network.
     */
    @Composable private fun AnywhereCard(manager: MeshManager) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val own = androidx.compose.runtime.remember { manager.ownAddresses() }
        val onPrivate = own.any { it.second == Reach.Via.Tailscale || it.second == Reach.Via.Vpn }
        val tailscale = androidx.compose.runtime.remember { context.packageManager.getLaunchIntentForPackage("com.tailscale.ipn") }
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Away from home (optional)", style = MaterialTheme.typography.titleSmall)
                Text(if (onPrivate) "This phone is on a private network of yours, so your other devices on it can reach it from anywhere: sending, and your helper's visits. To watch a camera from anywhere too, open Camera settings on that phone and switch on Away from home too."
                    else "Not needed at home: on the same Wi-Fi your phones find each other by themselves, with nothing else to install. Only to watch a camera from somewhere else (work, a trip), put them on a private network of your own: install Tailscale (free) on each device and sign in to the same account. Ultimate then finds them on it, with no server of ours in between; everything stays sealed with your pairing code.",
                    style = MaterialTheme.typography.bodySmall)
                if (own.isNotEmpty()) Text("This phone: " + own.joinToString(" · ") { (a, v) -> "$a (${v.label})" }, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tailscale != null) FilledTonalButton({ context.startActivity(tailscale) }) { Text("Open Tailscale") }
                    else FilledTonalButton({ runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=com.tailscale.ipn")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context) }) { Text("Get Tailscale") }
                }
                Text("Cameras are only ever shown from devices whose owner turned sharing on there, and that device shows that it is being watched.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
