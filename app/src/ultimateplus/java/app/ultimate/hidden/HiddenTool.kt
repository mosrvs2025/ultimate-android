package app.ultimate.hidden

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.opengl.GLSurfaceView
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.core.GooeySwitch
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.OutlinedTextField
import app.ultimate.core.alive.TextButton
import app.ultimate.core.rememberNotificationConsent
import app.ultimate.find.FindWire
import app.ultimate.orb.Fresh
import app.ultimate.room.Aim
import app.ultimate.watch.WatchLink
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Session
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Art that only shows through a phone, at the spot where it was left. For you and for whoever you send it to. */
class HiddenTool : Tool {
    override val id = "hidden"
    override val title = "Hidden layer"
    override val tagline = "Leave glowing art at a real spot, for friends to find through their phone"
    override val icon = Icons.Rounded.Layers
    override val headline = MutableStateFlow("Paint on the world")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override val acceptedMimePrefixes = emptyList<String>()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit

    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val c = LocalContext.current; val store = remember { HiddenStore.get(c) }
        var leave by remember { mutableStateOf(false) }; var find by remember { mutableStateOf<String?>(null) }
        BackHandler { if (leave || find != null) { leave = false; find = null } else onExit() }
        val p = store.pieces.collectAsState().value.firstOrNull { it.id == find }
        when { leave -> LeaveScreen(store) { leave = false }; p != null -> FindScreen(store, p) { find = null }; else -> HiddenList(store, onExit, { leave = true }, { find = it }) }
    }
}

internal data class Here(val lat: Double, val lon: Double, val within: Int)

/** Where you are, measured only while this is on the screen. Null until Android knows, or without permission. */
@SuppressLint("MissingPermission")
@Composable private fun rememberHere(allowed: Boolean): Here? {
    val c = LocalContext.current; var here by remember { mutableStateOf<Here?>(null) }; val owner = LocalLifecycleOwner.current
    DisposableEffect(allowed, owner) {
        val lm = c.getSystemService(LocationManager::class.java); var at = 0L
        val l = object : LocationListener { override fun onLocationChanged(x: Location) { val now = System.currentTimeMillis(); val w = x.accuracy.toInt().coerceAtLeast(1)
                // A rough fix doesn't push out a sharp one that is still fresh.
                if (here == null || w <= here!!.within * 1.5f || now - at > 15_000) { here = Here(x.latitude, x.longitude, w); at = now } }
            override fun onProviderDisabled(provider: String) = Unit; override fun onProviderEnabled(provider: String) = Unit
            @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit }
        fun go() { if (allowed) runCatching { val on = lm.getProviders(true); listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in on }.forEach { lm.requestLocationUpdates(it, 1_000L, 0f, l, Looper.getMainLooper()) } } }
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) go(); if (e == Lifecycle.Event.ON_PAUSE) lm.removeUpdates(l) }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs); lm.removeUpdates(l) }
    }
    return here
}

/** Which way the top of the phone points, in degrees from true north. */
@Composable private fun rememberHeading(here: Here?): Float? {
    val c = LocalContext.current; var deg by remember { mutableStateOf<Float?>(null) }
    val off = remember(here != null) { here?.let { GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), 0f, System.currentTimeMillis()).declination } ?: 0f }
    DisposableEffect(off) { val sm = c.getSystemService(SensorManager::class.java); val s = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val l = object : SensorEventListener { val m = FloatArray(9); val o = FloatArray(3)
            override fun onSensorChanged(e: SensorEvent) { SensorManager.getRotationMatrixFromVector(m, e.values); SensorManager.getOrientation(m, o); val d = (Math.toDegrees(o[0].toDouble()).toFloat() + off + 360) % 360
                val old = deg; if (old == null || kotlin.math.abs(((d - old + 540) % 360) - 180) > 3) deg = d }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit }
        if (s != null) sm.registerListener(l, s, SensorManager.SENSOR_DELAY_UI); onDispose { sm.unregisterListener(l) } }
    return deg
}

private fun Context.has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

