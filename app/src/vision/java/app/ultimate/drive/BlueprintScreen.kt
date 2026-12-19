package app.ultimate.drive

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

private val mint = Color(0xFF71F6D3)
private val ink = Color(0xFF08111C)
private val haze = Color(0xFFB4C9DA)
private val panel = Color(0xFF142439)
private val curve = RoundedCornerShape(24.dp)
private fun date(file: File) = SimpleDateFormat("MMM d · HH:mm:ss",Locale.getDefault()).format(Date(file.lastModified()))

@Composable
internal fun BlueprintEntry(open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(curve).background(Brush.horizontalGradient(listOf(Color(0xFF103F40),panel)))
        .clickable(onClick=open).padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Blueprint",color=mint,fontWeight=FontWeight.Bold,fontSize=21.sp)
            Text("Photo, video and sensor history",color=Color.White,fontSize=14.sp)
        }
        Text("Open  ›",color=mint)
    }
}

@Composable
private fun Action(label: String, enabled: Boolean = true, primary: Boolean = false, click: () -> Unit) {
    Button(onClick=click,enabled=enabled,colors=ButtonDefaults.buttonColors(
        containerColor=if (primary) mint else panel, contentColor=if (primary) ink else Color.White,
        disabledContainerColor=panel,disabledContentColor=haze.copy(alpha=.64f)),
        contentPadding=PaddingValues(horizontal=14.dp,vertical=10.dp),modifier=Modifier.heightIn(min=48.dp)) { Text(label) }
}

@Composable
private fun Trace(values: List<Float>, progress: Float? = null) {
    Canvas(Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(14.dp)).background(ink)) {
        for (i in 1..7) drawLine(haze.copy(alpha=.12f),Offset(size.width*i/8,0f),Offset(size.width*i/8,size.height))
        drawLine(haze.copy(alpha=.3f),Offset(0f,center.y),Offset(size.width,center.y))
        fun point(i:Int) = Offset(size.width*i/values.lastIndex.coerceAtLeast(1),
            center.y - ((values[i]-9.81f)/8f).coerceIn(-1f,1f)*center.y)
        for (i in 1 until values.size) drawLine(mint,point(i-1),point(i),2.dp.toPx())
        progress?.let { drawLine(Color.White,Offset(size.width*it,0f),Offset(size.width*it,size.height),2.dp.toPx()) }
    }
}

@Composable
internal fun BlueprintScreen(exit: () -> Unit) {
    val ctx = LocalContext.current
    var library by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<File?>(null) }
    if (review != null) {
        Review(checkNotNull(review)) { review = null; library = true }
        return
    }
    if (library) {
        BackHandler { library = false }
        var items by remember { mutableStateOf<List<File>?>(null) }
        LaunchedEffect(Unit) { items = withContext(Dispatchers.IO) { BlueprintFiles.all(ctx) } }
        Column(Modifier.fillMaxSize().background(ink).verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Action("‹  Capture") { library = false }
            Text("My Blueprints",fontSize=28.sp,color=Color.White)
            Text("Private on this phone · exports include any recorded location and audio.",color=haze)
            if (items?.isEmpty() == true) Text("Your first capture will appear here.",color=mint)
            items.orEmpty().forEach { folder ->
                val mode = when {
                    File(folder,"capture.jpg").exists() -> "Photo"
                    File(folder,"capture.mp4").exists() -> "Video"
                    else -> "Signals"
                }
                Action("$mode   ·   ${date(folder)}   ›") { review = folder }
            }
        }
        return
    }
    Capture(exit,{ library = true },{ review = it })
}

