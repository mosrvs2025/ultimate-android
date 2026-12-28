package app.ultimate.drive

import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.DropdownMenu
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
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
            Text("Audio, video and sensor history",color=Color.White,fontSize=14.sp)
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
            Action("‹  Back to live") { library = false }
            Text("Saved moments",fontSize=28.sp,color=Color.White)
            Text("Tap one to see what happened. Private on this phone; an export includes any location and sound it recorded.",color=haze)
            if (items?.isEmpty() == true) Text("Nothing saved yet. Use Save a moment on the live screen.",color=mint)
            items.orEmpty().forEach { folder ->
                val mode = when {
                    File(folder,"capture.m4a").exists() -> "Audio"
                    File(folder,"capture.jpg").exists() -> "Photo"
                    File(folder,"capture.mp4").exists() -> "Video"
                    else -> "Sensor snapshot"
                }
                Action("$mode   ·   ${date(folder)}   ›") { review = folder }
            }
        }
        return
    }
    Capture(exit,{ library = true },{ review = it })
}

@OptIn(ExperimentalFoundationApi::class,ExperimentalLayoutApi::class)
@Composable
private fun Capture(exit: () -> Unit, library: () -> Unit, inspect: (File) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val dash by DashCam.state.collectAsState()
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var mode by remember { mutableStateOf("Record") }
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
    // Bluetooth scans that may place devices on a map (Ambient's signal map) need Location too, so Android delivers results only with both.
    val bleNeeds = listOfNotNull(blePermission, Manifest.permission.ACCESS_FINE_LOCATION).distinct()
    fun allowed(p: String) = if (p == blePermission) bleNeeds.all { ContextCompat.checkSelfPermission(ctx,it) == PackageManager.PERMISSION_GRANTED }
        else ContextCompat.checkSelfPermission(ctx,p) == PackageManager.PERMISSION_GRANTED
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
        if (allowed(p)) enable(which,true) else permissions.launch(when {
            p == blePermission -> (bleNeeds + Manifest.permission.ACCESS_COARSE_LOCATION).toTypedArray()
            p == Manifest.permission.ACCESS_FINE_LOCATION -> arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,p)
            else -> arrayOf(p) })
    }
    val recordPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notice = if (granted) "Microphone ready · tap Record to start" else "Mic unavailable · signal capture still works"
    }
    DisposableEffect(owner,cam) {
        val observer = LifecycleEventObserver { _,event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) { resumed = false; cam.stop() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); cam.finishAudio("Screen closed") }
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
    LaunchedEffect(cam.saved,resumed) {
        if (resumed) cam.saved?.let(inspect)
    }
    BackHandler { if (cam.listening) cam.finishAudio("Manual") else if (cam.filming) cam.stop() else if (!cam.busy) exit() }
    var about by remember { mutableStateOf(false) }
    val ambient by AmbientLog.state
    // The panel a choice opens is under the fold on a phone: bring it up, so it's plain that something happened.
    val panelView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var chosen by remember { mutableIntStateOf(0) }
    LaunchedEffect(chosen,cam.listening) { if (chosen>0 || cam.listening) { delay(60); panelView.bringIntoView() } }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102E36),ink,ink)))
        .verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Action("‹  Back",!cam.busy) { exit() }
            Text("Blueprint",Modifier.weight(1f).padding(start=10.dp),color=Color.White,fontWeight=FontWeight.Bold,fontSize=21.sp)
            Action("Saved  ›",!cam.busy) { library() }
        }
        Text("What your phone senses around you, right now. Tap any tile to see what it means.",color=haze,fontSize=14.sp)

        // ---- around you, live
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Around you",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp,modifier=Modifier.weight(1f))
            val rate=if(now>opened) (count*1_000_000_000L/(now-opened).coerceAtLeast(1L)) else 0L
            Text(if(resumed) "● Live · $rate readings/s" else "Paused",color=if(resumed) mint else haze,fontSize=12.sp)
        }
        AroundYou(tiles(feed,graph,location,bluetooth,now))

        // ---- optional sources, each saying what it found
        Text("Sense more",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp)
        Text("These use extra permissions and battery, so they're off until you turn them on.",color=haze,fontSize=13.sp)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            val gpsState = when {
                !location -> "Off"
                feed.fixTime != null -> feed.accuracyM?.let { "Found you · within ${it.toInt()} m" } ?: "Found you"
                feed.gps == "Searching" -> "Looking for satellites…"
                feed.gps == "Unavailable" -> "Location is off in settings"
                else -> feed.gps
            }
            SourceChip("Location",gpsState,location,location && feed.fixTime==null && feed.gps=="Searching",!cam.busy) {
                if (location) location=false else request("GPS",Manifest.permission.ACCESS_FINE_LOCATION)
            }
            val (devices,_) = if (bluetooth) feed.devices(now) else 0 to null
            val bleState = when {
                !bluetooth -> "Off"
                feed.radio == "Scanning" -> if (devices==0) "Listening for devices…" else "$devices ${if(devices==1) "device" else "devices"} nearby"
                feed.radio == "Unavailable" -> "Bluetooth is off"
                else -> feed.radio
            }
            SourceChip("Bluetooth",bleState,bluetooth,bluetooth && feed.radio=="Scanning" && devices==0,!cam.busy) {
                if (bluetooth) bluetooth=false else request("BLE",blePermission)
            }
            val wifiState = when {
                !location -> "Needs Location"
                feed.wifiSeen.isNotEmpty() -> "${feed.wifiSeen.size} networks · tap to refresh"
                feed.wifi == "Off" -> "Tap to read"
                feed.wifi == "No recent results" -> "None in the last 30 s"
                else -> feed.wifi
            }
            SourceChip("Wi-Fi",wifiState,location && feed.wifiSeen.isNotEmpty(),false,!cam.busy) {
                if (!location) request("GPS",Manifest.permission.ACCESS_FINE_LOCATION) else feed.wifiSnapshot()
            }
        }
        if (notice.isNotBlank()) Text(notice,color=Color(0xFFFFCB99))

        // ---- save a moment
        Text("Save a moment",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp,modifier=Modifier.padding(top=6.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("Snapshot","Record","Video").forEach { label ->
                Box(Modifier.weight(1f).clip(curve).background(if (mode == label) mint else panel)
                    .clickable(enabled=!cam.busy) {
                        chosen++
                        if (mode!=label) {
                            camera=false; audio=false; movie=label=="Video"; mode=label; notice=""
                            if (movie && dash.startedMs==0L) request("Camera",Manifest.permission.CAMERA)
                        }
                    }.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                    Text(label,color=if (mode==label) ink else Color.White,fontWeight=FontWeight.Bold,fontSize=14.sp)
                }
            }
        }
        Column(Modifier.fillMaxWidth().bringIntoViewRequester(panelView).clip(curve).background(panel).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(when {
                cam.listening || cam.filming -> "● Recording  ${((now-cam.trigger)/1_000_000_000).coerceAtLeast(0)} s"
                mode=="Record" -> "Record sound and sensors"
                mode=="Snapshot" -> "Save the last few seconds"
                else -> "Film with sensor readings"
            },color=if(cam.listening || cam.filming) Color(0xffffab93) else Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
            Text(when(mode) {
                "Snapshot" -> "Something just happened? Save the last ${((now-opened)/1_000_000_000).coerceIn(0L,10L)} s of readings, or the next 10 s. Add a photo if you like. No sound."
                "Video" -> "Up to a minute of video with every reading alongside. Microphone ${if(audio) "on" else "off"}."
                else -> "Sound and sensors together, until you tap Stop. Keep this screen open; leaving saves it."
            },color=haze,fontSize=14.sp)
            if (camera) AndroidView(factory={ view },modifier=Modifier.fillMaxWidth().height(216.dp).clip(curve))
            if (mode=="Record") {
                Action(if(cam.listening) "Stop & save" else "Start recording",
                    cam.listening || (resumed && !cam.busy && dash.startedMs==0L && !ambient.active),true) {
                    if (cam.listening) cam.finishAudio("Manual")
                    else if (allowed(Manifest.permission.RECORD_AUDIO)) { notice=""; cam.listen() }
                    else recordPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            } else if (camera) {
                Action(if(cam.filming) "Stop & save" else if(movie) "Record video" else "Take photo + readings",
                    cam.filming || (resumed && cam.ready && !cam.busy),true) {
                    if(cam.filming) cam.stop() else cam.capture(movie,audio)
                }
                if (movie) TextButton(enabled=!cam.busy,onClick={
                    if (audio) audio=false else request("Mic",Manifest.permission.RECORD_AUDIO)
                }) { Text(if(audio) "Mute microphone" else "Include microphone",color=mint) }
                else TextButton(enabled=!cam.busy,onClick={ camera=false }) { Text("Remove camera",color=mint) }
            } else {
                if (mode=="Snapshot") {
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Action("Save last few seconds",resumed && !cam.busy,true) { cam.begin(); cam.commit("Signals") }
                        Action("Save next 10 s",resumed && !cam.busy) {
                            cam.begin()
                            scope.launch {
                                for (i in 10 downTo 1) { cam.status = "Collecting readings · $i s left"; delay(1000) }
                                cam.commit("Moment")
                            }
                        }
                    }
                }
                TextButton(enabled=!cam.busy && dash.startedMs==0L,onClick={ request("Camera",Manifest.permission.CAMERA) }) {
                    Text(if(movie) "Turn on the camera" else "+ Add a photo",color=mint)
                }
            }
            if (ambient.active && mode=="Record" && !cam.listening) Text("A long session is running below. Stop it first, so there is one recording at a time.",color=haze,fontSize=14.sp)
            if (dash.startedMs>0L) Text("Stop the dash cam before using the microphone or camera.",color=haze)
            if (cam.busy || camera || cam.status.startsWith("Save failed") || cam.status.startsWith("Cannot record"))
                Text(cam.status,color=mint,fontSize=14.sp)
        }
        Text("Saved moments open in Saved, with a plain summary of what changed.",color=haze,fontSize=13.sp)
        // Long sessions with the screen off (Codex's Ambient): started only by you, with a notification to stop it.
        AmbientPanel(recording=cam.listening || cam.filming)
        SceneLink.transport?.let { transport ->
            ScenePanel(transport,feed,resumed,cam.busy,cam.listening || cam.filming)
        }

        ResearchPanel(feed,resumed,!cam.busy && !ambient.active && dash.startedMs==0L)

        // ---- the fine print, folded away
        Row(Modifier.fillMaxWidth().clip(curve).clickable { about=!about }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("How Blueprint works & privacy",color=mint,fontSize=15.sp,modifier=Modifier.weight(1f))
            Text(if(about) "▴" else "▾",color=mint)
        }
        if (about) Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(
                "Blueprint reads the phone's own sensors about 25 times a second while this screen is open, and keeps the last minute or so in memory. Nothing is saved until you save a moment.",
                "Motion includes gravity: a phone lying still reads about 9.81 m/s². The Motion tile shows how much that wobbles, which is what moving looks like.",
                "Location is only used while it's on. Wi-Fi reads the phone's recent scan (up to 30 s old): signal strengths and channels only, no network names or addresses.",
                "Bluetooth saves signal strength only. To count devices, the screen keeps a throwaway number for each for a few seconds; it's never saved.",
                "Turning Location or Bluetooth on or off starts a fresh buffer. Saved moments stay private on this phone until you export them. Use while parked.",
            ).forEach { Text(it,color=haze,fontSize=13.sp,lineHeight=18.sp) }
        }
    }
}