@Composable internal fun HiddenList(store: HiddenStore, onExit: () -> Unit, onLeave: () -> Unit, onFind: (String) -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val all by store.pieces.collectAsState()
    var placed by remember { mutableStateOf(c.has(Manifest.permission.ACCESS_FINE_LOCATION)) }; var note by remember { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { placed = c.has(Manifest.permission.ACCESS_FINE_LOCATION); if (!placed) note = "Distances need your exact place. You can still open a piece when you're there." }
    val here = rememberHere(placed); val heading = rememberHeading(here)
    val bring = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) scope.launch { val p = withContext(Dispatchers.IO) { runCatching { c.contentResolver.openInputStream(u)?.let(store::bring) }.getOrNull() }
        note = if (p == null) "That isn't a piece of hidden art." else "Added “${p.title}”."; if (p != null) HiddenNear.follow(c) } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground) }; Text("Hidden layer", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground) }
        Text(if (all.isEmpty()) "Paint with light on a real wall. It stays there, invisible, until someone you send it to stands in front of it." else "Stand still when you look through the phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onLeave, Modifier.fillMaxWidth()) { Text("Leave something here") }
        OutlinedButton({ bring.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Add one from a friend") }
        note?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (all.isNotEmpty() && !placed) TextButton({ ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("Show how far they are") }
        all.groupBy { it.mine }.toSortedMap().forEach { (mine, l) -> Text(if (mine) "Left by you" else "Sent to you", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            l.sortedBy { p -> here?.let { HiddenMath.metres(it.lat, it.lon, p.lat, p.lon) } ?: 0.0 }.forEach { PieceRow(it, here, heading, { onFind(it.id) }, { note = share(c, store, it) }, { store.remove(it.id); HiddenNear.follow(c) }) } }
        if (all.any { !it.mine && it.foundAt == null }) NearSwitch(ask = { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, placed = placed)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable private fun NearSwitch(ask: () -> Unit, placed: Boolean) {
    val c = LocalContext.current; var on by remember { mutableStateOf(HiddenNear.on(c) && HiddenNear.may(c)) }; val consent = rememberNotificationConsent()
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) consent { HiddenNear.turn(c, true); on = true } }
    Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Tell me when I'm near one", color = MaterialTheme.colorScheme.onBackground); Text("Android checks now and then, less often while the screen is off. Needs location “All the time”.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        GooeySwitch(on, { want -> if (!want) { HiddenNear.turn(c, false); on = false } else if (!placed) ask() else if (HiddenNear.may(c)) consent { HiddenNear.turn(c, true); on = true } else always.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) }
}

@Composable private fun PieceRow(p: Piece, here: Here?, heading: Float?, onOpen: () -> Unit, onShare: () -> Unit, onRemove: () -> Unit) {
    var sure by remember { mutableStateOf(false) }; val away = here?.let { HiddenMath.metres(it.lat, it.lon, p.lat, p.lon) }; val ink = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)).clickable(role = Role.Button, onClick = onOpen).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { Text(p.title.ifBlank { "Untitled" }, color = ink, style = MaterialTheme.typography.titleMedium)
                val where = if (away == null || here == null) null else if (HiddenMath.close(p, away, here.within)) "Right around here" else HiddenMath.far(away) + " " + HiddenMath.compass(HiddenMath.bearing(here.lat, here.lon, p.lat, p.lon))
                Text(listOfNotNull(p.by.takeIf { !p.mine && it.isNotBlank() }?.let { "From $it" }, where, if (p.shows == Shows.Dark) "only after dark" else null, if (!p.mine && p.foundAt != null) "found" else null).joinToString(" · ").ifBlank { "Tap to look for it" }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            if (here != null && heading != null && away != null && !HiddenMath.close(p, away, here.within)) Pointer((HiddenMath.bearing(here.lat, here.lon, p.lat, p.lon).toFloat() - heading), 34)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton(onShare) { Text("Send") }; TextButton({ if (sure) onRemove() else sure = true }) { Text(if (sure) "Really delete?" else "Delete") } }
    }
}

@Composable private fun Pointer(turn: Float, size: Int) { val ink = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(size.dp).semantics { contentDescription = "Direction" }) { rotate(turn) { val w = this.size.width; drawPath(Path().apply { moveTo(w / 2, w * 0.06f); lineTo(w * 0.86f, w * 0.92f); lineTo(w / 2, w * 0.72f); lineTo(w * 0.14f, w * 0.92f); close() }, ink) } } }

/** Hands the file to Android's share sheet. Says what is in it, because it holds a place. */
private fun share(c: Context, store: HiddenStore, p: Piece): String = runCatching {
    val f = File(File(c.cacheDir, "exports").apply { mkdirs() }, p.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifBlank { "Hidden art" } + ".${HiddenFile.EXT}"); store.fileOf(p.id).copyTo(f, true)
    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(c, "${c.packageName}.files", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Send ${p.title}"))
    "The file holds the place and a picture of the spot. They open it in Hidden layer with Add one from a friend."
}.getOrElse { "That couldn't be sent." }

// ---------------------------------------------------------------- the camera

private fun Context.activity(): Activity? { var c: Context? = this; while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }; return null }

/** Permission, ARCore and the camera's life around what is drawn over it. */
@Composable private fun WithCamera(piece: Piece?, spot: Bitmap?, onBack: () -> Unit, over: @Composable BoxScope.(HiddenAr) -> Unit) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val view = LocalView.current
    var allowed by remember { mutableStateOf(c.has(Manifest.permission.CAMERA)) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var session by remember { mutableStateOf<Session?>(null) }; var problem by remember { mutableStateOf<String?>(null) }; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(again, allowed) { if (!allowed || session != null) return@LaunchedEffect; val a = c.activity() ?: return@LaunchedEffect
        problem = try { if (ArCoreApk.getInstance().requestInstall(a, true) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) "Install or update “Google Play Services for AR”, then come back." else { session = Session(a); null }
        } catch (_: com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException) { "This phone doesn't support Google's AR, so it can't show hidden art."
        } catch (_: com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException) { "This needs “Google Play Services for AR” from the Play Store."
        } catch (e: Exception) { "The AR camera couldn't start: ${e.message ?: e.javaClass.simpleName}" } }
    val s = session
    if (!allowed || s == null) { Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(if (!allowed) "Hidden art shows through the camera. The only picture kept is the one you take of the spot." else problem ?: "Starting the camera…", color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        if (!allowed) Button({ ask.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") } else if (problem != null) Button({ again++ }) { Text("Try again") }; TextButton(onBack) { Text("Back") } }; return }
    val ar = remember(s) { HiddenAr(c, s, piece, spot) }; var gl by remember { mutableStateOf<GLSurfaceView?>(null) }
    DisposableEffect(s, owner, gl) { val g = gl ?: return@DisposableEffect onDispose { }
        fun go() { runCatching { s.resume() }.onFailure { problem = "The camera is in use by something else." }; g.onResume() }; fun rest() { g.onPause(); runCatching { s.pause() } }
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) go(); if (e == Lifecycle.Event.ON_PAUSE) rest() }
        view.keepScreenOn = true; owner.lifecycle.addObserver(obs)
        onDispose { view.keepScreenOn = false; owner.lifecycle.removeObserver(obs); rest(); Thread { runCatching { s.close() } }.start() } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ x -> GLSurfaceView(x).apply { setEGLContextClientVersion(2); preserveEGLContextOnPause = true; setRenderer(ar); renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY; gl = this } }, Modifier.fillMaxSize())
        over(ar); problem?.let { Say(it, Modifier.align(Alignment.Center)) }
    }
}

@Composable private fun Say(t: String, m: Modifier = Modifier) = Text(t, m.padding(horizontal = 20.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xB3060A14)).padding(horizontal = 14.dp, vertical = 9.dp), color = Color.White, textAlign = TextAlign.Center)