@Composable
private fun Capture(exit: () -> Unit, library: () -> Unit, inspect: (File) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val dash by DashCam.state.collectAsState()
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var movie by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf(false) }
    var location by remember { mutableStateOf(false) }
    var bluetooth by remember { mutableStateOf(false) }
    var audio by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf("") }
    val feed = remember(location,bluetooth) { BlueprintFeed(ctx) }
    val cam = remember(feed) { BlueprintCamera(ctx,feed) }
    val view = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var graph by remember { mutableStateOf(emptyList<Float>()) }
    var count by remember { mutableLongStateOf(0) }
    var opened by remember { mutableLongStateOf(now) }
    val blePermission = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_SCAN else Manifest.permission.ACCESS_FINE_LOCATION
    fun allowed(p: String) = ContextCompat.checkSelfPermission(ctx,p) == PackageManager.PERMISSION_GRANTED
    fun enable(which: String, ok: Boolean) {
        notice = if (ok) "" else "Permission unavailable · other channels still work"
        when(which) {
            "Camera" -> camera = ok
            "GPS" -> location = ok
            "BLE" -> bluetooth = ok
            "Mic" -> audio = ok
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        enable(pending,allowed(when(pending) {
            "Camera" -> Manifest.permission.CAMERA
            "GPS" -> Manifest.permission.ACCESS_FINE_LOCATION
            "BLE" -> blePermission
            else -> Manifest.permission.RECORD_AUDIO
        }))
    }
    fun request(which: String, p: String) {
        pending = which
        if (allowed(p)) enable(which,true) else permissions.launch(if (p == Manifest.permission.ACCESS_FINE_LOCATION)
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,p) else arrayOf(p))
    }
    DisposableEffect(owner,cam) {
        val observer = LifecycleEventObserver { _,event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) { resumed = false; cam.stop() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(feed,resumed) {
        if (resumed) {
            feed.start()
            if (location) feed.locate()
            if (bluetooth) feed.bluetooth()
            opened = SystemClock.elapsedRealtimeNanos()
        }
        onDispose { feed.close() }
    }
    DisposableEffect(cam,camera,movie,owner) {
        if (camera) cam.bind(view,owner,movie)
        onDispose { if (camera) cam.unbind() }
    }
    LaunchedEffect(feed,resumed) {
        while (resumed) {
            now = SystemClock.elapsedRealtimeNanos()
            graph = feed.graph()
            count = feed.samples
            delay(100)
        }
    }
    BackHandler { if (cam.filming) cam.stop() else if (!cam.busy) exit() }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102E36),ink,ink)))
        .verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            Action("‹  Back",!cam.busy) { exit() }
            Text("Blueprint",color=Color.White,fontWeight=FontWeight.Bold,fontSize=22.sp)
            Action("Library",!cam.busy) { library() }
        }
        Box(Modifier.fillMaxWidth().height(226.dp).clip(curve).background(panel),contentAlignment=Alignment.Center) {
            if (camera) AndroidView(factory={ view },modifier=Modifier.fillMaxSize())
            else Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Text("Capture a moment",color=Color.White,fontSize=24.sp)
                Text("Signals are ready without a camera.",color=haze,fontSize=14.sp)
                Spacer(Modifier.height(12.dp))
                Action(if (dash.startedMs > 0L) "Dash cam active" else "Open camera",!cam.busy && dash.startedMs == 0L,true) { request("Camera",Manifest.permission.CAMERA) }
            }
            Text(if (cam.filming) "● REC  ${(now-cam.trigger)/1_000_000_000}s" else "${feed.channels} sources  ·  $count observations",
                modifier=Modifier.align(Alignment.BottomStart).padding(10.dp).clip(curve).background(ink.copy(alpha=.86f)).padding(10.dp),
                color=if (cam.filming) Color(0xFFFFAD99) else mint,fontSize=13.sp)
        }
        if (camera) Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.horizontalScroll(rememberScrollState())) {
            Action("Photo",!cam.busy,!movie) { movie=false; audio=false }
            Action("Video",!cam.busy,movie) { movie=true }
            if (movie) Action(if (audio) "Mic on" else "Mic off",!cam.busy,audio) {
                if (audio) audio=false else request("Mic",Manifest.permission.RECORD_AUDIO)
            }
            Action("Close camera",!cam.busy) { camera=false; audio=false }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp),modifier=Modifier.horizontalScroll(rememberScrollState())) {
            if (camera) Action(if (cam.filming) "Stop & save" else if (movie) "Record" else "Take photo",
                cam.filming || (resumed && cam.ready && !cam.busy),true) {
                if (cam.filming) cam.stop() else cam.capture(movie,audio)
            }
            Action("Save signals",resumed && !cam.busy,!camera) { cam.begin(); cam.commit("Signals") }
            Action("Moment",resumed && !cam.busy) {
                cam.begin()
                scope.launch {
                    for (i in 10 downTo 1) { cam.status = "Collecting signals · $i s left"; delay(1000) }
                    cam.commit("Moment")
                }
            }
        }
        if (cam.saved != null) Action("Review saved Blueprint  ›",!cam.busy,true) { cam.saved?.let(inspect) }
        Text(if (camera || cam.busy || cam.saved != null || cam.status.startsWith("Save failed")) cam.status else "Local only · no microphone or camera required",color=mint)
        Text("Motion  ·  acceleration including gravity (m/s²)",color=haze,fontSize=13.sp)
        Trace(graph)
        Text(listOfNotNull(feed.lux?.let { "${it.toInt()} lx" },feed.pressure?.let { "${it.toInt()} hPa" },
            feed.strength?.let { "Last BLE $it dBm" }).joinToString("   ·   "),color=Color.White)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.horizontalScroll(rememberScrollState())) {
            Action(if (!location) "GPS off" else if (feed.fixTime == null) "GPS · ${feed.gps}" else BlueprintClock.state(feed.fixTime,now),!cam.busy,location) {
                if (location) location=false else request("GPS",Manifest.permission.ACCESS_FINE_LOCATION)
            }
            Action("BLE · ${feed.radio}",!cam.busy,bluetooth) {
                if (bluetooth) bluetooth=false else request("BLE",blePermission)
            }
        }
        if (location) Action("Read Wi-Fi cache · ${feed.wifi}",!cam.busy) { feed.wifiSnapshot() }
        if (notice.isNotBlank()) Text(notice,color=Color(0xFFFFCB99))
        Text("Up to ${((now-opened)/1_000_000_000).coerceIn(0L,10L)} s of recent signals available. Moment adds 10 s after your tap. No pre-roll video or audio.",color=haze)
        Text("GPS enables an optional Wi-Fi cache reading. Results up to 30 seconds old retain their scan time. No network names or addresses.",color=haze,fontSize=13.sp)
        Text("Changing GPS or Bluetooth starts a new signal buffer. BLE samples signal strength only. Saved captures stay private until exported. Use while parked.",color=haze,fontSize=13.sp)
    }
}

