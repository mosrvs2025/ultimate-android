package app.ultimate.drive

import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.orSay
import app.ultimate.core.PopOut
import app.ultimate.launcher.PlayerStrip
import app.ultimate.launcher.rememberTrack
import app.ultimate.launcher.openPlayer
import app.ultimate.launcher.sendTransport
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableIntStateOf
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.RadioButton
import app.ultimate.core.alive.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Thumb
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Drive mode: a screen for the car with big buttons (home, work, say where to go, music, phone), your speed, and the dash cam. It
 * notices you are driving from your car's Bluetooth, and from GPS while it is open.
 */
class DriveTool(private val app: UltimateApp) : Tool {
    override val id = "drive"
    override val title = "Drive"
    override val tagline = "Drive mode with big buttons, your speed and a dash cam that keeps the clip when something happens"
    override val icon = Icons.Rounded.DirectionsCar
    override val acceptedMimePrefixes = emptyList<String>()
    private val store by lazy { DriveStore.get(app) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override val headline: StateFlow<String> by lazy {
        store.kept.map { k -> if (k.isEmpty()) "Drive mode · Dash cam" else "${k.size} kept dash cam clip${if (k.size == 1) "" else "s"}" }
            .stateIn(scope, SharingStarted.Eagerly, "Drive mode · Dash cam")
    }

    override val library: StateFlow<List<LibraryItem>> by lazy {
        store.kept.map { k -> k.map { c ->
            LibraryItem("drive:${c.uri}", id, "Dash cam · ${c.why}", when0(c.atMs), c.atMs, c.bytes, 0, c.uri, Thumb.Image(c.uri),
                listOf("Kept because" to c.why, "Recorded" to when0(c.atMs), "Size" to DriveText.size(c.bytes)), "video/mp4")
        } }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    }

    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean): Boolean {
        val uri = id.removePrefix("drive:")
        if (deleteFile) { val gone = withContext(Dispatchers.IO) { runCatching { app.contentResolver.delete(Uri.parse(uri), null, null) }.isSuccess }; if (!gone) return false }
        store.removeKept(uri); return true
    }

    override suspend fun refresh() {
        // Clips deleted in the gallery are dropped from the list.
        val gone = withContext(Dispatchers.IO) { store.kept.value.filter { c -> runCatching { app.contentResolver.openFileDescriptor(Uri.parse(c.uri), "r")?.close(); false }.getOrDefault(true) } }
        gone.forEach { store.removeKept(it.uri) }
    }

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = DriveScreen(store, launch, onExit)
}

private fun when0(ms: Long) = SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

private val Bg = Color(0xFF05070A)
private val Card = Color(0xFF141A22)
private val Dim = Color(0xFFA9B3C1)
private val Accent = Color(0xFF39D0C3)
private val Rec = Color(0xFFFF4757)

private enum class Page { Drive, Settings, Clips, Trips }

private const val POP_OWNER = "drive"

/** The floating window's two buttons: the same as the notification's. */
private fun popActions(context: Context): List<android.app.RemoteAction> {
    fun act(icon: Int, title: String, what: String, action: String, code: Int) = android.app.RemoteAction(
        android.graphics.drawable.Icon.createWithResource(context, icon), title, what,
        android.app.PendingIntent.getService(context, code, android.content.Intent(context, DashCamService::class.java).setAction(action), android.app.PendingIntent.FLAG_IMMUTABLE))
    return listOf(
        android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(context, app.ultimate.R.drawable.ic_pip_mic), "Talk", "Ask or say what to do",
            android.app.PendingIntent.getActivity(context, 96, app.ultimate.voice.VoiceActivity.intent(context), android.app.PendingIntent.FLAG_IMMUTABLE)),
        act(app.ultimate.R.drawable.ic_pip_save, "Keep this", "Keep the clip around now in your gallery", DashCamService.ACTION_KEEP, 94),
        act(app.ultimate.R.drawable.ic_pip_stop, "Stop", "Stop the dash cam", DashCamService.ACTION_STOP, 95),
    )
}

private fun Context.granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
@Composable
private fun DriveScreen(store: DriveStore, launch: ToolLaunch, onExit: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val s by store.settings.collectAsState()
    val dash by DashCam.state.collectAsState()
    LaunchedEffect(Unit) {
        val missed = DriveSignal.dashInterrupted(context)
        if (missed != null) withContext(Dispatchers.IO) { DriveSignal.inspectExit(context,missed) }
    }
    val road by DashCam.road.collectAsState()
    // Search opens a drive's Wi-Fi list straight away.
    val wifiOf = remember { launch.source?.takeIf { !launch.consumed && it.startsWith(RoadStore.WIFI_LINK) }?.removePrefix(RoadStore.WIFI_LINK)?.toLongOrNull() }
    var page by remember { mutableStateOf(if (wifiOf != null) Page.Trips else Page.Drive) }
    BackHandler(enabled=page!=Page.Drive) { page=Page.Drive }

    // The screen stays on while Drive mode shows, and Do Not Disturb (if you chose it) is on only while it is open.
    DisposableEffect(s.quiet) {
        view.keepScreenOn = true
        if (s.quiet) DriveQuiet.on(context)
        onDispose { view.keepScreenOn = false; DriveQuiet.restore(context) }
    }

    // GPS while Drive mode is open: the speed, and noticing a drive when the car's Bluetooth is not known.
    var located by remember { mutableStateOf(context.granted(Manifest.permission.ACCESS_FINE_LOCATION)) }
    var fixNs by remember { mutableStateOf<Long?>(null) }
    var checkNs by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtimeNanos()) }
    LaunchedEffect(Unit) { while (true) { checkNs = android.os.SystemClock.elapsedRealtimeNanos(); delay(500) } }
    val fresh = BlueprintClock.fresh(fixNs, checkNs)
    var mps by remember { mutableStateOf<Float?>(null) }
    var bearing by remember { mutableStateOf<Float?>(null) }
    val detector = remember { DriveDetector() }
    val cues = remember { DriveCues() }
    var parking by remember { mutableStateOf(false) }
    var placeFix by remember { mutableStateOf<android.location.Location?>(null) }
    var checkLights by remember { mutableStateOf(false) }
    LaunchedEffect(dash.startedMs) {
        if (dash.startedMs <= 0L) return@LaunchedEffect
        val lights = DriveCues()
        try {
            while (true) {
                val current = DashCam.road.value
                val tick = android.os.SystemClock.elapsedRealtimeNanos()
                val seen = current.view?.let { DashHealth.fresh(System.currentTimeMillis(), it.atMs) } == true
                if (lights.checkLights(tick / 1_000_000L, current.dark && seen && current.available == true,
                        mps?.takeIf { BlueprintClock.fresh(fixNs, tick) } ?: 0f)) {
                    checkLights = true
                    delay(8_000)
                    break
                }
                delay(1_000)
            }
        } finally { checkLights = false }
    }
    var driving by remember { mutableStateOf(CarLink.connected) }
    // Your car, as Bluetooth reports it now (also one that connected before Ultimate was running).
    val car by DriveSignal.car.collectAsState()
    LaunchedEffect(Unit) { DriveSignal.checkConnected(context) }
    LaunchedEffect(car) { detector.onCar(CarLink.connected || car != null); driving = detector.state.driving }
    DisposableEffect(located) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val l = LocationListener { loc ->
            val tick = android.os.SystemClock.elapsedRealtimeNanos()
            if (!BlueprintClock.fresh(loc.elapsedRealtimeNanos, tick) || loc.elapsedRealtimeNanos <= (fixNs ?: 0L)) return@LocationListener
            placeFix = loc.takeIf { it.hasAccuracy() && it.accuracy in 0f..25f }?.let { android.location.Location(it) }
            parking = cues.parking(loc.elapsedRealtimeNanos / 1_000_000L,
                    if (loc.hasSpeed()) loc.speed else -1f, if (loc.hasAccuracy()) loc.accuracy else -1f)
            fixNs = loc.elapsedRealtimeNanos
            checkNs = tick
            if (!loc.hasSpeed()) mps = null
            bearing = loc.takeIf { it.hasBearing() && it.hasSpeed() && it.speed >= 2f }?.bearing; if (loc.hasSpeed()) { mps = loc.speed; detector.onSpeed(System.currentTimeMillis(), loc.speed); driving = detector.state.driving } }
        if (located) runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, l, Looper.getMainLooper()) }
        onDispose { runCatching { lm.removeUpdates(l) } }
    }

    // Asking for what the dash cam needs, only when you tap Record (or tapped the "start the dash cam" notification).
    var wantCam by remember { mutableStateOf<Boolean?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        located = context.granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val cameraRequested = wantCam != null
        val byDrive = wantCam == true
        wantCam = null
        if (cameraRequested && context.granted(Manifest.permission.CAMERA)) DashCamService.start(context, byDrive)
    }
    val askTrip = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        located = context.granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (located) store.update { it.copy(autoTrip=true,trips=true) }
        else TripGpsService.message.value="Precise location is needed for GPS trips."
    }
    LaunchedEffect(s.autoTrip,s.trips,located) {
        if (s.autoTrip && s.trips && located) TripGpsService.start(context)
        else if (!s.autoTrip || !s.trips) TripGpsService.end(context)
    }
    fun leaveDrive() {
        if (CarLink.connected || car?.marked==true) CarLink.showReturn(context)
        onExit()
    }
    BackHandler(enabled=page==Page.Drive) { leaveDrive() }
    fun record(byDrive: Boolean) {
        val need = buildList {
            add(Manifest.permission.CAMERA); add(Manifest.permission.ACCESS_COARSE_LOCATION); add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (s.sound || s.cabinReminder) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filterNot { context.granted(it) }
        if (need.isEmpty()) DashCamService.start(context, byDrive) else { wantCam = byDrive; ask.launch(need.toTypedArray()) }
    }

    // Opened from the car's notification with the dash cam: start it (once).
    LaunchedEffect(launch) {
        if (!launch.consumed && launch.source == CarLink.SOURCE_CAM && !DashCamService.on) record(byDrive = true)
        launch.consumed = true
    }
    // "Start automatically": as soon as Drive mode can tell you are driving.
    var offered by remember { mutableStateOf(false) }
    LaunchedEffect(driving, s.dashStart) {
        if (launch.source != CarLink.SOURCE_RETURN && driving && s.dashStart == DashStart.Auto && !DashCamService.on && context.granted(Manifest.permission.CAMERA)) DashCamService.start(context, byDrive = true)
    }

    // While the dash cam records, leaving Ultimate (Home, or switching apps) pops the live picture out into a small floating window.
    DisposableEffect(dash.recording) {
        if (dash.recording) PopOut.offer(PopOut.Offer(POP_OWNER, 16, 9, popActions(context)))
        else PopOut.withdraw(POP_OWNER)
        onDispose { PopOut.withdraw(POP_OWNER) }
    }
    val popped by PopOut.active.collectAsState()
    if (popped) { PopOutView(dash, road); return }

    Box(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
        when (page) {
            Page.Drive -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    DrivePage(store, s, dash, road, mps.takeIf { fresh }, bearing.takeIf { fresh }, driving, located, offered, parking && fresh, checkLights, placeFix.takeIf { fresh && located },
                        onRecord = { record(byDrive = false) }, onAllowGps = { ask.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION)) },
                        onDismissOffer = { offered = true }, onSettings = { page = Page.Settings }, onClips = { page = Page.Clips }, onTrips = { page = Page.Trips }, onExit = { leaveDrive() },
                        onGo = { dest -> store.update { it.copy(recent = DriveNav.remember(it.recent, dest)) }; navigate(context, dest, s.nav) })
                }
                DrivePlayer()
            }
            Page.Settings -> SettingsPage(store, s, enableTrip = {
                val permissions = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT>=33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                askTrip.launch(permissions.toTypedArray())
            }) { page = Page.Drive }
            Page.Clips -> ClipsPage(store, dash) { page = Page.Drive }
            Page.Trips -> TripsPage(store, s, wifiOf, !(fresh && (mps ?: 0f) > 2f) && dash.startedMs == 0L) { page = Page.Drive }
        }
    }
}

