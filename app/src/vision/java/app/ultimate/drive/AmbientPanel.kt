package app.ultimate.drive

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
internal fun AmbientPanel() {
    val context = LocalContext.current
    val state by AmbientLog.state
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var radio by remember { mutableStateOf(false) }
    var gps by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var count by remember { mutableIntStateOf(4) }
    val saved = !state.active && AmbientLog.file(context).exists()
    val accent = Color(0xFF71F6D3)
    val soft = Color(0xFFC2D6E9)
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
                        checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { AmbientLog.export(context,it) }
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
                Text(if (state.active) "●  LIVE   /   %d:%02d".format(state.seconds/60,state.seconds%60)
                    else "BLUEPRINT   /   AMBIENT",color=accent,fontSize=12.sp,fontWeight=FontWeight.Bold)
                Text(when {
                    state.active -> state.status
                    saved -> "Saved session"
                    else -> "Discover patterns"
                },fontSize=19.sp,color=Color.White,fontWeight=FontWeight.Bold)
            }
            Text(if (expanded) "Close  ↑" else "Open  ↓",color=accent)
        }
        if (state.active || state.seconds > 0) {
            Text("${state.stops} stops   ·   ${state.repeats} returns   ${state.gps}",color=soft,fontSize=13.sp)
        }
        if (state.active) {
            Button(onClick={ context.stopService(Intent(context,AmbientService::class.java)) },
                modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color.Black)) {
                Text("Stop & save")
            }
        }
        if (expanded) {
            if (!saved && !state.active) {
                Text("Spot walks, runs, covered-phone moments and long periods of stillness. Estimates only.",color=soft)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("GPS stop detection",Modifier.weight(1f),color=Color.White)
                    Switch(checked=gps,onCheckedChange={ gps=it; if (!it) radio=false })
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Signal map · BLE + Wi-Fi",Modifier.weight(1f),color=Color.White)
                    Switch(checked=radio,onCheckedChange={ radio=it; if (it) gps=true })
                }
                if (radio) Text("Turns on GPS. Logs approximate areas, times, strength and session labels. No names or addresses saved. Rotating IDs can inflate counts. Screen-off BLE and cached Wi-Fi may miss signals.",color=soft,fontSize=13.sp)
                Text("Runs with screen off for up to 12 h. Uses extra battery. Encrypted on this phone. No mic or camera." +
                    if (gps) " Saves speeds and stop coordinates." else "",color=soft,fontSize=13.sp)
                Button(onClick={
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
                Text("Mark what happened · only while safe",color=soft,fontSize=13.sp)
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
            if (state.active || saved) {
                SignalMap(saved)
                Text("Returns are stops within 25 m of an earlier stop. Traffic, parking and signs can look alike. Stillness doesn’t prove sleep.",color=soft,fontSize=13.sp)
                if (state.history.isEmpty()) Text(if (state.active) "Listening for changes…" else "Export to review the saved timeline.",color=soft)
                state.history.take(count).forEach { Text(it,color=Color.White,fontSize=14.sp) }
                if (state.history.size > count) TextButton(onClick={count+=6}) { Text("Show more",color=accent) }
            }
            if (!state.active && state.status != "Ready") Text(state.status,color=soft)
            if (saved) {
                Text("Export creates an unencrypted copy, including any stop locations and signal map. Delete this session before starting another.",color=soft,fontSize=13.sp)
                Button(onClick={export.launch("Blueprint-${System.currentTimeMillis()}.jsonl")},enabled=!busy) { Text("Export for analysis") }
                TextButton(onClick={deleting=true},enabled=!busy) { Text("Delete session",color=Color(0xFFFFB4A8)) }
            }
            if (message.isNotBlank()) Text(message,color=soft)
        }
    }
    if (deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("Delete this session?")},
        text={Text("This removes the local recording. Exported copies remain.")},
        confirmButton={ TextButton(onClick={
            deleting=false
            if (AmbientLog.file(context).delete()) {
                RadioView.clear()
                AmbientLog.state.value=AmbientState()
                message=""
                count=4
            } else message="Couldn’t delete the session."
        }) { Text("Delete") } },
        dismissButton={ TextButton(onClick={deleting=false}) { Text("Keep") } })
}