private data class Playback(val title:String,val analysis:BlueprintAnalysis,val warnings:List<String>)

private fun loadTake(dir: File): Playback {
    val m=JSONObject(File(dir,"manifest.json").readText())
    val origin=m.getLong("triggerNs")
    val end=m.getLong("endNs")
    val mode=m.getString("mode")
    val earliest=origin-m.optLong("requestedLeadSec",0L)*1_000_000_000L
    val file=File(dir,"timeline.jsonl")
    var start=origin
    // Snapshot buffers may have just started. Show only the time actually covered.
    if (earliest<origin) file.forEachLine { line ->
        val t=JSONObject(line).getLong("eventNs")
        if (t in earliest until start) start=t
    }
    val analysis=BlueprintAnalysis(origin,start,end)
    file.forEachLine { line -> analysis.read(JSONObject(line)) }
    val audio=File(dir,"capture.m4a")
    val video=File(dir,"capture.mp4")
    if (audio.isFile || video.isFile) runCatching {
        analyzeSound(if (audio.isFile) audio else video,analysis,analysis.newestVideoStart ?: origin)
    }
    val warnings=buildList {
        if (analysis.excluded>0) add("${analysis.excluded} readings outside the time window were left out of the charts.")
        if (m.optInt("streamDropped")>0) add("Storage could not keep up. Some readings are missing.")
        if (mode=="Audio" && !audio.isFile) add("The microphone recording was unavailable. Sensor readings were saved.")
        when (val r=m.optString("reason")) {
            "Manual","" -> {}
            // The older wording, still in saved moments.
            "Interrupted","Screen closed" -> add("Saved on its own when you left the screen.")
            else -> add("Recording ended: $r")
        }
    }
    return Playback(when(mode) {
        "Signals","Moment" -> "Sensor snapshot"
        "Audio" -> if (audio.isFile) "Audio + sensors" else "Sensors only"
        else -> "$mode + sensors"
    },analysis,warnings)
}