/** Outside the scrolling page so the buttons stay in reach in both normal and Flex views. */
@Composable
private fun DrivePlayer() {
    val context = LocalContext.current
    val track = rememberTrack()
    var preferred by remember(context) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(context) {
        preferred = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val suno = "com.suno.android"
                if (placePrefs(context).getBoolean("preferSuno", true) && pm.getLaunchIntentForPackage(suno) != null) {
                    suno to "Open Suno"
                } else {
                    val installed = pm.getInstalledApplications(0).map { it.packageName }.toSet()
                    MusicApp.current(context, installed)?.let { pkg ->
                        pkg to "Open ${pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))}"
                    }
                }
            }.getOrNull()
        }
    }
    // Something else is playing: the app you want in the car is still one tap away.
    preferred?.takeIf { p -> track != null && track.controller?.packageName != p.first }?.let { (pkg, name) ->
        Box(Modifier.padding(horizontal = 8.dp)) { Pill(name) { openPlayer(context, null, pkg) } }
    }
    PlayerStrip(track, preferred?.second ?: "Open music", Color.White, Accent, Card,
        Modifier.padding(horizontal = 8.dp, vertical = 4.dp), drive = true,
        onOpen = { openPlayer(context, track, preferred?.first) },
        onAction = { sendTransport(context, track, it) })
}

private fun navigate(context: Context, dest: String, app: NavApp) {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(DriveNav.uri(dest, app))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    DriveNav.pkg(app)?.let { p -> if (runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess) i.setPackage(p) }
    runCatching { context.startActivity(i) }.onFailure {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DriveNav.uri(dest, NavApp.Any))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
    }
}

/** Optional setup layer. The guide is never burned into the recording. */
@Composable
private fun MountPreview(road: RoadState, s: DriveSettings, canAlign: Boolean) {
    val context = LocalContext.current
    var guide by remember(canAlign) { mutableStateOf(false) }
    var roll by remember(guide) { mutableStateOf<Int?>(null) }
    val rotation = LocalView.current.display?.rotation ?: 0
    if (guide) DisposableEffect(rotation) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        val sensor = manager.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY)
        val listener = object : android.hardware.SensorEventListener {
            override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: android.hardware.SensorEvent) {
                val x = event.values[0].toDouble()
                val y = event.values[1].toDouble()
                val (side, up) = when (rotation) {
                    android.view.Surface.ROTATION_90 -> -y to x
                    android.view.Surface.ROTATION_180 -> -x to -y
                    android.view.Surface.ROTATION_270 -> y to -x
                    else -> x to y
                }
                roll = if (up < 3.0) null else Math.round(Math.toDegrees(kotlin.math.atan2(side, up))).toInt()
            }
        }
        if (sensor != null) manager.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }
    Box(Modifier.fillMaxWidth()) {
        LiveView(road, s.mph, s.hoodLine)
        if (guide) {
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val x = size.width / 2
                val y = size.height / 2
                val stroke = 1.5.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(x, y * 0.36f),
                    androidx.compose.ui.geometry.Offset(x, y * 1.64f), stroke)
                drawLine(Accent, androidx.compose.ui.geometry.Offset(x * 0.20f, y),
                    androidx.compose.ui.geometry.Offset(x * 1.80f, y), stroke)
            }
            val tilt = roll
            Text(when {
                tilt == null -> "Center the road on the crosshair"
                kotlin.math.abs(tilt) <= 2 -> "Phone level · center the road"
                else -> "Tilt ${kotlin.math.abs(tilt)}° · rotate toward level"
            }, color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.BottomCenter)
                .padding(6.dp).clip(RoundedCornerShape(12.dp)).background(Bg.copy(alpha = 0.90f)).padding(8.dp))
        }
        if (canAlign) Text(if (guide) "Done" else "Align", color = Color.White, fontSize = 14.sp,
            modifier = Modifier.align(if (guide) Alignment.TopStart else Alignment.BottomStart).clickable { guide = !guide }.padding(8.dp).clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

private fun placePrefs(context: Context) = context.getSharedPreferences("drive_places", 0)

@Suppress("DEPRECATION")
@Composable
private fun nearbyStreet(fix: android.location.Location?): String? {
    val context = LocalContext.current.applicationContext
    val enabled = remember(context) { placePrefs(context).getBoolean("streets", false) }
    if (!enabled || fix == null) return null
    val latest by androidx.compose.runtime.rememberUpdatedState<android.location.Location>(fix)
    var result by remember { mutableStateOf<Pair<android.location.Location, String>?>(null) }
    LaunchedEffect(context) {
        if (!android.location.Geocoder.isPresent()) return@LaunchedEffect
        val geocoder = android.location.Geocoder(context)
        var last: android.location.Location? = null
        while (true) {
            val point = latest
            if ((last?.distanceTo(point) ?: Float.MAX_VALUE) >= 65f &&
                BlueprintClock.fresh(point.elapsedRealtimeNanos, android.os.SystemClock.elapsedRealtimeNanos())) {
                val street = withContext(Dispatchers.IO) {
                    runCatching {
                        geocoder.getFromLocation(point.latitude, point.longitude, 1)?.firstOrNull()
                            ?.thoroughfare?.trim()?.takeIf { it.isNotBlank() }
                    }.getOrNull()
                }
                last = if (street == null) null else point
                result = street?.let { point to it }
                delay(if (street == null) 60000L else 10000L)
            } else delay(2000)
        }
    }
    // Held a little longer than it takes to ask again, so the line doesn't flip between street and car on the way.
    return result?.takeIf { it.first.distanceTo(fix) <= 450f }?.second
}

@Composable
private fun ParkingCard(fix: android.location.Location?, stationary: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf<ParkingPin?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        val read = withContext(Dispatchers.IO) { runCatching { ParkingPin.read(context.noBackupFilesDir) } }
        pin = read.getOrNull()
        failed = read.isFailure
        busy = false
    }
    fun save(value: ParkingPin?) {
        if (busy) return
        busy = true
        confirm = false
        scope.launch {
            val write = withContext(Dispatchers.IO) { runCatching { ParkingPin.write(context.noBackupFilesDir, value) } }
            failed = write.isFailure
            if (!failed) pin = value
            busy = false
        }
    }
    val saved = pin
    val canSave = stationary && fix != null
    if (saved == null && !canSave && !failed) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (saved == null) "Parking" else "Parked car", color = Accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (saved != null) {
            Text("${when0(saved.savedAt)} · ±${saved.accuracy} m", color = Dim, fontSize = 14.sp)
            fix?.let {
                val distance = FloatArray(1)
                android.location.Location.distanceBetween(it.latitude, it.longitude, saved.latitude, saved.longitude, distance)
                Text("About ${distance[0].toInt()} m away in a straight line", color = Color.White, fontSize = 15.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Find car") {
                    val point = "${saved.latitude},${saved.longitude}"
                    val uri = Uri.parse("geo:$point?q=$point")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure {
                        android.widget.Toast.makeText(context, "No map app available", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                if (!busy) Pill(if (confirm) "Delete pin" else "Forget") {
                    if (confirm) save(null) else confirm = true
                }
            }
            if (confirm) Pill("Cancel") { confirm = false }
        }
        if (canSave && fix != null && !busy && !confirm) {
            Pill(if (saved == null) "Save parking spot" else "Replace with current spot") {
                if (BlueprintClock.fresh(fix.elapsedRealtimeNanos, android.os.SystemClock.elapsedRealtimeNanos()))
                    save(ParkingPin(fix.latitude, fix.longitude, System.currentTimeMillis(), kotlin.math.ceil(fix.accuracy.toDouble()).toInt()))
            }
        }
        if (failed) {
            Note("Couldn't access the parking pin.")
            if (saved == null && !busy) Pill("Clear pin") { save(null) }
        }
    }
}

@Composable
private fun DriveGauge(mps: Float?, mph: Boolean, bearing: Float?, now: Long, status: String, signs: SignsNow = SignsNow()) {
    val shape = RoundedCornerShape(24.dp)
    val context = LocalContext.current
    // 12 or 24 hours, as on your home screen.
    val clockStyle = remember { runCatching { app.ultimate.launcher.ClockStyle.valueOf(context.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE).getString("clock", null)!!) }.getOrDefault(app.ultimate.launcher.ClockStyle.System) }
    val day24 = android.text.format.DateFormat.is24HourFormat(context)
    Row(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF103239), Color(0xFF101C29), Color(0xFF111723))))
        .border(1.dp, Color(0xFF29454E), shape).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val over = signs.over(mps?.let { if (mph) it * 2.23694f else it * 3.6f })
                val tone by androidx.compose.animation.animateColorAsState(if (over) Color(0xFFFFB74D) else Color.White, label = "speed")
                Text(DriveText.speed(mps, mph), color = tone, fontSize = 56.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.width(9.dp))
                Column {
                    DriveText.heading(bearing)?.let {
                        Text(it, color = Accent, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { contentDescription = "Heading $it" })
                    }
                    Text(DriveText.unit(mph), color = Dim, fontSize = 16.sp)
                }
            }
            Text(status, color = Color(0xFFC2D5DE), fontSize = 14.sp)
        }
        androidx.compose.animation.AnimatedVisibility(signs.limit != null) { LimitSign(signs.limit ?: 0) }
        Text(app.ultimate.launcher.ClockText.time(now, clockStyle, day24), color = Color.White, fontSize = if (signs.limit != null) 20.sp else 26.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
}

