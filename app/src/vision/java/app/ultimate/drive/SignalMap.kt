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
import java.text.SimpleDateFormat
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
    val clock = remember { SimpleDateFormat("HH:mm:ss",Locale.getDefault()) }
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
    val list = remember(visible,cell) { val selected = cell; visible.filter { selected==null || selected in it.cells }.sortedByDescending { it.last } }
    Text("Signal map  ·  ${signals.size} labels",color=Color.White,fontSize=18.sp)
    if (status.isNotBlank()) Text(status,color=soft,fontSize=12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for (name in listOf("All","BLE","Wi-Fi")) {
            val n = signals.count { name=="All" || it.label.startsWith(name) }
            Text("$name  $n",color=if (name=="Wi-Fi") violet else mint,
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
        Text("Tap a dot to filter · approximate phone locations, rounded to 0.001°. Larger dots mean more labels.",color=soft,fontSize=12.sp)
    } else Text("No matching GPS fixes yet. Signals without a fresh fix stay in the list.",color=soft)
    if (focus!=null || cell!=null) TextButton(onClick={focus=null;cell=null}) {
        Text("${focus.orEmpty()} ${cell ?: ""}  ·  Clear selection",color=mint)
    }
    list.take(limit).forEach { s ->
        Column(Modifier.fillMaxWidth().clickable { focus=if (focus==s.label) null else s.label; cell=null }.padding(vertical=5.dp)) {
            Text("${s.label}  ·  ${s.kind}  ·  ${s.peak} dBm peak",color=if (s.label.startsWith("BLE")) mint else violet)
            Text("${clock.format(Date(s.first))} – ${clock.format(Date(s.last))}   ·   ${s.samples} samples   ·   ${s.cells.size} areas",color=soft,fontSize=12.sp)
            if (focus==s.label) Text(s.cells.joinToString("  /  ").ifBlank { "Unmapped" },color=Color.White,fontSize=12.sp)
        }
    }
    if (list.size>limit) TextButton(onClick={limit+=10}) { Text("More signals",color=mint) }
}
