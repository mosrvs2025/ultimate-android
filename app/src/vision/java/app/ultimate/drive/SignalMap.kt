package app.ultimate.drive

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.util.*
import kotlin.math.*

@Composable
internal fun SignalMap(saved: Boolean) {
    val context = LocalContext.current
    val signals by RadioView.rows
    val status by RadioView.status
    var filter by remember { mutableStateOf("All") }
    var cell by remember { mutableStateOf<Cell?>(null) }
    var focus by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableIntStateOf(6) }
    val clock = LocalContext.current.let { c -> remember { android.text.format.DateFormat.getTimeFormat(c) } }
    LaunchedEffect(saved) {
        if (saved && signals.isEmpty() && status.isEmpty()) {
            val result = withContext(Dispatchers.IO) { runCatching { AmbientLog.restore(context) } }
            ensureActive()
            result.onSuccess { RadioView.rows.value = it }
                .onFailure { RadioView.status.value = "Unable to read saved signals" }
        }
    }
    if (signals.isEmpty() && status.isEmpty()) return
    val mint = Color(0xFF71F6D3)
    val violet = Color(0xFFC4A6FF)
    val soft = Color(0xFFC2D6E9)
    val visible = remember(signals,filter) { signals.filter { filter=="All" || it.label.startsWith(filter) } }
    val points = remember(visible,focus) {
        visible.filter { focus==null || it.label==focus }.flatMap { s ->
            s.cells.map { it to s.label.startsWith("BLE") }
        }.groupBy({it.first},{it.second})
    }
    val list = remember(visible,cell) { val selected = cell; visible.filter { selected==null || selected in it.cells }.sortedByDescending { it.peak } }
    Text(SignalWords.headline(signals),color=Color.White,fontSize=18.sp)
    Text(SignalWords.meaning(signals),color=soft,fontSize=14.sp)
    if (status.isNotBlank() && status !in listOf("Session complete","BLE scanning")) Text(SignalWords.status(status),color=soft,fontSize=12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for (name in listOf("All","BLE","Wi-Fi")) {
            val n = signals.count { name=="All" || it.label.startsWith(name) }
            Text("${if (name=="BLE") "Bluetooth" else name}  $n",color=if (name=="Wi-Fi") violet else mint,
                modifier=Modifier.background(if (filter==name) Color(0xFF30475D) else Color.Transparent,
                    RoundedCornerShape(14.dp)).clickable { filter=name; cell=null; focus=null; limit=6 }.padding(10.dp))
        }
    }
    if (points.isNotEmpty()) {
        val minX = points.keys.minOf { it.lon }
        val maxX = points.keys.maxOf { it.lon }
        val minY = points.keys.minOf { it.lat }
        val maxY = points.keys.maxOf { it.lat }
        val ratio = cos(Math.toRadians((maxY+minY)/2000.0)).toFloat().coerceAtLeast(.01f)
        fun pos(c: Cell,w: Float,h: Float): Offset {
            val scale = .82f*min(w/max(1f,(maxX-minX)*ratio),h/max(1f,(maxY-minY).toFloat()))
            return Offset(w/2+(c.lon-(maxX+minX)/2f)*ratio*scale,h/2-(c.lat-(maxY+minY)/2f)*scale)
        }
        Box {
            Canvas(Modifier.fillMaxWidth().height(198.dp).background(Color(0xFF091724),RoundedCornerShape(16.dp))
                .pointerInput(points) {
                    detectTapGestures { tap ->
                        val hit = points.keys.minByOrNull { (pos(it,size.width.toFloat(),size.height.toFloat())-tap).getDistance() }
                        cell = hit?.takeIf { (pos(it,size.width.toFloat(),size.height.toFloat())-tap).getDistance() < 24.dp.toPx() }
                        limit=6
                    }
                }) {
                for (i in 1..7) {
                    val x=size.width*i/8
                    val y=size.height*i/8
                    drawLine(Color(0x192FB4DC),Offset(x,0f),Offset(x,size.height))
                    drawLine(Color(0x192FB4DC),Offset(0f,y),Offset(size.width,y))
                }
                points.forEach { (c,kinds) ->
                    val p=pos(c,size.width,size.height)
                    val radius=(4f+sqrt(kinds.size.toFloat()).coerceAtMost(9f)).dp.toPx()
                    val tint=if (true in kinds) mint else violet
                    drawCircle(tint.copy(alpha=.14f),radius*1.7f,p)
                    drawCircle(tint,radius,p)
                    if (true in kinds && false in kinds) drawCircle(violet,radius*.6f,p)
                    if (cell==c) drawCircle(Color.White,radius+4.dp.toPx(),p,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
            Text("↑ N",color=soft,modifier=Modifier.padding(10.dp),fontSize=11.sp)
        }
        Text("Each dot is where you were, to about 100 m. A bigger dot heard more. Tap one to see what.",color=soft,fontSize=12.sp)
    } else Text("The map appears once GPS finds you.",color=soft)
    if (focus!=null || cell!=null) TextButton(onClick={focus=null;cell=null}) {
        Text("${focus.orEmpty()} ${cell ?: ""}  ·  Clear selection",color=mint)
    }
    list.take(limit).forEach { s ->
        Column(Modifier.fillMaxWidth().clickable { focus=if (focus==s.label) null else s.label; cell=null }.padding(vertical=5.dp)) {
            Text("${SignalWords.name(s)}  ·  ${SignalWords.near(s.peak)}",color=if (s.label.startsWith("BLE")) mint else violet)
            Text(listOfNotNull(if (clock.format(Date(s.first))==clock.format(Date(s.last))) "Heard at ${clock.format(Date(s.first))}" else "${clock.format(Date(s.first))} to ${clock.format(Date(s.last))}",
                if (s.cells.size>1) "in ${s.cells.size} places" else null).joinToString("  ·  "),color=soft,fontSize=12.sp)
            if (focus==s.label) Text("Strongest signal ${s.peak} dBm, heard ${s.samples} ${if (s.samples==1) "time" else "times"}. "+s.cells.joinToString("  /  ").ifBlank { "Place not known." },color=Color.White,fontSize=12.sp)
        }
    }
    if (list.size>limit) TextButton(onClick={limit+=10}) { Text("Show more",color=mint) }
}

/** What the radio heard, in words. Strength only hints at distance: walls and pockets weaken it, so nothing here claims metres. */
internal object SignalWords {
    fun headline(all: List<Signal>): String {
        val b=all.count { it.label.startsWith("BLE") }; val w=all.size-b
        fun n(c: Int,one: String,many: String) = "$c ${if (c==1) one else many}"
        return listOfNotNull(if (b>0) n(b,"Bluetooth device","Bluetooth devices") else null,if (w>0) n(w,"Wi-Fi network","Wi-Fi networks") else null)
            .joinToString(" and ").ifEmpty { "Nothing heard yet" }.let { if (all.isEmpty()) it else "$it around you" }
    }
    fun meaning(all: List<Signal>): String {
        if (all.isEmpty()) return "Phones, watches, earbuds, trackers, TVs and cars all send these."
        val close=all.count { it.peak>=-60 }; val along=all.count { it.label.startsWith("BLE") && it.cells.size>=3 }
        return listOfNotNull(when (close) { 0 -> "None was right beside you."; 1 -> "One was right beside you."; else -> "$close were right beside you." },
            when (along) { 0 -> null; 1 -> "One came along with you to 3 or more places. It may be yours, or in the car."; else -> "$along came along with you to 3 or more places. They may be yours, or in the car." }).joinToString(" ")
    }
    fun near(dbm: Int) = when { dbm>=-60 -> "right beside you"; dbm>=-75 -> "close by"; dbm>=-88 -> "across the room or further"; else -> "faint, far away" }
    fun name(s: Signal) = if (s.label.startsWith("BLE")) "Bluetooth device ${s.label.substringAfterLast(' ')}" else "Wi-Fi network ${s.label.substringAfterLast(' ')} (${s.kind})"
    fun status(s: String) = s.replace("BLE scanning","Listening for Bluetooth").replace("BLE may pause","Bluetooth may pause while the screen is off").replace("BLE","Bluetooth")
        .replace("No recent Wi-Fi","no fresh Wi-Fi list from Android yet").replace("4096 label limit","too many to keep, the newest are left out")
}