/** The limit you're under, drawn like the sign it was read from. */
@Composable
private fun LimitSign(limit: Int) {
    Column(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(2.dp).border(1.5.dp, Color.Black, RoundedCornerShape(6.dp))
        .padding(horizontal = 8.dp, vertical = 3.dp).semantics(mergeDescendants = true) { contentDescription = "Speed limit $limit" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("LIMIT", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp)
        Text("$limit", color = Color.Black, fontSize = 27.sp, fontWeight = FontWeight.Black, lineHeight = 28.sp)
    }
}

/** Parked: asks when it isn't sure (unless Alfie is asking), counts down when it is, and sums up the drive once it's over. */
@Composable
private fun ParkedCard(mph: Boolean) {
    val p by ParkTalk.now.collectAsState()
    val now = p ?: return
    if (!now.done && app.ultimate.orb.OrbService.running) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF12343A)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (now.sure) "Parked" else "Are you parked?", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(if (now.done) now.line(mph) else now.why, color = Color(0xFFC2D5DE), fontSize = 15.sp)
            }
            if (now.done) IconButton({ ParkTalk.now.value = null }) { Icon(Icons.Rounded.Close, "Dismiss", tint = Dim) }
        }
        if (!now.done) {
            if (now.sure) {
                val left = remember(now.atMs) { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(now.atMs) { left.animateTo(0f, androidx.compose.animation.core.tween((now.endsAtMs - System.currentTimeMillis()).coerceIn(1, ParkTalk.SOON_MS).toInt(), easing = androidx.compose.animation.core.LinearEasing)) }
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0xFF32404D))) { Box(Modifier.fillMaxWidth(left.value).height(4.dp).background(Accent)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (now.sure) "Finish now" else "Yes, finish up") { ParkTalk.answer?.invoke(true) }
                Pill("Still driving") { ParkTalk.answer?.invoke(false) }
            }
        }
    }
}

@Composable
private fun ClipTrack(ms: Long, stalled: Boolean) {
    val progress = (ms / 60000f).coerceIn(0f, 1f)
    val fill by androidx.compose.animation.core.animateFloatAsState(
        targetValue = progress,
        animationSpec = androidx.compose.animation.core.tween(if (progress < 0.02f || stalled) 0 else 260),
        label = "Recorded duration")
    Row(Modifier.fillMaxWidth().semantics { contentDescription = "Clip: ${ms / 1000} of 60 seconds" },
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(12) { i ->
            Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(Color(0xFF32404D))) {
                Box(Modifier.fillMaxWidth((fill * 12 - i).coerceIn(0f, 1f)).height(5.dp)
                    .background(if (stalled) Rec else Accent))
            }
        }
    }
}

@Composable
private fun FlexDrive(
    canAlign: Boolean, s: DriveSettings, dash: DashState, road: RoadState, driving: Boolean, now: Long,
    onRecord: () -> Unit, onReturn: () -> Unit, onSettings: () -> Unit,
    gauge: @Composable () -> Unit, turn: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val active = dash.startedMs > 0
    val stalled = active && DashHealth.progressLost(android.os.SystemClock.elapsedRealtime(), dash.progressMs)
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Icons.Rounded.ArrowBack, "Return to Drive", onReturn)
                Text(when {
                    stalled -> "Check camera"
                    dash.recording -> "REC  " + DriveText.elapsed(now - dash.startedMs)
                    active -> "Starting camera…"
                    else -> "Flex view"
                }, modifier = Modifier.weight(1f), color = if (stalled) Rec else Color.White,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (dash.listening) "Chime" else if (active && dash.sound) "Mic on"
                    else if (!active && s.sound) "Sound set" else "Mic off", color = Dim, fontSize = 14.sp)
                RoundButton(Icons.Rounded.Settings, "Drive settings", onSettings)
            }
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).background(Card),
                contentAlignment = Alignment.Center) {
                if (active) MountPreview(road, s, canAlign)
                else Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Rear camera", color = Accent, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("Park before adjusting the phone. Start recording to check the view, then center the road above the fold.",
                        color = Color.White, fontSize = 16.sp)
                }
            }
            if (active) ClipTrack(dash.recordedMs, stalled)
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (active) {
                    BigButton("Keep this", Accent, Modifier.weight(1.3f), Icons.Rounded.Bookmark) { DashCamService.keep(context) }
                    BigButton("Stop", Card, Modifier.weight(1f), Icons.Rounded.Stop) { DashCamService.stop(context) }
                } else BigButton("Record", Rec, Modifier.weight(1f), Icons.Rounded.FiberManualRecord, onRecord)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                (dash.error ?: dash.keptJustNow?.let { "Keeping: $it" } ?: dash.cabinMessage)?.let {
                    Text(it, color = if (dash.error != null) Color(0xFFFFBF70) else Accent, fontSize = 16.sp)
                }
                gauge()
                BeltNudge(s.beltNudge, s.beltCam, dash, driving, now)
                if (s.awake && active) AwakeLine()
                turn()
                if (s.watch) RoadPanel(s, dash, road, onSettings)
            }
        }
    }
}