private data class Playback(val title: String,val summary: String,val points: List<Pair<Long,Float>>,val trigger: Long)
private fun loadTake(dir: File): Playback {
    val m = JSONObject(File(dir,"manifest.json").readText())
    val points = mutableListOf<Pair<Long,Float>>()
    val counts = linkedMapOf<String,Int>()
    File(dir,"timeline.jsonl").forEachLine { line ->
        val row = JSONObject(line)
        val name = row.getString("source")
        counts[name] = (counts[name] ?: 0)+1
        if (name == "android.sensor.accelerometer") {
            val values = row.getJSONArray("values")
            points.add(row.getLong("eventNs") to kotlin.math.sqrt((0..2).sumOf { val x=values.getDouble(it); x*x }).toFloat())
        }
    }
    return Playback(m.getString("mode")+" · "+m.getString("reason"),
        counts.entries.joinToString("\n") { "${it.key.removePrefix("android.sensor.").replace('_',' ')}   ·   ${it.value}" },points,m.getLong("triggerNs"))
}

@Composable
private fun Review(dir: File, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<Playback?>(null) }
    var slider by remember { mutableFloatStateOf(0f) }
    var player by remember { mutableStateOf<VideoView?>(null) }
    val movie = File(dir,"capture.mp4")
    val image = File(dir,"capture.jpg")
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                note = withContext(Dispatchers.IO) {
                    runCatching { BlueprintFiles.export(dir,checkNotNull(ctx.contentResolver.openOutputStream(uri))) }
                        .fold({"Exported successfully"},{"Export failed · check destination"})
                }
                busy = false
            }
        }
    }
    LaunchedEffect(dir) {
        data = withContext(Dispatchers.IO) { runCatching { loadTake(dir) }.getOrNull() }
        if (data == null) note = "Cannot read timeline"
    }
    BackHandler { if (!busy) back() }
    DisposableEffect(dir) { onDispose { player?.stopPlayback() } }
    Column(Modifier.fillMaxSize().background(ink).verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Action("‹  Library",!busy) { back() }
        Text(data?.title ?: "Blueprint",color=Color.White,fontSize=24.sp)
        Text(date(dir),color=mint)
        if (image.exists()) {
            var pic by remember(dir) { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(dir) {
                pic = withContext(Dispatchers.IO) { runCatching {
                    val rotation = androidx.exifinterface.media.ExifInterface(image.path).rotationDegrees
                    val bitmap = checkNotNull(BitmapFactory.decodeFile(image.path,BitmapFactory.Options().apply { inSampleSize = 4 }))
                    android.graphics.Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,
                        android.graphics.Matrix().apply { postRotate(rotation.toFloat()) },true)
                }.getOrNull() }
            }
            pic?.let { Image(it.asImageBitmap(),"Captured photo",Modifier.fillMaxWidth().height(280.dp)) }
        }
        if (movie.exists()) {
            AndroidView(factory={ c -> VideoView(c).apply {
                player=this
                setVideoPath(movie.path)
                setOnPreparedListener { seekTo(1) }
                setMediaController(android.widget.MediaController(c).also { it.setAnchorView(this) })
            } },modifier=Modifier.fillMaxWidth().height(260.dp))
            Action("Play / pause") { player?.let { if (it.isPlaying) it.pause() else it.start() } }
        }
        data?.let { d ->
            if (d.points.isNotEmpty()) {
                val peak = remember(d) { d.points.indices.maxByOrNull { kotlin.math.abs(d.points[it].second-9.81f) } ?: 0 }
                val p = d.points[(slider*d.points.lastIndex).toInt()]
                val seconds = (p.first-d.trigger)/1e9
                Text("%+.2f s from tap or Keep   ·   %.2f m/s²".format(seconds,p.second),color=mint)
                Trace(remember(d) { d.points.map { it.second } },slider)
                Action("Jump to strongest motion") {
                    slider = peak.toFloat()/d.points.lastIndex.coerceAtLeast(1)
                    player?.pause()
                    player?.seekTo(((d.points[peak].first-d.trigger)/1_000_000L).coerceAtLeast(0L).toInt())
                }
                Slider(value=slider,onValueChange={ slider=it; player?.pause() },onValueChangeFinished={
                    val stamp = d.points[(slider*d.points.lastIndex).toInt()].first
                    player?.seekTo(((stamp-d.trigger)/1_000_000L).coerceAtLeast(0L).toInt())
                })
                if (movie.exists()) Text("Drag to seek approximately. Camera startup can shift video timing.",color=haze)
            }
            Text("Observed channels",color=Color.White,fontWeight=FontWeight.Bold)
            Text(d.summary.ifBlank { "No samples available" },color=haze)
        }
        Text("Exports include all collected data, including precise GPS and audio if enabled. Drive clips stay in your gallery.",color=haze)
        Text("Your export is an unencrypted ZIP archive.",color=haze,fontSize=13.sp)
        Action("Export .ubp archive",!busy,true) { export.launch("Blueprint-${dir.name.take(13)}.ubp") }
        if (note.isNotEmpty()) Text(note,color=mint)
        Action("Delete private copy",!busy) { confirm=true }
    }
    if (confirm) AlertDialog(onDismissRequest={ confirm=false },title={ Text("Delete this Blueprint?") },
        text={ Text("This removes the local capture and sensor history. Gallery clips and exported copies remain.") },
        confirmButton={ TextButton(onClick={
            confirm=false; player?.stopPlayback(); busy=true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { dir.deleteRecursively() }.getOrDefault(false) }
                busy=false
                if (ok) back() else note="Could not delete capture"
            }
        }) { Text("Delete") } },dismissButton={ TextButton(onClick={ confirm=false }) { Text("Cancel") } })
}