@Composable
private fun Review(dir: File, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<Playback?>(null) }
    var details by remember { mutableStateOf(false) }

    val movie = File(dir,"capture.mp4")
    val sound = File(dir,"capture.m4a")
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

    Column(Modifier.fillMaxSize().background(ink).verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Action("‹  Library",!busy) { back() }
        Text(data?.title ?: "Blueprint",color=Color.White,fontSize=24.sp)
        Text(date(dir),color=mint)
        if (data==null && note.isEmpty()) Text("Analyzing on this phone…",color=haze)
        data?.let { d ->
            val a=d.analysis
            Text("What happened",color=Color.White,fontWeight=FontWeight.Bold,fontSize=20.sp)
            Text("%.0f seconds  ·  %,d readings from %d sensors".format(a.span/1e9,a.counts.values.sum(),a.counts.size),color=mint)
            d.warnings.forEach { Text(it,color=Color(0xFFFFCB99)) }
            val insights=remember(d) { a.highlights() }
            if (insights.isEmpty()) Text("Too few readings to say what happened.",color=haze)
            insights.take(4).forEach { Row { Text("•  ",color=mint); Text(it,color=Color.White,lineHeight=20.sp) } }
            if (insights.size>4) {
                var more by remember { mutableStateOf(false) }
                TextButton(onClick={ more=!more }) { Text(if(more) "Show less" else "More findings",color=mint) }
                if(more) insights.drop(4).forEach { Row { Text("•  ",color=mint); Text(it,color=haze,lineHeight=20.sp) } }
            }
        }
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
        data?.let { d ->
            ExploreTake(d.analysis,sound,movie)
            TextButton(onClick={details=!details}) { Text(if(details) "Hide the sensor list" else "Which sensors were read",color=mint) }
            if(details) d.analysis.counts.entries.sortedByDescending { it.value }.forEach { (key,count) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(d.analysis.friendly(key),color=Color.White,modifier=Modifier.weight(1f))
                    Text("$count  ·  %.0f/s".format(count/(d.analysis.span/1e9).coerceAtLeast(0.1)),color=haze)
                }
            }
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
            confirm=false; busy=true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { dir.deleteRecursively() }.getOrDefault(false) }
                busy=false
                if (ok) back() else note="Could not delete capture"
            }
        }) { Text("Delete") } },dismissButton={ TextButton(onClick={ confirm=false }) { Text("Cancel") } })
}