@Composable
private fun DrivePage(
    store: DriveStore, s: DriveSettings, dash: DashState, road: RoadState, mps: Float?, bearing: Float?, driving: Boolean, located: Boolean, offered: Boolean, parking: Boolean, checkLights: Boolean, placeFix: android.location.Location?,
    onRecord: () -> Unit, onAllowGps: () -> Unit, onDismissOffer: () -> Unit, onSettings: () -> Unit, onClips: () -> Unit, onTrips: () -> Unit, onExit: () -> Unit, onGo: (String) -> Unit,
) {
    val context = LocalContext.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onGo)
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val openMaps = {
        val pkg = DriveSignal.turn.value?.pkg ?: DriveNav.pkg(s.nav)
        val i = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) } ?: Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context); Unit
    }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val tall = config.screenHeightDp >= 600 && config.screenHeightDp > config.screenWidthDp
    var flex by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val street = nearbyStreet(placeFix)
    val status = when {
        checkLights && street != null -> "Low light · Near " + street.take(24)
        checkLights -> "Low light · check headlights"
        parking -> "Possibly parked"
        !located -> "Location off"
        mps == null -> "Waiting for GPS"
        street != null -> "Near " + street.take(32)
        CarLink.connected -> CarLink.carName ?: "Car connected"
        driving -> "Driving"
        else -> "GPS active"
    }
    val gauge: @Composable () -> Unit = {
        DriveGauge(mps, s.mph, bearing, now, status, road.signs)
        if (checkLights && street != null) Note("Check headlights")
        if (!located) Pill("Allow location", onAllowGps)
    }
    val parked: @Composable () -> Unit = {
        if ((dash.startedMs == 0L && (mps == null || mps < 1.8f)) || parking || (mps != null && mps < 0.65f && !driving)) {
            ParkingCard(placeFix, mps != null && mps < 0.65f)
        }
    }
    if (flex && tall) {
        BackHandler { flex = false }
        FlexDrive(mps != null && mps < 0.5f, s, dash, road, driving, now, onRecord, { flex = false }, onSettings,
            gauge = { gauge(); parked() }, turn = { NextTurnCard(onOpenNav = openMaps) })
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.Close, "Leave Drive mode", onExit)
            if (tall) Spacer(Modifier.weight(1f)) else Text("Drive", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(start = 8.dp))
            RoundButton(Icons.Rounded.Mic, "Talk to Ultimate") { app.ultimate.voice.VoiceActivity.open(context) }
            if (tall) Pill("Flex view") { flex = true }
            RoundButton(Icons.Rounded.Route, "Trips", onTrips)
            RoundButton(Icons.Rounded.Movie, "Kept clips", onClips)
            RoundButton(Icons.Rounded.Settings, "Drive settings", onSettings)
        }
        val logging by TripGpsService.running.collectAsState()
        val gpsMessage by TripGpsService.message.collectAsState()
        val saved by store.trips.collectAsState()
        if (logging && dash.startedMs > 0L) {
            Pill("Finish drive · stop GPS + video") {
                DashCamService.stop(context)
                TripGpsService.end(context)
            }
            Note("Stop on the camera panel ends video only. GPS continues.")
        } else if (logging) {
            Pill("Finish drive · stop GPS") { TripGpsService.end(context) }
        } else if (s.autoTrip && s.trips && located) {
            Pill("Start GPS trip") { TripGpsService.start(context) }
        }
        if (!logging && gpsMessage.isNotBlank()) Note(gpsMessage)
        ParkedCard(s.mph)
        // The next turn from Google Maps or Waze, biggest of all.
        NextTurnCard(onOpenNav = openMaps)
        gauge()
        BeltNudge(s.beltNudge, s.beltCam, dash, driving, now)
        CarGuessCard(store, s)

        DashPanel(mps != null && mps < 0.5f, s, dash, road, driving, offered, onRecord, onDismissOffer)
        if (mps != null && mps < 0.65f) {
            if (saved.isNotEmpty()) Pill("View recent drive", onTrips)
            if (s.trips) Note("Trips save after 300 m when GPS and video have stopped.")
            ArrivalCard(placeFix, now)
        } else if (saved.isNotEmpty() && dash.startedMs == 0L && !logging) Pill("View recent drive", onTrips)
        parked()
        if (dash.startedMs == 0L && !driving) {
            Toggle("Record sound", "Applies to future recordings. Get passenger consent first.", s.sound) { enabled ->
                store.update { it.copy(sound = enabled) }
            }
        }
        if (s.watch) RoadPanel(s, dash, road, onSettings)
        if (dash.startedMs == 0L) {
            val host = context.applicationContext as UltimateApp
            host.tools.firstOrNull { it.id == "blueprint" }?.let { tool ->
                BlueprintEntry { host.shell.open(tool) }
                KeepBlueprint("From your next drive, each Keep this also saves up to a minute of motion and sensor readings.")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Icons.Rounded.Home, if (s.home.isBlank()) "Set home" else "Home", Modifier.weight(1f)) { if (s.home.isBlank()) onSettings() else onGo(s.home) }
            Tile(Icons.Rounded.Work, if (s.work.isBlank()) "Set work" else "Work", Modifier.weight(1f)) { if (s.work.isBlank()) onSettings() else onGo(s.work) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Icons.Rounded.Mic, "Say where", Modifier.weight(1f)) {
                runCatching { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Where to?")) }.orSay(context)
            }
            Tile(Icons.Rounded.Map, DriveText.mapsLabel(s.nav.label, s.nav == NavApp.Any), Modifier.weight(1f)) { openMaps() }
        }
        // Calls and chats: Phone, Messages, Discord, WhatsApp… whichever you have.
        TalkRow()
        if (s.recent.isNotEmpty()) {
            Text("Recent", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            s.recent.forEach { d ->
                Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(18.dp)).background(Card).clickable { onGo(d) }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d, color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun DashPanel(canAlign: Boolean, s: DriveSettings, dash: DashState, road: RoadState, driving: Boolean, offered: Boolean, onRecord: () -> Unit, onDismissOffer: () -> Unit) {
    val context = LocalContext.current
    val on = dash.startedMs > 0
    var inset by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(on) { while (on) { now = System.currentTimeMillis(); delay(500) } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (dash.recording) Rec.copy(alpha = if ((now / 500) % 2 == 0L) 1f else 0.35f) else Dim.copy(alpha = 0.4f)))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (dash.recording) "Dash cam · ${DriveText.elapsed(now - dash.startedMs)}" else if (on) "Dash cam starting…" else "Dash cam", color = Color.White, fontSize = 20.sp)
                Text(when {
                    dash.keptJustNow != null -> "Keeping: ${dash.keptJustNow}. Current clip saves when it ends."
                    dash.error != null -> dash.error
                    dash.recording -> "Keeps the newest ${s.limitGb} GB"
                    else -> "Records over its oldest clips. Bumps, sudden stops and Keep this save one for good."
                }, color = if (dash.error != null && !dash.recording) Rec else Dim, fontSize = 14.sp)
            }
        }
        if (on) {
            val stalled = DashHealth.progressLost(android.os.SystemClock.elapsedRealtime(),dash.progressMs)
            if (stalled) Text("No new recording data · check camera",color=Color(0xFFFFCA76),fontWeight=FontWeight.Bold)
            dash.cabinMessage?.let { Text(it,color=Color(0xFFFFCA76),fontSize=18.sp,fontWeight=FontWeight.Bold) }
            Box(Modifier.fillMaxWidth()) {
                MountPreview(road, s, canAlign)
                inset?.let { id -> LinkedInset(id, Modifier.align(Alignment.BottomEnd)) { inset = null } }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${dash.recordedMs / 1000} of 60 s · ${DriveText.size(dash.clipBytes)}", color = Color.White, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text(if (dash.listening) "Listening for chime" else if (dash.sound) "Sound on" else "Sound off", color = if (dash.listening) Accent else Dim, fontSize = 14.sp, maxLines = 1)
            }
            ClipTrack(dash.recordedMs, stalled)
        }
        if (on) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("Keep this", Accent, Modifier.weight(1.4f), icon = Icons.Rounded.Bookmark) { DashCamService.keep(context) }
            BigButton("Stop", Color(0xFF2A323D), Modifier.weight(1f), icon = Icons.Rounded.Stop) { DashCamService.stop(context) }
        }
        PhonesStrip(if (on) inset else null, if (on) { id: String -> inset = id } else null)
        if (on) Text("Keep this saves what just happened to your gallery, from at least 30 seconds before your tap.", color = Dim, fontSize = 13.sp)
        // Leaving Ultimate pops the camera out by itself; this does it now, so you can switch apps with it on top.
        if (dash.recording && PopOut.enterNow != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .clickable { PopOut.enterNow?.invoke() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PictureInPictureAlt, null, tint = Accent, modifier = Modifier.size(22.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text("Pop out", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Keeps the camera in a small window over your other apps. It pops out by itself when you leave.", color = Dim, fontSize = 13.sp)
            }
        }
        if (!on) {
            if (driving && s.dashStart == DashStart.Ask && !offered) Text("You're driving. Start the dash cam?", color = Color.White, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("Record", Rec, Modifier.weight(1f), icon = Icons.Rounded.FiberManualRecord, onClick = onRecord)
                if (driving && s.dashStart == DashStart.Ask && !offered) BigButton("Not now", Color(0xFF2A323D), Modifier.weight(1f), onClick = onDismissOffer)
            }
        }
    }
}

/** The switch that saves sensor readings with each kept clip: on the Drive page beside Blueprint, and in Drive settings. */
@Composable
private fun KeepBlueprint(about: String) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(BlueprintFeed.enabled(context)) }
    Toggle("Keep a Blueprint", about, on) { v -> BlueprintFeed.enable(context, v); on = v }
}

/** Road watch, live: the car ahead and your gap, what else is in view, and a big warning while one is fresh. */
@Composable
private fun RoadPanel(s: DriveSettings, dash: DashState, road: RoadState, onSettings: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val live = dash.startedMs > 0
    LaunchedEffect(live) { while (live) { now = System.currentTimeMillis(); delay(250) } }
    val v = road.view?.takeIf { live && road.available == true && DashHealth.fresh(now,it.atMs) }
    val alert = road.alert?.takeIf { v != null && now - road.alertAtMs in 0L until 4_000L }
    val gap = v?.lead?.gapS
    val tint = when {
        alert != null -> Rec
        gap == null -> Card
        gap < 1f -> Rec.copy(alpha = 0.55f)
        gap < 2f -> Color(0xFF6B5300)
        else -> Card
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(tint).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (v == null) "Road watch" else "Road watch · ${if (road.dark) "low light" else "standard"} · ${road.frames} scans", color = Dim, fontSize = 14.sp)
        when {
            alert != null -> Text(alert.text, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            !live -> Text("While recording, it estimates your gap to the car ahead and looks for people and bikes. Center the road in the camera.", color = Color.White, fontSize = 16.sp)
            road.available == false -> Text(road.why ?: "Road watch isn't available on this phone.", color = Color.White, fontSize = 16.sp)
            road.available == null || road.frames == 0 -> Text("Getting ready…", color = Color.White, fontSize = 20.sp)
            v == null -> Text("Analysis delayed · detections hidden", color = Dim, fontSize = 18.sp)
            v.lead != null -> Text(RoadText.lead(v.lead, s.mph), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium)
            else -> Text(if (road.dark) "Low light · no car confirmed ahead" else "No car confirmed ahead", color = Dim, fontSize = 18.sp)
        }
        if (live && v != null) TracePanel(now)
        if (live && road.available == true && v != null) Text(RoadText.counts(v) + " in view", color = Dim, fontSize = 14.sp)
        // The light you are facing, in its own colour, and a stop sign when one is in view.
        if (v != null && road.hints.isNotEmpty()) Text("Blue boxes · possible objects in closer scan",color=Color(0xFF80D8FF),fontSize=14.sp)
        if (v != null && (road.light != null || road.stopSign)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            road.light?.let { l ->
                val c = when (l) { LightState.Red -> Color(0xFFFF5252); LightState.Amber -> Color(0xFFFFB300); LightState.Green -> Color(0xFF00E676); LightState.Unknown -> Dim }
                Row(Modifier.clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.22f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(c))
                    Text("  ${l.word} light", color = Color.White, fontSize = 15.sp)
                }
            }
            if (road.stopSign) Text("Stop sign", color = Color.White, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x55FF5252)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        val told = road.tooClose + road.brakes + road.moved + road.greens
        if (live && told > 0) Text(buildList {
            if (road.tooClose > 0) add("${road.tooClose} too close")
            if (road.brakes > 0) add("${road.brakes} braking")
            if (road.moved > 0) add("${road.moved} traffic moved")
            if (road.greens > 0) add("${road.greens} green light${if (road.greens == 1) "" else "s"}")
        }.joinToString(" · ", prefix = "This drive: "), color = Dim, fontSize = 14.sp)
    }
}