private val PAINT = listOf("Ice" to 0xFF39F3FF, "Pink" to 0xFFFF4FD8, "Violet" to 0xFF9B6BFF, "Lime" to 0xFF8CFF5A, "Gold" to 0xFFFFC247, "Fire" to 0xFFFF5A36)
/** How much of the screen's width the frame takes, and its shape. */
private const val PART = 0.84f; private const val SHAPE = 0.86f

@Composable private fun LeaveScreen(store: HiddenStore, onBack: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    var placed by remember { mutableStateOf(c.has(Manifest.permission.ACCESS_FINE_LOCATION)) }; val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { placed = c.has(Manifest.permission.ACCESS_FINE_LOCATION) }
    val here = rememberHere(placed); var naming by remember { mutableStateOf(false) }; var writing by remember { mutableStateOf(false) }
    WithCamera(null, null, onBack) { ar ->
        val st by ar.state.collectAsState(); LaunchedEffect(st.problem) { if (st.problem != null) { delay(4_000); ar.said() } }
        var color by remember { mutableIntStateOf(PAINT[0].second.toInt()) }; var wall by remember { mutableStateOf(true) }; var thick by remember { mutableStateOf(false) }
        LaunchedEffect(color, wall, thick) { ar.color = color; ar.wall = wall; ar.width = if (thick) 0.045f else 0.018f }
        if (st.set) Box(Modifier.fillMaxSize().semantics { contentDescription = "Paint by holding your finger down" }.pointerInput(Unit) { awaitEachGesture { try { var p = awaitFirstDown(); do { ar.finger = p.position.x / size.width to p.position.y / size.height; p.consume(); p = awaitPointerEvent().changes.firstOrNull { it.id == p.id } ?: break } while (p.pressed) } finally { ar.finger = null } } })
        BoxWithConstraints(Modifier.fillMaxSize()) { val aspect = maxWidth / maxHeight
            if (st.spot == null) { Box(Modifier.align(Alignment.Center).fillMaxWidth(PART).aspectRatio(SHAPE).border(2.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(26.dp)))
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    Say(st.problem ?: if (!st.tracking) "Move the phone slowly so it can find its place" else "Fill the frame with something flat that won't change: a sign, a mural, bricks. This picture goes with your art.")
                    Button({ ar.take(PART, PART / SHAPE * aspect) }, enabled = st.tracking) { Text("This is the spot") } } }
            else if (!st.set) Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Say(st.problem ?: "Checking that it can find this spot again. Keep it in view and move a little."); OutlinedButton({ ar.retake() }) { Text("Use another spot", color = Color.White) } }
        }
        IconButton(onBack, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
        if (st.set && !naming) { Say(st.problem ?: if (st.lines + st.words == 0) "Found it. Hold your finger down and paint." else "Walk round it to see it from the side", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp))
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { PAINT.forEach { (n, v) -> val on = color == v.toInt(); Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { color = v.toInt() }.semantics { contentDescription = n }.padding(if (on) 3.dp else 9.dp).clip(CircleShape).background(Color(v)).border(if (on) 3.dp else 0.dp, Color.White, CircleShape)) } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { FilterChip(wall, { wall = !wall }, { Text(if (wall) "On the wall" else "In the air", color = Color.White) }); FilterChip(thick, { thick = !thick }, { Text("Thick", color = Color.White) }) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { OutlinedButton({ writing = true }) { Text("Words", color = Color.White) }; OutlinedButton({ ar.undo() }, enabled = st.lines + st.words > 0) { Text("Undo", color = Color.White) }; Button({ naming = true; if (!placed) askPlace.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, enabled = st.lines + st.words > 0) { Text("Leave it") } }
            } }
        if (writing) Ask("What should it say?", "Write it on the wall", { writing = false }) { t, _ -> ar.write(t); writing = false }
        if (naming) { val prefs = remember { c.getSharedPreferences("hidden", Context.MODE_PRIVATE) }
            Ask("Name it", if (!placed) "It needs your place" else if (here == null) "Finding your place…" else "Leave it here", { naming = false }, by = prefs.getString("by", "").orEmpty(), ready = here != null, blank = true, dark = true) { t, x ->
                val h = here ?: return@Ask; prefs.edit().putString("by", x.by).apply(); val spot = st.spot ?: return@Ask
                ar.done { lines, words -> val p = Piece("h" + java.util.UUID.randomUUID().toString().take(18), t.ifBlank { "Untitled" }, x.by, h.lat, h.lon, h.within, System.currentTimeMillis(), st.wide.coerceIn(0.05f, 20f), if (x.dark) Shows.Dark else Shows.Always, lines, words)
                    scope.launch { val ok = withContext(Dispatchers.IO) { runCatching { store.keep(p, ByteArrayOutputStream().also { spot.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()) }.isSuccess }
                        if (ok) { Fresh.did(c, "hidden"); onBack() } else android.widget.Toast.makeText(c, "It couldn't be saved. Is the storage full?", android.widget.Toast.LENGTH_LONG).show() } } } }
    }
}