private fun explain(name:String) = when(name) {
    "Movement" -> "Acceleration after the phone estimates and removes gravity. A peak can come from handling the phone."
    "Acceleration with gravity" -> "This includes gravity. A reading around 9.81 m/s² is normal at rest."
    "Recorded sound" -> "Average recording level in 50 ms windows. Closer to zero means louder. This cannot measure room loudness."
    "Mic peak" -> "Largest microphone samples between updates. These are uncalibrated and can differ from sustained loudness."
    "Bluetooth" -> "Less negative means a stronger signal. Each sample may come from a different device."
    "Light" -> "Light at the phone sensor. Shadows, tilt and screen placement can affect it."
    "Pressure" -> "Small pressure changes are magnified here. They cannot establish an elevation change on their own."
    "Rotation" -> "How quickly the phone turned, regardless of direction."
    "Magnetic field" -> "Combined strength on three axes. A nearby object can affect the reading."
    "Proximity" -> "Some phones report only a near or far value."
    "Humidity" -> "Relative humidity near the phone."
    "Air temperature" -> "Temperature at the ambient sensor."
    "Hinge" -> "Fold angle reported by the device."
    else -> "Linked device reading. Network timing is approximate."
}

@Composable
private fun ExploreTake(a: BlueprintAnalysis,sound: File,movie: File) {
    val owner=LocalLifecycleOwner.current
    val video=movie.isFile
    val media=video || sound.isFile
    val zero=if(video) a.newestVideoStart ?: a.origin else a.origin
    var player by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf("") }
    var length by remember { mutableLongStateOf(0L) }
    var cursor by remember { mutableFloatStateOf(if(media) a.fraction(zero) else 0f) }
    val time=a.time(cursor)
    fun prepared(p:android.media.MediaPlayer) {
        player=p
        length=p.duration.toLong()*1_000_000L
        p.setOnCompletionListener { playing=false; cursor=a.fraction(zero+length) }
    }
    fun pause() {
        if (playing) runCatching { player?.pause() }
        playing=false
    }
    fun jump(f:Float) {
        pause()
        cursor=f.coerceIn(0f,1f)
        val ms=(a.time(cursor)-zero).coerceIn(0L,length)/1_000_000L
        player?.seekTo(ms,android.media.MediaPlayer.SEEK_CLOSEST)
    }
    if (video) AndroidView(factory={ context -> VideoView(context).apply {
        view=this
        setOnPreparedListener { prepared(it); it.seekTo(1) }
        setOnErrorListener { _,_,_ -> playing=false; player=null; issue="Video unavailable"; true }
        setVideoPath(movie.path)
    } },modifier=Modifier.fillMaxWidth().height(230.dp))
    DisposableEffect(owner,a) {
        val observer=LifecycleEventObserver { _,ev -> if (ev==Lifecycle.Event.ON_PAUSE) pause() }
        owner.lifecycle.addObserver(observer)
        val audio=if(!video && sound.isFile) android.media.MediaPlayer() else null
        if (audio!=null) runCatching {
            audio.setOnPreparedListener { prepared(it) }
            audio.setOnErrorListener { _,_,_ -> playing=false; player=null; issue="Audio unavailable"; true }
            audio.setDataSource(sound.path)
            audio.prepareAsync()
        }.onFailure { issue="Audio unavailable" }
        onDispose { owner.lifecycle.removeObserver(observer); playing=false; audio?.release(); view?.stopPlayback(); player=null }
    }
    LaunchedEffect(playing) {
        while(playing) {
            val p=player ?: break
            val ms=runCatching { p.currentPosition }.getOrNull() ?: break
            cursor=a.fraction(zero+ms*1_000_000L)
            delay(65)
        }
    }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if (media) Action(if(playing) "Pause" else "Play",player!=null,true) {
            if(playing) pause() else player?.let { p ->
                if (time<zero || time>=zero+length-10_000_000 || cursor>=.99999f) jump(a.fraction(zero))
                runCatching { p.start(); playing=true }.onFailure { issue="Playback unavailable" }
            }
        }
        Text("%+.2f s from tap".format(a.seconds(time)),color=mint)
    }
    if (issue.isNotBlank()) Text(issue,color=haze)
    if (media && length>0L) {
        Text("Media %.2f s · readings %.2f s · alignment is approximate".format(length/1e9,a.span/1e9),color=haze,fontSize=13.sp)
        if (time<zero-1_000_000L || time>zero+length+1_000_000L)
            Text("Only sensor readings here. Play starts from the beginning of the media.",color=Color(0xffffc89b))
    }
    Slider(value=cursor,onValueChange={ pause(); cursor=it },onValueChangeFinished={ jump(cursor) })
    val names=remember(a) {
        (listOf("Movement","Recorded sound","Light","Bluetooth","Acceleration with gravity")+a.tracks.keys)
            .distinct().filter { it in a.tracks }
    }
    if (names.isEmpty()) return
    var chosen by remember(a) { mutableStateOf(names.first()) }
    val track=a.tracks.getValue(chosen)
    Text("Explore a reading",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp)
    var menu by remember { mutableStateOf(false) }
    Box {
        Action("$chosen  ▾") { menu=true }
        DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
            names.forEach { key -> DropdownMenuItem(text={Text(key)},onClick={chosen=key; menu=false}) }
        }
    }
    val current=track.bins[track.index(cursor)]
    val fmt=if(chosen=="Pressure") "%.3f" else "%.2f"
    val meaning = if (!current.isFinite()) null else when (chosen) {
        "Light" -> BlueprintSense.light(current).label
        "Movement" -> BlueprintSense.motion(current).label
        "Magnetic field" -> BlueprintSense.magnetic(current).label
        "Pressure" -> BlueprintSense.pressure(current).label
        "Bluetooth" -> BlueprintSense.signalPlace(current.toInt())
        else -> null
    }
    Text(if(current.isFinite()) fmt.format(current)+" "+track.unit+(meaning?.let { "  ·  $it" } ?: "") else "No reading at this moment",color=mint,fontSize=18.sp)
    Canvas(Modifier.fillMaxWidth().height(100.dp).clip(curve).background(panel)
        .pointerInput(track,player,length) { detectTapGestures { jump(it.x/size.width.coerceAtLeast(1)) } }) {
        val step=size.width/track.bins.size
        track.bins.forEachIndexed { i,x ->
            if (x.isFinite()) {
                val y=.1f+.84f*(x-track.min)/(track.max-track.min).coerceAtLeast(.0001f)
                drawLine(mint,Offset(i*step,size.height),Offset(i*step,size.height*(1-y)),step.coerceAtLeast(1f))
            }
        }
        drawLine(Color.White,Offset(size.width*cursor,0f),Offset(size.width*cursor,size.height),2.dp.toPx())
    }
    Text("Range ${fmt.format(track.min)} to ${fmt.format(track.max)} ${track.unit}. Tap a bar to seek. Each bar shows the highest reading in its interval.",color=haze,fontSize=13.sp)
    Text(explain(chosen),color=Color.White)
    Text("Jump to an event",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp)
    val events=listOf(chosen,"Movement",if ("Recorded sound" in names) "Recorded sound" else "Mic peak").distinct()
    events.forEach { key ->
        a.tracks[key]?.let { t ->
            TextButton(onClick={chosen=key; jump(a.fraction(t.peak))}) {
                Text("$key peak  ·  %+.2f s  ›".format(a.seconds(t.peak)),color=mint)
            }
        }
    }
}