@Composable
private fun SettingsPage(store: DriveStore, s: DriveSettings, enableTrip: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var btAllowed by remember { mutableStateOf(Build.VERSION.SDK_INT < 31 || context.granted(Manifest.permission.BLUETOOTH_CONNECT)) }
    val askBt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { btAllowed = it }
    var tick by remember { mutableStateOf(0) }
    val paired = remember(btAllowed, tick) {
        if (!btAllowed) emptyList() else runCatching {
            @SuppressLint("MissingPermission")
            val l = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bondedDevices.orEmpty()
                .map { d -> Triple(d.address, d.name ?: d.address, CarGuess.looksLikeCar(d.bluetoothClass?.deviceClass, d.name)) }
            l.sortedWith(compareByDescending<Triple<String, String, Boolean>> { it.third }.thenBy { it.second.lowercase() })
        }.getOrDefault(emptyList())
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.ArrowBack, "Back", onBack)
            Text("Drive settings", color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Section("Your car")
        Note("Drive mode notices you're driving when your car's Bluetooth connects. Pick your car (you can pick more than one).")
        if (!btAllowed) Pill("Show my Bluetooth devices") { if (Build.VERSION.SDK_INT >= 31) askBt.launch(Manifest.permission.BLUETOOTH_CONNECT) }
        else if (paired.isEmpty()) Note("No paired Bluetooth devices. Pair your car in the phone's Bluetooth settings first.")
        paired.forEach { (addr, name, car) ->
            val on = addr in s.cars
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable {
                store.update { st -> st.copy(cars = if (on) st.cars - addr else st.cars + (addr to name)) }
            }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = Color.White, fontSize = 16.sp)
                    if (car) Text("Looks like a car", color = Accent, fontSize = 12.sp)
                }
                Switch(on, { store.update { st -> st.copy(cars = if (on) st.cars - addr else st.cars + (addr to name)) } })
            }
        }

        Section("When you start driving")
        Toggle("Automatic GPS trips", "Start when Drive opens, even with video off. Saves speed and route on this phone. Leaving Drive keeps logging until car disconnect, End GPS trip, 15 min without movement or 12 h.", s.autoTrip && s.trips) { enabled ->
            if (enabled) enableTrip() else store.update { it.copy(autoTrip=false) }
        }
        Note("For hands-free entry, select your car above and choose Open Drive mode. Tap the notification to return after leaving.")
        WhenDriving.entries.forEach { w -> Choice(w.label, w.sub, s.whenDriving == w) { store.update { it.copy(whenDriving = w) } } }
        if (!Settings.canDrawOverlays(context)) {
            Note("To open Drive mode (and start the dash cam) by itself when the car connects, Android needs \"Display over other apps\" for Ultimate. Without it, you get a notification to tap.")
            Pill("Allow opening by itself") { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context) }
        }

        Section("Music")
        var preferSuno by remember { mutableStateOf(placePrefs(context).getBoolean("preferSuno", true)) }
        Toggle("Prefer Suno", "Show Open Suno when installed. Playback buttons control Android’s active player.", preferSuno) { enabled ->
            placePrefs(context).edit().putBoolean("preferSuno", enabled).apply()
            preferSuno = enabled
        }
        Section("Location")
        var streets by remember { mutableStateOf(placePrefs(context).getBoolean("streets", false)) }
        Toggle("Nearby street", "Uses Android’s geocoder. Your location may be sent to its provider. Availability varies.", streets) { value ->
            placePrefs(context).edit().putBoolean("streets", value).apply()
            streets = value
        }
        Note("When stopped with a fresh GPS fix, save a parking spot from Drive. Find car opens that spot in your map app.")
        Section("Dash cam")
        DriveSignal.latestIssue(context)?.let { Note("Last recording issue · $it") }
        DashStart.entries.forEach { d -> Choice(d.label, d.sub, s.dashStart == d) { store.update { it.copy(dashStart = d) } } }
        Toggle("Record sound", "Off by default. In some places, recording passengers needs their consent.", s.sound) { v -> store.update { it.copy(sound = v) } }
        Toggle("Seat belt reminder", "A small \"Seat belt on?\" at the start of each drive. Tap Yes or swipe it away; it doesn't come back that drive.", s.beltNudge) { v -> store.update { it.copy(beltNudge = v) } }
        if (s.beltNudge) {
            val beltCam by DashCam.belt.collectAsState()
            val status = when (beltCam.available) { true -> " Running with the dash cam now."; false -> " " + beltCam.why; null -> "" }
            Toggle("Front camera belt check (experiment)", "While the reminder shows, the front camera looks for a belt strap across your chest and says if it sees one. It can't tell if the belt is clicked in. Needs a phone that runs both cameras at once; the front camera stays on with the dash cam and nothing from it is saved. Starts with the next dash cam start.$status", s.beltCam) { v -> store.update { it.copy(beltCam = v) } }
        }
        AwakeSetting(s.awake) { v -> store.update { it.copy(awake = v) } }
        if (!s.sound) Toggle("Check seat belt on repeating chime", "Experimental · next silent drive. Uses the microphone locally until a match or Stop. No audio saved. Other tones can match. Cannot detect buckle status.", s.cabinReminder) { v -> store.update { it.copy(cabinReminder = v) } }
        Toggle("Notice when I've parked", "Taking the phone out of its holder or the car's Bluetooth going off ends the drive: it saves the spot and stops filming. You get a few seconds to say no.", s.parkSense) { v -> store.update { it.copy(parkSense = v) } }
        KeepBlueprint("Next drive · save up to 60 seconds of motion, environment and available GPS with each Keep. Private in Blueprint, separate from gallery clips.")
        Toggle("Stamp time, speed and place", "Burned into the video, like a dash cam", s.stamp) { v -> store.update { it.copy(stamp = v) } }
        Toggle("Keep trip reports", "Distance, time, the route, and where the road was bumpy or you braked hard. Also counts Wi-Fi networks passed. Kept only on this phone", s.trips) { v -> store.update { it.copy(trips = v,autoTrip = v && it.autoTrip) } }
        if (s.trips) Toggle("Keep the Wi-Fi list", "Which networks you passed and where, to see on a map in Trips. Names people gave their Wi-Fi, so it stays on this phone and out of backups", s.wifiList) { v -> store.update { it.copy(wifiList = v) } }
        Toggle("1080p", "Sharper: about ${DriveText.mbPerMinute(DriveText.dashBitrate(true))} MB a minute, against ${DriveText.mbPerMinute(DriveText.dashBitrate(false))} MB at 720p", s.fullHd) { v -> store.update { it.copy(fullHd = v) } }
        Note("Loop size: the oldest clips are overwritten past this. Kept clips go to your gallery and don't count.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 4, 8, 16).forEach { gb -> Chip("$gb GB", s.limitGb == gb) { store.update { it.copy(limitGb = gb) } } }
        }

        Section("Road watch")
        Note("While the dash cam records, the phone looks at the road four times a second, on the phone itself: the car ahead, how far it is and your gap in seconds, people and bikes. It's a helper, not a safety system: distances are estimates from the size of what it sees, and a phone sees less than you do.")
        Toggle("Watch the road", "Needs the phone facing forward through the windscreen", s.watch) { v -> store.update { it.copy(watch = v) } }
        if (s.watch) {
            var traceEnabled by remember { mutableStateOf(TraceDisplay.enabled(context)) }
            Toggle("Road sketch", "Experimental · next recording. Blue boxes track repeated vehicle sightings. Mint lines estimate road markings while moving. Pauses when the phone is hot or busy. No driving alerts.", traceEnabled) { enabled ->
                TraceDisplay.enable(context, enabled)
                traceEnabled = enabled
            }
            Toggle("Warn when too close", "Under a second behind the car ahead, for three seconds, at road speed", s.warnClose) { v -> store.update { it.copy(warnClose = v) } }
            Toggle("Warn when closing in fast", "When the car ahead slows hard and there are under two seconds left", s.warnBrake) { v -> store.update { it.copy(warnBrake = v) } }
            Toggle("Tell me when traffic moves", "When you're stopped and the car ahead pulls away", s.warnMoved) { v -> store.update { it.copy(warnMoved = v) } }
            Toggle("Tell me when the light turns green", "When you're waiting at a red light it can see", s.warnGreen) { v -> store.update { it.copy(warnGreen = v) } }
            if (SignReaders.able()) Toggle("Read road signs", "Speed limits, stop signs and words painted on the road. It shows them and never says them. Any other writing, like number plates, is dropped at once and never kept.", s.signs) { v -> store.update { it.copy(signs = v) } }
            Toggle("Say warnings out loud", "After the tone, like a navigation prompt", s.speak) { v -> store.update { it.copy(speak = v) } }
            Toggle("Keep the clip after a braking warning", "Saved to your gallery, like after a bump", s.keepNearMiss) { v -> store.update { it.copy(keepNearMiss = v) } }
            Toggle("Draw what it sees into the video", "Boxes, and the distance to the car ahead", s.boxes) { v -> store.update { it.copy(boxes = v) } }
            Text("Your bonnet line: ${(100 - s.hoodLine * 100).toInt()}% from the bottom", color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(top = 6.dp))
            Note("Road watch ignores everything below this line, so your own bonnet, dashboard and phone mount are never taken for a car. It shows as a shaded band on the live picture: move it up until your bonnet is inside the band. Things that stay in the same place at the bottom while you drive are also learned and ignored.")
            Slider(s.hoodLine, { v -> store.update { it.copy(hoodLine = v) } }, valueRange = 0.45f..0.95f,
                modifier = Modifier.semantics { contentDescription = "Bonnet line" })
            Note("Changes apply the next time the dash cam starts.")
        }

        Section("Places")
        Field("Home address", s.home) { v -> store.update { it.copy(home = v) } }
        Field("Work address", s.work) { v -> store.update { it.copy(work = v) } }
        if (s.recent.isNotEmpty()) Pill("Forget recent places") { store.update { it.copy(recent = emptyList()) } }

        Section("Navigation app")
        NavApp.entries.forEach { n -> Choice(n.label, null, s.nav == n) { store.update { it.copy(nav = n) } } }

        Section("Speed in")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("mph", s.mph) { store.update { it.copy(mph = true) } }
            Chip("km/h", !s.mph) { store.update { it.copy(mph = false) } }
        }

        Section("Quiet")
        Toggle("Do Not Disturb while Drive mode is open", "Calls from starred contacts still ring, as your phone's Do Not Disturb allows", s.quiet) { v ->
            if (v && !DriveQuiet.allowed(context)) runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
            store.update { it.copy(quiet = v) }
        }
        Spacer(Modifier.height(24.dp))
    }
    LaunchedEffect(Unit) { tick++ }
}