internal data class Extra(val by: String, val dark: Boolean)
@Composable private fun BoxScope.Ask(title: String, yes: String, onNo: () -> Unit, by: String? = null, ready: Boolean = true, blank: Boolean = false, dark: Boolean = false, onYes: (String, Extra) -> Unit) {
    var t by remember { mutableStateOf("") }; var from by remember { mutableStateOf(by.orEmpty()) }; var night by remember { mutableStateOf(false) }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(t, { t = it.take(60) }, Modifier.fillMaxWidth().semantics { contentDescription = title }, singleLine = true)
        if (by != null) OutlinedTextField(from, { from = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("From (they see this)") }, singleLine = true)
        if (dark) Row(verticalAlignment = Alignment.CenterVertically) { Text("Only shows after dark", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface); GooeySwitch(night, { night = it }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton(onNo) { Text("Not yet") }; Button({ onYes(t.trim(), Extra(from.trim(), night)) }, enabled = ready && (blank || t.isNotBlank())) { Text(yes) } }
    }
}

@Composable private fun FindScreen(store: HiddenStore, p: Piece, onBack: () -> Unit) {
    val c = LocalContext.current; var looking by remember { mutableStateOf(false) }; val pic by produceState<Bitmap?>(null, p.id) { value = withContext(Dispatchers.IO) { store.spot(p.id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } } }
    val placed = c.has(Manifest.permission.ACCESS_FINE_LOCATION); val here = rememberHere(placed && !looking); val heading = rememberHeading(here)
    val away = here?.let { HiddenMath.metres(it.lat, it.lon, p.lat, p.lon) }; val close = here != null && HiddenMath.close(p, away!!, here.within); val open = HiddenMath.open(p, System.currentTimeMillis())
    val turn = if (here != null && heading != null) ((HiddenMath.bearing(here.lat, here.lon, p.lat, p.lon).toFloat() - heading + 540) % 360) - 180 else null
    // The watch leads too: a tap ahead, one long right, two short left, three when you're there. Only when the way changes, and now and then.
    val way = if (looking || away == null) null else if (close) FindWire.Way.Here else turn?.let { Aim(it, away.toFloat(), 0f).way }
    LaunchedEffect(way) { while (way != null) { delay(700); runCatching { WatchLink.sendToWatch(c, FindWire.send(way, (away!! / 0.7).toInt())) }; if (way == FindWire.Way.Here) break; delay(9_000) } }
    if (!looking) { Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground) }; Text(p.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground) }
        if (!close && turn != null) Pointer(turn, 150)
        Text(when { away == null -> "Go to where this picture was taken"; close -> "It's right around here. Look for this:"; else -> HiddenMath.far(away) + " away" }, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        pic?.let { Image(it.asImageBitmap(), "Picture of the spot", Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(24.dp)), contentScale = ContentScale.Fit) }
        if (!open) Text("This one only shows after dark.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ looking = true }, Modifier.fillMaxWidth(), enabled = pic != null && open) { Text("Look for it") }
        if (!close && placed) Text("Your watch taps the way: once straight on, long for right, two short for left. Watch the street, not the phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }; return }
    WithCamera(p, pic, { looking = false }) { ar ->
        val st by ar.state.collectAsState(); var late by remember { mutableStateOf(false) }; LaunchedEffect(st.set) { if (st.set) { runCatching { c.getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createWaveform(FindWire.buzz(FindWire.Way.Here), -1)) }; if (!p.mine) { store.found(p.id, System.currentTimeMillis()); Fresh.did(c, "hidden-find"); HiddenNear.follow(c) } } else { delay(20_000); late = true } }
        IconButton({ looking = false }, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            if (!st.shown) { pic?.let { Image(it.asImageBitmap(), "Picture of the spot", Modifier.size(110.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop) }
                Say(if (!st.tracking) "Move the phone slowly so it can find its place" else "Point at this, close enough to fill a good part of the screen")
                if (late) OutlinedButton({ ar.showAnyway() }) { Text("Show it here anyway", color = Color.White) } }
            else { Say(if (!st.set) "Not in its own place: the spot wasn't recognised" else if (p.by.isBlank()) p.title else "${p.title}, from ${p.by}"); OutlinedButton({ ar.again() }) { Text("Play it again", color = Color.White) } }
        }
    }
}
