package app.ultimate.drive

import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Switch
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlin.math.*

private val aqua = Color(0xff71f6d3)
private val lilac = Color(0xffbbaaff)
private val quiet = Color(0xff9aaebe)
private data class Reading(val frame: SceneFrame, val received: Long, val trip: Long)

@Composable
internal fun ScenePanel(transport: SceneTransport, feed: BlueprintFeed, resumed: Boolean, busy: Boolean, recording: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf<String?>(null) }
    var peers by remember { mutableStateOf(listOf<ScenePeer>()) }
    val selected = remember { mutableStateListOf<ScenePeer>() }
    val slots = remember { mutableMapOf<String,Int>() }
    val readings = remember { mutableStateMapOf<String,Reading>() }
    var share by remember { mutableStateOf<ScenePeer?>(null) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var lending by remember { mutableStateOf(false) }
    var spectrum by remember { mutableStateOf(false) }
    val enabled = resumed && (spectrum || expanded || selected.isNotEmpty() || share != null)
    DisposableEffect(resumed) {
        if (!resumed) { spectrum=false; selected.clear(); readings.clear(); share=null; peers=emptyList() }
        onDispose { SceneLink.offer=null }
    }
    LaunchedEffect(enabled) {
        while (enabled) {
            peers = runCatching { transport.peers() }.getOrDefault(emptyList())
            lending = transport.lending()
            if (!lending || peers.none { it.id == share?.id }) share=null
            delay(2500)
        }
    }
    LaunchedEffect(enabled,feed,share) {
        try {
            while (enabled) {
                now = SystemClock.elapsedRealtime()
                SceneLink.offer = share?.let { it.id to feed.scene(now) }
                delay(200)
            }
        } finally { SceneLink.offer=null }
    }
    val wristPeer=selected.firstOrNull { it.watch }
    val wrist=remember(wristPeer?.id,feed) { WristSession() }
    LaunchedEffect(expanded) { if (!expanded) wrist.stop() }
    selected.forEachIndexed { index,peer ->
        key(peer.id) {
            LaunchedEffect(enabled,feed,index,peer,wrist) {
                while (enabled && isActive) {
                    val start = SystemClock.elapsedRealtime()
                    val packet = runCatching { transport.pull(peer) }.getOrDefault(emptyMap())
                    ensureActive()
                    val end = SystemClock.elapsedRealtime()
                    if (peer.id==wristPeer?.id) {
                        wrist.packet(packet["Wrist"],end,end-start,feed.scene(end)) { slot ->
                            feed.mark("wrist_gesture_${slot+1}")
                            runCatching { transport.buzz(peer) }
                        }
                    }
                    SceneFrame.read(packet,start,end)?.let { frame ->
                        readings[peer.id] = Reading(frame,end,end-start)
                        feed.linked(slots.getOrPut(peer.id) { slots.size+1 },peer.watch,frame,end-start)
                    }
                    delay(500)
                }
            }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val trackers = remember(spectrum,feed) { mutableMapOf<String,Spectrum>() }
    var results by remember(spectrum,feed) { mutableStateOf<Map<String,SpectrumReport>>(emptyMap()) }
    LaunchedEffect(spectrum,resumed,feed) {
        if (!spectrum || !resumed) return@LaunchedEffect
        try {
            while (isActive) {
                val strength = withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        val wifi = context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
                        wifi?.connectionInfo?.rssi
                    }.getOrNull()
                }
                ensureActive()
                feed.spectrumWifi(strength)
                val time = SystemClock.elapsedRealtime()
                val packet = mutableMapOf("" to feed.scene(time))
                selected.forEach { peer -> readings[peer.id]?.let { packet[peer.id]=it.frame } }
                trackers.keys.retainAll(packet.keys)
                results = packet.mapValues { (id,frame) ->
                    trackers.getOrPut(id) { Spectrum() }.apply { add(frame,time) }.report(time)
                }
                delay(1000)
            }
        } finally { feed.spectrumWifi(null) }
    }
    val live = selected.filter { now-(readings[it.id]?.received ?: -10000L) < 2400 }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xff101e30))) {
        Row(Modifier.fillMaxWidth().clickable { expanded=!expanded }.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Use another device's sensors",color=Color.White)
                if (!expanded) Text("See your watch or other phone here, live",color=quiet,fontSize=13.sp)
            }
            Text(when {
                share!=null -> "Sharing"
                selected.isEmpty() -> if(expanded) "Close  ↑" else "Open  ↓"
                else -> (if (live.isEmpty()) "Waiting" else "${live.size} live") + if(expanded) "  ↑" else "  ↓"
            },color=aqua,fontSize=14.sp)
        }
        if (share!=null) TextButton(onClick={ SceneLink.offer=null; share=null }) {
            Text("Stop sharing with ${share?.name.orEmpty().take(20)}",color=Color(0xffffb68e))
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(horizontal=14.dp,vertical=6.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Spectrum",color=aqua,fontSize=18.sp,modifier=Modifier.weight(1f))
                    Switch(checked=spectrum,onCheckedChange={ spectrum=it })
                }
                Text("Enable on each phone for connected Wi-Fi strength. Shared only with your chosen receiver and included in Blueprint captures. No network names.",color=quiet,fontSize=12.sp)
                if (wristPeer!=null) WristControls(wrist,now)
                if (spectrum) SpectrumCard(selected,results)
                val nodes = (selected+peers).distinctBy { it.id }.take(5)
                Orbit(nodes,live,recording,focus) { focus = if (focus==it) null else it }
                val activeNode = nodes.firstOrNull { it.id==focus }
                if (activeNode!=null) {
                    Text(activeNode.name,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,color=if(activeNode.watch) lilac else aqua)
                    Text(if (activeNode in live) readings[activeNode.id]?.frame?.values.orEmpty().joinToString("   ") {
                        "${it.key} %.2f %s".format(it.value,SceneFrame.units[it.key])
                    } else if (selected.any { it.id==activeNode.id }) "Nothing from it yet" else "Not connected",color=Color.White,modifier=Modifier.padding(bottom=10.dp))
                }
                Text("Readings from it show up here and are saved with your recordings.",fontSize=13.sp,color=quiet)
                if (nodes.isEmpty()) Text("Looking for paired phones and a nearby watch…",color=aqua,modifier=Modifier.padding(vertical=10.dp))
                nodes.forEachIndexed { i,p ->
                    val linked = selected.any { it.id==p.id }
                    val sample = readings[p.id]
                    val active = live.any { it.id==p.id }
                    val tint = if(p.watch) lilac else aqua
                    Column(Modifier.padding(top=10.dp).fillMaxWidth()) {
                        Text("${i+1}   ${p.name}",maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,color=if(active)tint else Color.White)
                        Text(when {
                            active && sample!=null -> sample.frame.values.joinToString(" · ") { "%.1f %s".format(it.value,SceneFrame.units[it.key]) }
                            linked && sample!=null -> "Lost it for a moment. Trying again."
                            linked -> SceneSteps.of(p.watch,lending)
                            else -> if (p.watch) "Shares wrist motion and rotation" else "Shares motion, rotation, light, pressure, magnetic field and optional Wi-Fi strength"
                        },color=quiet,fontSize=13.sp)
                        Row {
                            TextButton(enabled=!busy && (linked || selected.size<5),onClick={
                                if (linked) { selected.removeAll { it.id==p.id }; readings.remove(p.id) }
                                else { selected.add(p); focus=p.id }
                            }) { Text(if(linked) "Disconnect" else "Connect",color=tint) }
                            if (!p.watch && lending && share==null) TextButton(onClick={ share=p }) { Text("Send mine to it",color=aqua) }
                        }
                    }
                }
                Text("No sound, pictures or places are shared. It stops when you leave this screen.",color=quiet,fontSize=12.sp)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Orbit(nodes: List<ScenePeer>,live: List<ScenePeer>,recording: Boolean,focus: String?,select: (String)->Unit) {
    val phase by rememberInfiniteTransition(label="mesh").animateFloat(0f,1f,
        infiniteRepeatable(tween(2600,easing=LinearEasing)),label="links")
    BoxWithConstraints(Modifier.fillMaxWidth().height(202.dp), contentAlignment=Alignment.Center) {
    val radius = minOf(maxWidth.value/3.8f, maxHeight.value*.36f).dp
    Canvas(Modifier.fillMaxSize()) {
        val c = center
        val r = radius.toPx()
        val pulse = .5f+.5f*sin(phase*6.28318f)
        val core = if(recording) Color(0xffff987e) else aqua
        drawCircle(Brush.radialGradient(listOf(core.copy(alpha=.32f),Color.Transparent),c,r),r,c)
        for (i in 1..3) drawCircle(quiet.copy(alpha=.18f),r*i/3,c,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        nodes.forEachIndexed { i,p ->
            val angle = 2*PI*i/nodes.size-PI/2
            val pos = c+Offset(cos(angle).toFloat()*r*1.65f,sin(angle).toFloat()*r)
            val active = p in live
            val tint = if(!active)quiet else if(p.watch)lilac else aqua
            drawLine(tint.copy(alpha=.35f),pos,c,1.dp.toPx())
            if(active) {
                drawCircle(tint,3.dp.toPx(),pos+(c-pos)*((phase*2+i*.27f)%1))
                drawCircle(tint.copy(alpha=.17f),(13+4*pulse).dp.toPx(),pos)
            }
            drawCircle(tint,if (p.id==focus) 19.dp.toPx() else 16.dp.toPx(),pos)
            drawCircle(Color(0xff101e30),15.dp.toPx(),pos)
        }
        drawCircle(core.copy(alpha=.25f),(19+3*pulse).dp.toPx(),c)
    }
    Text(if (recording) "REC" else "Me",color=if(recording) Color(0xffff987e) else aqua,fontSize=12.sp)
    nodes.forEachIndexed { i,p ->
        val angle = 2*PI*i/nodes.size-PI/2
        Box(Modifier.offset(x=radius*(cos(angle).toFloat()*1.65f),y=radius*sin(angle).toFloat())
            .size(46.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(onClickLabel="Inspect ${p.name}") { select(p.id) },contentAlignment=Alignment.Center) {
            Text("${i+1}",color=if (p in live) Color.White else quiet,fontSize=13.sp)
        }
    }
    }
}

/** What to do on the other device. Its sensors only ever start from its own screen, so the last step is always there. */
internal object SceneSteps {
    fun of(watch: Boolean,lending: Boolean) =
        if (watch) "Now on the watch: open Ultimate, tap Blueprint, then tap this phone's name. Keep that screen open."
        else "Now on the other phone: open Blueprint, open this same panel and tap Send mine to it." + if (lending) "" else " If it isn't there, turn on lending in Octopus Mesh on that phone."
}
