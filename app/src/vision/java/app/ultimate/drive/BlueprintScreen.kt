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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
            Action("‹  Capture") { library = false }
            Text("Analyze a Blueprint",fontSize=28.sp,color=Color.White)
            Text("Private on this phone · exports include any recorded location and audio.",color=haze)
            if (items?.isEmpty() == true) Text("Your first capture will appear here.",color=mint)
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
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102E36),ink,ink)))
        .verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Action("‹  Back",!cam.busy) { exit() }
            Text("Blueprint",Modifier.weight(1f).padding(start=10.dp),color=Color.White,fontWeight=FontWeight.Bold,fontSize=21.sp)
            Action("Analyze",!cam.busy) { library() }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("Snapshot","Record","Video").forEach { label ->
                Box(Modifier.weight(1f).clip(curve).background(if (mode == label) mint else panel)
                    .clickable(enabled=!cam.busy) {
                        if (mode!=label) {
                            camera=false; audio=false; movie=label=="Video"; mode=label; notice=""
                            if (movie && dash.startedMs==0L) request("Camera",Manifest.permission.CAMERA)
                        }
                    }.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                    Text(label,color=if (mode==label) ink else Color.White,fontWeight=FontWeight.Bold,fontSize=14.sp)
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(curve).background(panel).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(when {
                cam.listening || cam.filming -> "● Recording  ${((now-cam.trigger)/1_000_000_000).coerceAtLeast(0)} s"
                mode=="Record" -> "Record your surroundings"
                mode=="Snapshot" -> "Keep the last few seconds"
                else -> "Film with sensor readings"
            },color=if(cam.listening || cam.filming) Color(0xffffab93) else Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold)
            Text(when(mode) {
                "Snapshot" -> "Up to ${((now-opened)/1_000_000_000).coerceIn(0L,10L)} s of recent readings. Add a photo or collect 10 more seconds. No audio."
                "Video" -> "Up to 60 seconds of video with readings. Microphone ${if(audio) "on" else "off"}."
                else -> "Microphone and sensors together. Keep this screen open. Leaving ends and saves the recording."
            },color=haze,fontSize=14.sp)
            if (camera) AndroidView(factory={ view },modifier=Modifier.fillMaxWidth().height(216.dp).clip(curve))
            if (mode=="Record") {
                Action(if(cam.listening) "Stop & save" else "Record audio + sensors",
                    cam.listening || (resumed && !cam.busy && dash.startedMs==0L),true) {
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
                    Action("Save recent readings",resumed && !cam.busy,true) { cam.begin(); cam.commit("Signals") }
                    TextButton(enabled=resumed && !cam.busy,onClick={
                        cam.begin()
                        scope.launch {
                            for (i in 10 downTo 1) { cam.status = "Collecting readings · $i s left"; delay(1000) }
                            cam.commit("Moment")
                        }
                    }) { Text("Include the next 10 seconds",color=mint) }
                }
                TextButton(enabled=!cam.busy && dash.startedMs==0L,onClick={ request("Camera",Manifest.permission.CAMERA) }) {
                    Text(if(movie) "Enable camera" else "Add a photo",color=mint)
                }
            }
            if (dash.startedMs>0L) Text("Stop the dash cam before using the microphone or camera.",color=haze)
            if (cam.busy || camera || cam.status.startsWith("Save failed") || cam.status.startsWith("Cannot record"))
                Text(cam.status,color=mint,fontSize=14.sp)
            if (notice.isNotBlank()) Text(notice,color=Color(0xFFFFCB99))
        }
        Text("After saving, see what changed. Analyze opens your library.",color=haze,fontSize=13.sp)
        SceneLink.transport?.let { transport ->
            ScenePanel(transport,feed,resumed,cam.busy,cam.listening || cam.filming)
        }
        Text("Optional sources",color=Color.White,fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.horizontalScroll(rememberScrollState())) {
            Action(if (!location) "GPS off" else if (feed.fixTime == null) "GPS · ${feed.gps}" else BlueprintClock.state(feed.fixTime,now),!cam.busy,location) {
                if (location) location=false else request("GPS",Manifest.permission.ACCESS_FINE_LOCATION)
            }
            Action("BLE · ${feed.radio}",!cam.busy,bluetooth) {
                if (bluetooth) bluetooth=false else request("BLE",blePermission)
            }
        }
        if (location) Action("Read Wi-Fi cache · ${feed.wifi}",!cam.busy) { feed.wifiSnapshot() }
        Text("Live preview · $count readings since opening",color=mint,fontSize=14.sp)
        Trace(graph)
        Text("Acceleration includes gravity. The phone can read about 9.81 m/s² even at rest.",color=haze,fontSize=13.sp)
        Text(listOfNotNull(feed.lux?.let { "${it.toInt()} lx" },feed.pressure?.let { "${it.toInt()} hPa" },
            feed.strength?.let { "Last Bluetooth $it dBm" }).joinToString("   ·   "),color=Color.White)
        Text("GPS enables an optional Wi-Fi cache reading. Results up to 30 seconds old retain their scan time. No network names or addresses.",color=haze,fontSize=13.sp)
        Text("Changing GPS or Bluetooth starts a new signal buffer. BLE samples signal strength only. Saved captures stay private until exported. Use while parked.",color=haze,fontSize=13.sp)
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
        if (m.optString("reason") !in listOf("Manual","")) add("Capture ended · ${m.optString("reason")}")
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
            Text("What changed",color=Color.White,fontWeight=FontWeight.Bold,fontSize=20.sp)
            Text("%.2f s  ·  %d timeline entries".format(a.span/1e9,a.counts.values.sum()),color=mint)
            d.warnings.forEach { Text(it,color=Color(0xFFFFCB99)) }
            val insights=remember(d) { a.highlights() }
            if (insights.isEmpty()) Text("Too few supported readings for a summary.",color=haze)
            insights.take(3).forEach { Text(it,color=Color.White) }
            if (insights.size>3) {
                var more by remember { mutableStateOf(false) }
                TextButton(onClick={ more=!more }) { Text(if(more) "Show less" else "More findings",color=mint) }
                if(more) insights.drop(3).forEach { Text(it,color=haze) }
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
            TextButton(onClick={details=!details}) { Text(if(details) "Hide advanced details" else "Advanced details",color=mint) }
            if(details) d.analysis.counts.forEach { (key,count) ->
                Text("${key.removePrefix("android.sensor.").replace('_',' ')}   ·   $count",color=haze)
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
    Text(if(current.isFinite()) fmt.format(current)+" "+track.unit else "No sample in this interval",color=mint,fontSize=18.sp)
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