@Composable
private fun ClipsPage(store: DriveStore, dash: DashState, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as UltimateApp
    val squeeze = remember { app.tools.firstOrNull { it.id == "squeeze" } }
    val kept by store.kept.collectAsState()
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<KeptClip?>(null) }
    pending?.let { clip ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Delete kept video?") },
            text = { Text("Remove the clip from ${when0(clip.atMs)} from your gallery? Bump replay will no longer be available for this clip.") },
            confirmButton = { TextButton(onClick = {
                pending = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.delete(Uri.parse(clip.uri), null, null) > 0 }.getOrDefault(false)
                    }
                    if (ok) store.removeKept(clip.uri)
                    else android.widget.Toast.makeText(context, "Could not delete this clip", android.widget.Toast.LENGTH_SHORT).show()
                }
            }) { Text("Delete video", color = Rec) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
        )
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.ArrowBack, "Back", onBack)
            Text("Kept clips", color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Note(if (dash.loopClips > 0) "Loop: ${dash.loopClips} clips, ${DriveText.size(dash.loopBytes)}. Kept clips are in your gallery under Movies/Ultimate Dash Cam." else "Kept clips are in your gallery under Movies/Ultimate Dash Cam.")
        if (kept.isEmpty()) Note("Nothing saved yet. A bump, a sudden stop or Keep this saves the clip here.")
        kept.forEach { c ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).clickable {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(c.uri), "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
            }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.why, color = Color.White, fontSize = 16.sp)
                    Text("${when0(c.atMs)} · ${DriveText.size(c.bytes)}", color = Dim, fontSize = 13.sp)
                }
                // Smaller to share (Discord, messages): opens Squeeze with this clip; the original stays as it is.
                squeeze?.let { sq -> Text("Make smaller", color = Accent, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { app.shell.open(sq, ToolLaunch(uris = listOf(Uri.parse(c.uri)))) }.padding(horizontal = 10.dp, vertical = 8.dp)) }
                RoundButton(Icons.Rounded.Close, "Delete this clip") {
                    pending = c
                }
            }
        }
    }
}

@Composable
private fun TripsPage(store: DriveStore, s: DriveSettings, wifiOf: Long?, stationary: Boolean, onBack: () -> Unit) {
    val trips by store.trips.collectAsState()
    val gpsActive by TripGpsService.running.collectAsState()
    var review by remember { mutableStateOf<Trip?>(null) }
    val canReview = stationary && !gpsActive
    if (!canReview) LaunchedEffect(Unit) { review = null }
    if (canReview) review?.let { t ->
        BackHandler { review = null }
        ReportReview(t) { review = null }
        return
    }
    var wifi by remember { mutableStateOf(wifiOf) }
    trips.firstOrNull { it.startMs == wifi }?.let { t -> BackHandler { wifi = null }; WifiPage(t) { wifi = null }; return }
    val kept by store.kept.collectAsState()
    var open by remember(trips.firstOrNull()?.startMs) { mutableStateOf(trips.firstOrNull()?.startMs) }
    var deleting by remember { mutableStateOf<Trip?>(null) }
    var clearing by remember { mutableStateOf(false) }
    if (clearing || deleting != null) {
        fun cancel() { clearing = false; deleting = null }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { cancel() },
            title = { Text(if (clearing) "Delete all ${trips.size} trips?" else "Delete this trip?") },
            text = { Text("Routes, road events, saved Wi-Fi observations and trip XP will be removed. Kept videos stay in your gallery. This cannot be undone.") },
            confirmButton = { TextButton(onClick = {
                if (clearing) store.clearTrips() else deleting?.let { store.removeTrip(it.startMs) }
                cancel()
            }) { Text(if (clearing) "Delete all trips" else "Delete trip", color = Rec) } },
            dismissButton = { TextButton(onClick = { cancel() }) { Text("Cancel") } }
        )
    }
    val context = LocalContext.current
    var felt by remember { mutableStateOf<List<RoadEvent>>(emptyList()) }
    var passed by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var listed by remember { mutableStateOf<Set<Long>>(emptySet()) }
    LaunchedEffect(trips) {
        felt = withContext(Dispatchers.IO) { RoadStore.events(context) }
        passed = withContext(Dispatchers.IO) { RoadStore.signals(context).associate { it.tripStart to it.networks } }
        for (attempt in 0..4) {
            listed = withContext(Dispatchers.IO) { WifiLog.kept(context) }
            if (!s.wifiList || trips.firstOrNull()?.startMs in listed) break
            delay(750)
        }
    }
    val spots = remember(felt, trips) { RoadMath.spots(felt, trips) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.ArrowBack, "Back", onBack)
            Text("Trips", color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
            if (trips.isNotEmpty()) Pill("Clear…") { clearing = true }
        }
        if (trips.isEmpty()) Note(if (s.trips) "Enable Automatic GPS trips in Drive settings to log without video. Reports appear after the trip ends and covers at least 300 m. If recording video too, stop both to finish." else "Trip reports are off. Turn on Keep trip reports in Drive settings.")
        else {
            val latest = trips.first()
            Section("Recent drive · " + when0(latest.startMs))
            Note(TripText.distance(latest.distanceM, s.mph) + " · " + TripText.duration(latest.durationMs) + " · " +
                (passed[latest.startMs]?.let { "$it Wi-Fi networks" } ?: "No Wi-Fi networks saved"))
            if (latest.startMs in listed) Pill("Open Wi-Fi map") { wifi = latest.startMs }
            else if (s.trips) Toggle("Keep Wi-Fi maps", "Save network names and locations locally on future GPS or camera trips. Android may limit scans.", s.wifiList) { v -> store.update { it.copy(wifiList = v) } }
            val xp = trips.sumOf { DriveCues.xp(it.durationMs, it.distanceM.toDouble(), it.smoothness.toInt()) }
            val progress = xp % 100
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF103535), Color(0xFF141B2B))))
                .padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Level ${1 + xp / 100}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("$xp XP", color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF304551))) {
                    Box(Modifier.fillMaxWidth(progress / 100f).height(6.dp).background(Accent))
                }
                Text("${100 - progress} XP to next level · based on saved trips", color = Dim, fontSize = 14.sp)
                Note("Trips of at least 2 min and 500 m earn 5 XP plus up to 20 for smoothness. Deleting a trip removes its points.")
            }
            val week = trips.filter { System.currentTimeMillis() - it.startMs < 7 * 86_400_000L }
            if (week.isNotEmpty()) Note("Last 7 days: ${week.size} drive${if (week.size == 1) "" else "s"} · ${TripText.distance(week.sumOf { it.distanceM }, s.mph)} · ${TripText.duration(week.sumOf { it.durationMs })} · average smoothness ${week.map { it.smoothness }.average().toInt()}")
        }
        if (spots.isNotEmpty()) BadSpots(spots, kept)
        trips.forEach { t ->
            val bumps = remember(felt, t) { RoadMath.during(felt, t).filter { it.kind == RoadEventKind.Bump } }
            val expanded = open == t.startMs
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).clickable { open = if (expanded) null else t.startMs }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RouteSketch(t.route, Modifier.size(64.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(when0(t.startMs), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text("${TripText.distance(t.distanceM, s.mph)} · ${TripText.duration(t.durationMs)}", color = Dim, fontSize = 14.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${t.smoothness}", color = if (t.smoothness >= 80) Accent else if (t.smoothness >= 55) Color(0xFFFFB300) else Rec, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(TripText.feel(t), color = Dim, fontSize = 12.sp)
                    }
                }
                if (expanded) {
                    Text("+${DriveCues.xp(t.durationMs, t.distanceM.toDouble(), t.smoothness.toInt())} XP · Smoothness ${t.smoothness}/100", color = Accent, fontSize = 16.sp)
                    RouteSketch(t.route, Modifier.fillMaxWidth().height(200.dp), bumps.map { it.lat to it.lon })
                    var comparison by remember(t, trips) { mutableStateOf<RouteHistory.Comparison?>(null) }
                    LaunchedEffect(t, trips) { comparison = withContext(Dispatchers.Default) { RouteHistory.compare(t, trips) } }
                    comparison?.let { c ->
                        Note("This drive took ${TripText.duration(t.durationMs)}. Other routes you've taken between these places usually took ${TripText.duration(c.medianMs)} (${c.count} drive${if (c.count == 1) "" else "s"}, stops included).")
                    }
                    Note("Average ${TripText.speed(t.avgMovingMps, s.mph)} while moving · top ${TripText.speed(t.maxMps, s.mph)} · stopped ${TripText.duration(t.stoppedMs)}")
                    if (t.speedTrace.size>=2) {
                        Note("Speed over time · gaps indicate missing GPS samples")
                        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(72.dp).background(Card)) {
                            fun point(p: Pair<Long,Float>) = androidx.compose.ui.geometry.Offset(
                                size.width*p.first/t.durationMs.coerceAtLeast(1),
                                size.height*(1f-p.second/t.maxMps.coerceAtLeast(1f)))
                            t.speedTrace.forEachIndexed { i,p ->
                                if (i>0 && p.first-t.speedTrace[i-1].first<=10000L)
                                    drawLine(Accent,point(t.speedTrace[i-1]),point(p),2.dp.toPx())
                                else drawCircle(Accent,2.dp.toPx(),point(p))
                            }
                        }
                    }
                    val m = TripText.moments(t)
                    Note(if (m.isEmpty()) "No hard brakes or starts." else m.joinToString(" · "))
                    if (bumps.isNotEmpty()) Note("${bumps.size} bump${if (bumps.size == 1) "" else "s"} in the road, the orange dots")
                    if (bumps.isNotEmpty()) {
                        var comparisons by remember(t, felt, trips) { mutableStateOf<Map<RoadEvent,BumpHistory.Match>?>(null) }
                        LaunchedEffect(t, felt, trips) {
                            comparisons = withContext(Dispatchers.Default) {
                                val previous = trips.filter { it.endMs < t.startMs }
                                val history = felt.filter { it.kind == RoadEventKind.Bump }.mapNotNull { e ->
                                    previous.firstOrNull { e.atMs in it.startMs..it.endMs }?.let { it.startMs to e }
                                }
                                bumps.mapNotNull { b -> BumpHistory.compare(b,history)?.let { b to it } }.toMap()
                            }
                        }
                        // The numbers only where there are some; what they rest on is said once.
                        val known = comparisons.orEmpty()
                        bumps.forEach { b ->
                            known[b]?.let { m -> Note(when0(b.atMs) + " · " + BumpHistory.say(m)) }
                            BumpPlayback(b.atMs, kept)
                        }
                        if (known.isNotEmpty()) Note("Compared with bumps felt within 20 m at about the same speed. Another lane, mount or car changes the reading.")
                    }
                    passed[t.startMs]?.let { n ->
                        if (t.startMs in listed) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF22303B)).clickable { wifi = t.startMs }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$n Wi-Fi network${if (n == 1) "" else "s"}", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f)); Text("List and map ›", color = Accent, fontSize = 15.sp)
                        } else {
                            Note("Passed $n Wi-Fi network${if (n == 1) "" else "s"}. Only the number was kept for this drive." + if (s.wifiList) " Your next drives keep the list." else "")
                            if (!s.wifiList) Text("Keep the list from now on", color = Accent, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { store.update { it.copy(wifiList = true) } }.padding(horizontal = 4.dp, vertical = 12.dp))
                        }
                    }
                    if (canReview) Pill("Review & share this drive") { review = t }
                    else Note("Finish the drive to review it and share a report.")
                    Text("Delete this trip", color = Rec, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { deleting = t }.padding(vertical = 8.dp))
                }
            }
        }
    }
}

