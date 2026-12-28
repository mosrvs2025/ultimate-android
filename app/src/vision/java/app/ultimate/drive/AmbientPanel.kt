package app.ultimate.drive

import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Switch
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

@Composable
internal fun AmbientPanel(recording: Boolean = false) {
    val context = LocalContext.current
    val live by AmbientLog.state
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var radio by remember { mutableStateOf(false) }
    var gps by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var count by remember { mutableIntStateOf(4) }
    val current = AmbientLog.file(context)
    var selected by androidx.compose.runtime.saveable.rememberSaveable(live.active) { mutableStateOf<java.io.File?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val archives = remember(revision,expanded) {
        if (expanded) SessionFiles.list(context.noBackupFilesDir) else emptyList()
    }
    val source = selected ?: current
    val saved = !live.active && source.exists()
    var review by remember(source,saved,revision) { mutableStateOf<SessionReview?>(null) }
    var failed by remember(source,saved,revision) { mutableStateOf(false) }
    val state = review?.state ?: if (selected == null) live else AmbientState()
    val stamp = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT) }
    LaunchedEffect(expanded,saved,source,revision) {
        if (expanded && saved && review == null) {
            val result = withContext(Dispatchers.IO) {
                runCatching { AmbientLog.review(source) { ensureActive() } }
            }
            ensureActive()
            result.onSuccess { review=it }.onFailure { failed=true }
        }
    }
    val accent = Color(0xFF71F6D3)
    val soft = Color(0xFFC2D6E9)
    // The service reports every five seconds; the clock on screen counts every one.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.active,state.seconds) { tick=0L; while (state.active && tick<5) { delay(1000); tick++ } }
    val seconds = state.seconds+tick
    fun start() {
        if (gps && context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            message = "Allow precise location or switch off GPS."
            return
        }
        message = ""
        runCatching {
            context.startForegroundService(Intent(context,AmbientService::class.java).putExtra("gps",gps).putExtra("radio",gps && radio))
        }.onFailure { message = "Could not start. Reopen Blueprint and retry." }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                message = withContext(Dispatchers.IO) {
                    runCatching {
                        checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { AmbientLog.export(source,it) }
                        "Exported · keep this copy private."
                    }.getOrDefault("Export failed. Check the destination and retry.")
                }
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF10373D),Color(0xFF17223E))),
        RoundedCornerShape(20.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded },verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (state.active) "●  RUNNING   %d:%02d".format(seconds/60,seconds%60)
                    else "LONG SESSION",color=accent,fontSize=12.sp,fontWeight=FontWeight.Bold)
                Text(when {
                    state.active -> state.status
                    saved -> if (selected==null) "Your last session" else "Saved session"
                    else -> "Record in the background"
                },fontSize=19.sp,color=Color.White,fontWeight=FontWeight.Bold)
            }
            Text(if (expanded) "Close  ↑" else "Open  ↓",color=accent)
        }
        if (state.active || state.seconds > 0) {
            Text(listOfNotNull(
                if (state.stops==0) null else "Stopped ${state.stops} ${if (state.stops==1) "time" else "times"}",
                if (state.repeats==0) null else "${state.repeats} at a place you'd stopped before",
                state.gps.ifBlank { null }).ifEmpty { listOf(if (state.active) "Listening" else "No stops noticed") }.joinToString("  ·  "),color=soft,fontSize=13.sp)
        }
        if (state.active) {
            Button(onClick={ context.stopService(Intent(context,AmbientService::class.java)) },
                modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color.Black)) {
                Text("Stop & save")
            }
        }
        if (expanded) {
            if (!live.active && archives.isNotEmpty()) {
                Text("History · ${archives.size} kept on this phone",color=accent,fontSize=13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(enabled=!busy,onClick={selected=null; message=""; count=4}) {
                        Text(if (current.exists()) "Latest" else "New session",color=if (selected==null) accent else soft)
                    }
                    archives.forEach { item ->
                        OutlinedButton(enabled=!busy,onClick={selected=item; message=""; count=4}) {
                            Text(stamp.format(java.util.Date(item.lastModified())),color=if (selected==item) accent else soft)
                        }
                    }
                }
            }
            if (saved && selected==null) {
                Button(enabled=!busy && !recording,onClick={
                    if (SessionFiles.keep(current)!=null) {
                        RadioView.clear()
                        AmbientLog.state.value=AmbientState()
                        revision++
                        count=4
                        message="Kept in History. Ready for another session."
                    } else message="Couldn’t move this session. The original is still here."
                }) { Text("Keep & prepare next session") }
            }
            if (!saved && !state.active) {
                Text("Leave it running with the screen off. Afterwards you see when you walked, ran or stayed still, and what was around you. The times are estimates.",color=soft)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Notice where I stop",Modifier.weight(1f),color=Color.White)
                    Switch(checked=gps,onCheckedChange={ gps=it; if (!it) radio=false })
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Map the Bluetooth and Wi-Fi around me",Modifier.weight(1f),color=Color.White)
                    Switch(checked=radio,onCheckedChange={ radio=it; if (it) gps=true })
                }
                if (radio) Text("Uses GPS. Keeps rough areas, times and signal strength, never names or addresses. Some devices change their identity as they go, so one can be counted twice.",color=soft,fontSize=13.sp)
                Text("Up to 12 hours. Uses extra battery. No microphone or camera. Encrypted on this phone." +
                    if (gps) " Saves speeds and stop coordinates." else "",color=soft,fontSize=13.sp)
                if (recording) Text("Stop the recording above first, so there is one at a time.",color=soft,fontSize=13.sp)
                Button(enabled=!recording,onClick={
                    val wanted = mutableListOf<String>()
                    if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
                    if (gps) wanted.addAll(listOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION))
                    if (radio && Build.VERSION.SDK_INT >= 31) wanted.add(Manifest.permission.BLUETOOTH_SCAN)
                    if (wanted.isEmpty()) start() else permissions.launch(wanted.toTypedArray())
                },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color.Black)) {
                    Text("Start session")
                }
            }
            if (state.active) {
                Text("Something worth remembering? Mark it. Never while driving.",color=soft,fontSize=13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("Moment","Walk","Run","Pocket","Rest","Parked").forEach { tag ->
                        OutlinedButton(onClick={
                            runCatching { context.startService(Intent(context,AmbientService::class.java)
                                .setAction("mark").putExtra("tag",tag)) }
                                .onSuccess { message="Marked · $tag" }.onFailure { message="Mark unavailable" }
                        }) { Text(tag,color=accent) }
                    }
                }
            }
            if (saved && review==null) Text(if (failed) "Couldn’t open this recording." else "Reading encrypted session…",color=soft)
            review?.let { r ->
                if (r.incomplete) Text("Some readings couldn’t be opened. Totals may be incomplete.",color=Color(0xFFFFB4A8))
                if (r.firstMs>0) Text("Started ${stamp.format(java.util.Date(r.firstMs))} · %d:%02d recorded".format(r.state.seconds/60,r.state.seconds%60),color=accent)
                if (r.activities.isNotBlank()) Text("Estimated time · ${r.activities}",color=soft,fontSize=13.sp)
            }
            if (state.active || review!=null) {
                key(source,state.active) {
                    if (state.active) SignalMap(RadioView.rows.value,RadioView.status.value)
                    else SignalMap(review?.signals.orEmpty(),"")
                }
                if (state.history.isEmpty()) Text(if (state.active) "What changes will be listed here." else "Nothing changed during this session.",color=soft)
                state.history.take(count).forEach { Text(it,color=Color.White,fontSize=14.sp) }
                if (state.history.size > count) TextButton(onClick={count+=6}) { Text("Show more",color=accent) }
            }
            if (selected==null && !live.active && live.status !in listOf("Ready","Session ended")) Text(live.status,color=soft)
            if (saved) {
                Text("Sharing makes a copy anyone you give it to can read, places included. Kept sessions stay encrypted until you delete them.",color=soft,fontSize=13.sp)
                Button(onClick={export.launch("Blueprint-${System.currentTimeMillis()}.jsonl")},enabled=!busy && !recording) { Text("Save a copy") }
                TextButton(onClick={deleting=true},enabled=!busy) { Text("Delete session",color=Color(0xFFFFB4A8)) }
            }
            if (message.isNotBlank()) Text(message,color=soft)
        }
    }
    if (deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("Delete this session?")},
        text={Text("Remove the recording ending ${stamp.format(java.util.Date(source.lastModified()))}? Exported copies remain.")},
        confirmButton={ TextButton(onClick={
            deleting=false
            if (!live.active && source.delete()) {
                if (selected==null) {
                    RadioView.clear()
                    AmbientLog.state.value=AmbientState()
                }
                selected=null
                revision++
                message=""
                count=4
            } else message="Couldn’t delete the session."
        }) { Text("Delete") } },
        dismissButton={ TextButton(onClick={deleting=false}) { Text("Keep") } })
}