/** Where the road is bad: each spot opens in your maps app, and all of them can be shared as text for a repair form. */
@Composable
private fun BumpPlayback(at: Long, kept: List<KeptClip>) {
    val clip = kept.filter { at - it.atMs in 0L..DashLoop.CLIP_MS.toLong() }.maxByOrNull { it.atMs }
    if (clip == null) { Note("No kept clip for this bump"); return }
    val offset = (at - clip.atMs).toInt()
    var show by remember(at) { mutableStateOf(false) }
    Pill("Replay bump · " + DriveText.elapsed(offset.toLong())) { show = true }
    if (show) androidx.compose.ui.window.Dialog(onDismissRequest = { show = false }) {
        var missing by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().background(Card).padding(12.dp)) {
            if (missing) Note("The clip is unavailable or ends before this bump.")
            else androidx.compose.ui.viewinterop.AndroidView(
                modifier = Modifier.fillMaxWidth().height(210.dp),
                factory = { ctx ->
                    android.widget.VideoView(ctx).apply {
                        setMediaController(android.widget.MediaController(ctx))
                        setOnErrorListener { _, _, _ -> missing = true; true }
                        setOnPreparedListener { player ->
                            if (offset >= player.duration) missing = true
                            else { seekTo((offset - 3000).coerceAtLeast(0)); start() }
                        }
                        runCatching { setVideoURI(Uri.parse(clip.uri)) }.onFailure { missing = true }
                    }
                })
            Pill("Close") { show = false }
        }
    }
}

@Composable
private fun ArrivalCard(fix: android.location.Location?, now: Long) {
    val context = LocalContext.current
    val prefs = remember { placePrefs(context) }
    var pin by remember { mutableStateOf(prefs.getString("arrivalPin", null)) }
    var edit by remember { mutableStateOf(false) }
    var tasks by remember { mutableStateOf(prefs.getString("arrivalTasks", null) ?: "") }
    var day by remember { mutableIntStateOf(prefs.getInt("arrivalDay", java.time.LocalDate.now().dayOfWeek.value)) }
    val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
    val date = today.toLocalDate().toString()
    val coords = pin?.split(",")
    val near = fix != null && coords != null && TripLog.metres(fix.latitude, fix.longitude, coords[0].toDouble(), coords[1].toDouble()) <= 100
    if (near && today.dayOfWeek.value == day && today.hour >= 17) {
        Section("Near home · tonight")
        tasks.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { index, task ->
            val key = "arrivalDone$index"
            var done by remember(date, tasks, index) { mutableStateOf(prefs.getString(key, null) == date) }
            Row(Modifier.fillMaxWidth().clickable {
                done = !done
                prefs.edit().putString(key, if (done) date else null).apply()
            }.padding(vertical = 10.dp)) {
                Text(if (done) "✓  $task" else "○  $task", color = if (done) Accent else Color.White)
            }
        }
    }
    Pill(if (pin == null) "Set home reminders" else "Edit home reminders") { edit = true }
    if (edit) {
        var selected by remember { mutableIntStateOf(day) }
        var draft by remember { mutableStateOf(tasks) }
        androidx.compose.material3.AlertDialog(onDismissRequest = { edit = false },
            title = { Text("Home reminders") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("While Drive is open and stopped within 100 m of your saved location after 5 PM. Separate reminders with commas.")
                TextButton(onClick = { selected = selected % 7 + 1 }) {
                    Text("Every " + java.time.DayOfWeek.of(selected).getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()) + " ›")
                }
                OutlinedTextField(draft, { draft = it.take(300) }, label = { Text("Checklist") }, placeholder = { Text("Charge the car, Water the plants") })
                if (pin == null && fix == null) Text("Waiting for an accurate position.")
                if (pin != null) TextButton(onClick = {
                    prefs.edit().remove("arrivalPin").remove("arrivalTasks").remove("arrivalDay").apply()
                    pin = null; tasks = ""; edit = false
                }) { Text("Forget home and reminders") }
            } },
            confirmButton = { TextButton(enabled = (pin != null || fix != null) && draft.isNotBlank(), onClick = {
                val location = pin ?: fix?.let { "${it.latitude},${it.longitude}" }
                if (location != null) {
                    val changes = prefs.edit().putString("arrivalPin", location).putString("arrivalTasks", draft).putInt("arrivalDay", selected)
                    if (draft != tasks) (0..300).forEach { changes.remove("arrivalDone$it") }
                    changes.apply()
                    pin = location; tasks = draft; day = selected; edit = false
                }
            }) { Text(if (pin == null) "Save here as home" else "Save") } },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancel") } })
    }
}

@Composable
private fun BadSpots(spots: List<BadSpot>, kept: List<KeptClip>) {
    val context = LocalContext.current
    var all by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bumps in the road", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("Share a report", color = Accent, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, RoadMath.report(spots.take(10))), null)) }.orSay(context)
            }.padding(10.dp))
        }
        spots.take(if (all) 30 else 3).forEach { p ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                val at = String.format(java.util.Locale.US, "%.5f,%.5f", p.lat, p.lon)
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(RoadMath.size(p.strongest))})"))) }.orSay(context)
            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (p.strongest >= RoadMath.BIG_G) Rec else Color(0xFFFFB300)))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(RoadMath.size(p.strongest) + if (p.drives > 1) " on ${p.drives} drives" else "", color = Color.White, fontSize = 15.sp)
                    Text("Last felt ${when0(p.lastAt)}", color = Dim, fontSize = 13.sp)
                    BumpPlayback(p.lastAt, kept)
                }
                Text("Map", color = Accent, fontSize = 15.sp)
            }
        }
        if (spots.size > 3) Text(if (all) "Show fewer" else "Show all ${spots.size}", color = Dim, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { all = !all }.padding(8.dp))
    }
}

/** The route's shape, drawn from its own GPS points (no map, so nothing is fetched from the internet). */
@Composable
private fun RouteSketch(route: List<Pair<Double, Double>>, modifier: Modifier, dots: List<Pair<Double, Double>> = emptyList()) {
    androidx.compose.foundation.Canvas(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B1016))) {
        if (route.size < 2) return@Canvas
        val lat0 = route.minOf { it.first }; val lat1 = route.maxOf { it.first }
        val k = kotlin.math.cos(Math.toRadians((lat0 + lat1) / 2))
        val xs = route.map { it.second * k }; val ys = route.map { it.first }
        val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
        val span = maxOf(maxX - minX, maxY - minY, 1e-6)
        val pad = size.minDimension * 0.12f
        val scale = (minOf(size.width, size.height) - 2 * pad) / span
        val ox = (size.width - (maxX - minX) * scale) / 2; val oy = (size.height - (maxY - minY) * scale) / 2
        fun pt(i: Int) = androidx.compose.ui.geometry.Offset((ox + (xs[i] - minX) * scale).toFloat(), (size.height - oy - (ys[i] - minY) * scale).toFloat())
        val path = androidx.compose.ui.graphics.Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until route.size) lineTo(pt(i).x, pt(i).y) }
        drawPath(path, Accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = maxOf(2f, size.minDimension / 60f), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        dots.forEach { (la, lo) -> drawCircle(Color(0xFFFFB300), size.minDimension / 34f, androidx.compose.ui.geometry.Offset((ox + (lo * k - minX) * scale).toFloat(), (size.height - oy - (la - minY) * scale).toFloat())) }
        drawCircle(Color.White, size.minDimension / 30f, pt(0))
        drawCircle(Rec, size.minDimension / 30f, pt(route.size - 1))
    }
}



@Composable private fun Section(t: String) = Text(t, color = Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
/** Watching that you stay awake: what it does, what it can't, and a way to try it before you rely on it. */
@Composable internal fun AwakeSetting(on: Boolean, set: (Boolean) -> Unit) { val cam by DashCam.awake.collectAsState(); var until by remember { mutableLongStateOf(0L) }; var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(until) { while (until > 0) { left = ((until - android.os.SystemClock.elapsedRealtime()) / 1_000).toInt(); if (left <= 0) { until = 0; break }; delay(250) } }
    Toggle("Watch that I stay awake", "With the dash cam running, the front camera watches your eyes. Shut for a second and a half while you drive, and it sounds a loud alarm and buzzes your watch. Nothing from that camera is saved. It can't see through dark glasses or in the dark, and it can miss things: if you're tired, stop.", on, set)
    if (on) { Note(when (cam.available) { true -> cam.state.words + "."; false -> cam.why; null -> "Starts with the next dash cam start, on phones that can run both cameras at once." })
        if (cam.available == true) BigButton(if (until > 0) "Shut your eyes for two seconds \u00b7 $left" else "Try it, parked", Card, Modifier.fillMaxWidth()) { until = android.os.SystemClock.elapsedRealtime() + 20_000; DashCam.awakeTry = until } } }

/** One quiet line while it watches, and in orange when it can't. */
@Composable internal fun AwakeLine() { val cam by DashCam.awake.collectAsState(); val bad = cam.available == false || cam.state == Awake.State.NoFace || cam.state == Awake.State.NoEyes
    Text(if (cam.available == false) "Can't watch your eyes: ${cam.why}" else cam.state.words, color = if (bad) Color(0xFFFFCA76) else Dim, fontSize = 15.sp) }

@Composable private fun Note(t: String) = Text(t, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))

@Composable
private fun Choice(label: String, sub: String?, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(on, onClick)
        Column { Text(label, color = Color.White, fontSize = 16.sp); sub?.let { Text(it, color = Dim, fontSize = 12.sp) } }
    }
}

@Composable
private fun Toggle(label: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, color = Color.White, fontSize = 16.sp); Text(sub, color = Dim, fontSize = 12.sp) }
        Switch(on, onChange)
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    var v by remember { mutableStateOf(value) }
    OutlinedTextField(v, { v = it; onChange(it) }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = Accent, unfocusedLabelColor = Dim, focusedBorderColor = Accent))
}

@Composable
private fun Chip(t: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (on) Accent.copy(alpha = 0.3f) else Card).clickable(onClick = onClick).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(t, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
private fun Pill(t: String, onClick: () -> Unit) {
    Box(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(Accent.copy(alpha = 0.25f)).clickable(onClick = onClick).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Text(t, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.height(112.dp).clip(RoundedCornerShape(24.dp)).background(Card).clickable(onClickLabel = label, onClick = onClick).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(34.dp))
        Text(label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BigButton(t: String, color: Color, modifier: Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val ink = if (color == Accent) Color(0xFF032824) else Color.White
    Row(modifier.height(64.dp).clip(RoundedCornerShape(20.dp)).background(color).clickable(onClick = onClick).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(it, null, tint = ink, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(8.dp)) }
        Text(t, color = ink, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}



/** Who dismissed the seat belt reminder on which drive, kept for as long as the app runs so leaving Drive mode doesn't bring it back. */
private object BeltState {
    var drivingSince = 0L
    var dismissedDrive = 0L
    var dismissedAt = 0L
    var shownDrive = 0L
    var shownSince = 0L
    var chimeAt = 0L
}

/** A slim "Seat belt on?" bar: tap Yes, the x, or swipe it either way, and it's gone for this drive. */
@Composable
private fun BeltNudge(enabled: Boolean, camera: Boolean, dash: DashState, driving: Boolean, now: Long) {
    if (driving && BeltState.drivingSince == 0L) BeltState.drivingSince = now
    val drive = if (dash.startedMs > 0) dash.startedMs else BeltState.drivingSince
    LaunchedEffect(dash.cabinMessage) { if (dash.cabinMessage?.contains("chime", ignoreCase = true) == true && dash.cabinMessage.contains("belt")) BeltState.chimeAt = System.currentTimeMillis() }
    var tick by remember { mutableIntStateOf(0) }
    if (drive > 0 && BeltState.shownDrive != drive) { BeltState.shownDrive = drive; BeltState.shownSince = now }
    val visible = tick >= 0 && SeatbeltNudge.show(enabled, drive, BeltState.dismissedDrive, BeltState.dismissedAt, BeltState.shownSince, now, BeltState.chimeAt)
    val scope = rememberCoroutineScope()
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    fun dismiss() { BeltState.dismissedDrive = drive; BeltState.dismissedAt = System.currentTimeMillis(); tick++; scope.launch { offset.snapTo(0f) } }
    // The front camera only looks while this is on screen (and only if the experiment is on and the phone could start it).
    val belt by DashCam.belt.collectAsState()
    val looking = visible && camera && belt.available == true
    DisposableEffect(looking) { DashCam.beltWanted = looking; onDispose { DashCam.beltWanted = false } }
    val seen = looking && belt.look == BeltStrap.Look.Seen
    LaunchedEffect(seen) { if (seen) { delay(4000); dismiss() } }
    androidx.compose.animation.AnimatedVisibility(visible, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(), exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) {
        val chime = BeltState.chimeAt > BeltState.dismissedAt && BeltState.chimeAt >= drive
        LaunchedEffect(drive,chime) {
            ReviewLog.event(if (chime) "Warning · Seat belt reminder · repeated chime" else "Warning · Seat belt reminder · drive started")
        }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { translationX = offset.value; alpha = (1f - kotlin.math.abs(offset.value) / 700f).coerceIn(0.2f, 1f) }
                .clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .draggable(androidx.compose.foundation.gestures.rememberDraggableState { d -> scope.launch { offset.snapTo(offset.value + d) } }, androidx.compose.foundation.gestures.Orientation.Horizontal,
                    onDragStopped = { v -> if (kotlin.math.abs(offset.value) > 220f || kotlin.math.abs(v) > 1800f) dismiss() else scope.launch { offset.animateTo(0f) } })
                .semantics { contentDescription = "Seat belt reminder. Swipe to dismiss." }
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val words = when {
                seen -> "Belt strap seen \u2713"
                chime -> "That chime \u00b7 seat belt on?"
                looking && belt.look == BeltStrap.Look.NotSeen -> "No strap seen \u00b7 seat belt on?"
                else -> "Seat belt on?"
            }
            Text(words, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text("Yes", color = Accent, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Yes, dismiss the reminder") { dismiss() }.padding(horizontal = 18.dp, vertical = 12.dp))
            IconButton({ dismiss() }) { Icon(Icons.Rounded.Close, "Dismiss", tint = Dim) }
        }
    }
}
