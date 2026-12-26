package app.ultimate.drive

import app.ultimate.core.orSay
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import android.provider.Telephony
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay

private val PartCard = Color(0xFF141A22)
private val PartDim = Color(0xFFA9B3C1)
private val PartAccent = Color(0xFF39D0C3)

/** What the dash cam sees right now (a few frames a second), with road watch's boxes on top. */
@Composable
internal fun LiveView(road: RoadState, mph: Boolean, hoodLine: Float = RoadFilter.DEFAULT_HOOD_LINE) {
    val frame by DashCam.frame.collectAsState()
    val f = frame?.takeIf { !it.isRecycled } ?: return
    var full by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { tick = System.currentTimeMillis(); delay(250) } }
    val portrait = f.width < f.height
    val band = if (portrait && !full) DashHealth.band(f.width,f.height) else DashHealth.Band(0,f.height)
    val shape = if (portrait && full) Modifier.height(280.dp).aspectRatio(f.width.toFloat()/f.height)
        else Modifier.fillMaxWidth().aspectRatio(f.width.toFloat()/band.height)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(shape.clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
            val bitmap = f.asImageBitmap()
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Dash cam preview" }) {
                drawImage(bitmap,srcOffset=IntOffset(0,band.top),srcSize=IntSize(f.width,band.height),
                    dstSize=IntSize(size.width.roundToInt(),size.height.roundToInt()))
            }
            val v = road.view?.takeIf { road.available == true && DashHealth.fresh(tick,it.atMs) }
            // The band road watch ignores (your bonnet and dashboard), so you can see where it is and move it in settings.
            Canvas(Modifier.fillMaxSize()) {
                val y = band.y(hoodLine,f.height).coerceIn(0f,1f) * size.height
                drawRect(Color.Black.copy(alpha = 0.35f), Offset(0f, y), Size(size.width, size.height - y))
                drawLine(Color.White.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
            }
            if (v != null) Canvas(Modifier.fillMaxSize()) {
                (v.seen + road.hints).forEach { s ->
                    val lead = v.lead?.box == s
                    val c = if (s in road.hints) Color(0xFF80D8FF) else if (!lead) Color.White.copy(alpha = 0.6f) else when {
                        (v.lead?.gapS ?: 9f) < 1f -> Color(0xFFFF5252)
                        (v.lead?.gapS ?: 9f) < 2f -> Color(0xFFFFC400)
                        else -> Color(0xFF00E676)
                    }
                    drawRect(c, Offset(s.left * size.width, band.y(s.top,f.height) * size.height), Size(s.width * size.width, (s.bottom - s.top) * f.height / band.height * size.height), style = Stroke(if (lead) 3.dp.toPx() else 1.dp.toPx()))
                }
            }
            // Small on the picture, but a full finger's worth to tap.
            if (portrait) Box(Modifier.align(Alignment.TopEnd).size(48.dp).clickable { full = !full }, contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) "Road view" else "Full frame", tint = Color.White,
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = .45f)).padding(4.dp))
            }
            val sign = road.signs.sign?.takeIf { tick - road.signs.signAtMs in -1_000L..SignWatch.SHOW_MS }
            val told = if (road.slipped) "Phone moved · warnings paused" else sign?.text
            if (told != null) Text(told, color = if (road.slipped) Color.White else Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(RoundedCornerShape(12.dp)).background(if (road.slipped) Color.Black.copy(alpha = .7f) else Color(0xFFFFD54F)).padding(horizontal = 14.dp, vertical = 7.dp))
            v?.lead?.let { l ->
                Text(RoadText.distance(l.distanceM, mph), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
    }
}

/** The next turn from your navigation app, big. Without notification access, a button to allow it (only on your tap). */
@Composable
internal fun NextTurnCard(onOpenNav: () -> Unit) {
    val context = LocalContext.current
    val turn by DriveSignal.turn.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }
    val t = turn?.takeIf { now - it.atMs < 10 * 60_000L }
    if (t != null) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xFF0F5C4F)).clickable(onClick = onOpenNav).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            t.arrow?.let { Image(it.asImageBitmap(), null, Modifier.size(72.dp)) }
            Column(Modifier.weight(1f).padding(start = if (t.arrow != null) 14.dp else 0.dp)) {
                Text(t.big, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (t.text.isNotBlank()) Text(t.text, color = Color.White, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                t.sub?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1) }
            }
        }
    } else if (!NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(PartCard).clickable {
            runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
        }.padding(16.dp)) {
            Text("Show your next turn here: allow Ultimate to read notifications, and Google Maps or Waze turns appear big while you navigate.", color = PartDim, fontSize = 14.sp)
        }
    }
}

/** A car stereo connected that isn't marked as your car: offer to remember it, so driving is noticed straight away next time. */
@Composable
internal fun CarGuessCard(store: DriveStore, s: DriveSettings) {
    val car by DriveSignal.car.collectAsState()
    val c = car?.takeIf { !it.marked && it.address !in s.cars } ?: return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(PartCard).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Connected to ${c.name ?: "a car stereo"}. Is this your car?", color = Color.White, fontSize = 17.sp)
        Box(Modifier.clip(RoundedCornerShape(16.dp)).background(PartAccent).clickable {
            store.update { it.copy(cars = it.cars + (c.address to (c.name ?: "My car"))) }
            DriveSignal.car.value = c.copy(marked = true)
        }.padding(horizontal = 18.dp, vertical = 12.dp)) { Text("Yes, remember it", color = Color(0xFF05070A), fontSize = 16.sp, fontWeight = FontWeight.Medium) }
    }
}

/** Calls and chats you have installed (Phone, Messages, Discord, WhatsApp…), one tap each. */
@Composable
internal fun TalkRow() {
    val context = LocalContext.current
    val apps = remember { talkApps(context) }
    if (apps.isEmpty()) return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(PartCard).padding(vertical = 14.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        apps.take(5).forEach { a ->
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { runCatching { context.startActivity(a.intent) }.orSay(context) }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(a.icon.asImageBitmap(), a.label, Modifier.size(52.dp))
                Text(a.label, color = PartDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private class TalkApp(val label: String, val icon: Bitmap, val intent: Intent)

/** In this order: your dialer, your SMS app, then the chat apps people use in the car, whichever are installed. */
private val TALK = listOf("com.discord", "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.facebook.orca", "com.Slack", "com.microsoft.teams", "com.google.android.apps.tachyon")

private fun talkApps(context: Context): List<TalkApp> {
    val pm = context.packageManager
    val dialer = runCatching { pm.resolveActivity(Intent(Intent.ACTION_DIAL), 0)?.activityInfo?.packageName }.getOrNull()
    val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
    return (listOfNotNull(dialer, sms) + TALK).distinct().mapNotNull { pkg ->
        val launch = (if (pkg == dialer) Intent(Intent.ACTION_DIAL) else pm.getLaunchIntentForPackage(pkg)) ?: return@mapNotNull null
        runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            TalkApp(pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info).toBitmap(128, 128), launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.getOrNull()
    }
}

/** Opens the music app you use (learned from what plays, see [MusicApp]); nothing when there is nothing to go on yet. */
@Composable
internal fun MusicAppTile() {
    val context = LocalContext.current
    val app = remember {
        val pm = context.packageManager
        val installed = runCatching { pm.getInstalledApplications(0).map { it.packageName }.toSet() }.getOrDefault(emptySet())
        MusicApp.current(context, installed)?.let { pkg ->
            runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                TalkApp(pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info).toBitmap(128, 128), pm.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.getOrNull()
        }
    } ?: return
    Row(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(24.dp)).background(PartCard).clickable { runCatching { context.startActivity(app.intent) }.orSay(context) }.padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Image(app.icon.asImageBitmap(), null, Modifier.size(44.dp))
        Text("Open ${app.label}", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(start = 14.dp))
    }
}

/** What the "Your phones" strip shows for one of your other devices: the picture, a Watch button, or a Start its camera button. */
internal enum class PhoneTile { Live, Connecting, Watch, Start, Away }

internal fun phoneTile(d: app.ultimate.mesh.MeshDevices.Device): PhoneTile = when {
    !d.online -> PhoneTile.Away
    d.camOn && d.watching && d.live -> PhoneTile.Live
    d.camOn && d.watching -> PhoneTile.Connecting
    d.camOn -> PhoneTile.Watch
    else -> PhoneTile.Start
}

/**
 * Your other phones on Octopus Mesh (Ultimate+), for a rear or side camera while driving: each one's live picture, or one big button to
 * watch it or start its camera (it starts right away if you allowed this phone on it, otherwise that phone is asked). Hidden without the mesh.
 */
@Composable
internal fun LinkedInset(id: String, modifier: Modifier, onClose: () -> Unit) {
    val devices by app.ultimate.mesh.MeshDevices.devices.collectAsState()
    val running by app.ultimate.mesh.MeshDevices.running.collectAsState()
    val device = devices.firstOrNull { it.id == id }
    val view = app.ultimate.mesh.MeshDevices.liveView
    if (!running || device == null || phoneTile(device) != PhoneTile.Live || view == null) {
        LaunchedEffect(id) { onClose() }
        return
    }
    Box(modifier.fillMaxWidth(0.4f).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
        .background(Color.Black).border(1.dp, PartAccent, RoundedCornerShape(12.dp))) {
        view(id, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().clickable(onClickLabel = "Unpin second camera", onClick = onClose)) {
            Text("Live · ×", fontSize = 11.sp, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x99000000)).padding(3.dp))
        }
    }
}

@Composable
internal fun PhonesStrip(inset: String? = null, onPin: ((String) -> Unit)? = null) {
    if (!app.ultimate.mesh.MeshDevices.available) return
    val devices by app.ultimate.mesh.MeshDevices.devices.collectAsState()
    val running by app.ultimate.mesh.MeshDevices.running.collectAsState()
    val shown = app.ultimate.mesh.MeshDevices.forCard(devices, max = 3).filter { it.online }
    if (!running || shown.isEmpty()) {
        Text("Second camera · connect another phone in Octopus Mesh to see its live view.", color = PartDim, fontSize = 14.sp)
        return
    }
    val act = app.ultimate.mesh.MeshDevices.act
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(PartCard).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Second camera · preview only", color = PartAccent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        shown.forEach { d ->
            val tile = phoneTile(d)
            if (d.id == inset && tile == PhoneTile.Live && onPin != null) {
                Text("${d.name} · pinned to preview", color = PartAccent, fontSize = 15.sp)
                Text("Tap the inset to unpin. Only this phone’s camera is recorded here.", color = PartDim, fontSize = 13.sp)
            } else if (tile == PhoneTile.Live || tile == PhoneTile.Connecting) {
                if (tile == PhoneTile.Live && onPin != null) Text("Pin ${d.name} to dash preview",
                    color = PartAccent, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clickable { onPin(d.id) }.padding(vertical = 12.dp))
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
                    val view = app.ultimate.mesh.MeshDevices.liveView
                    if (tile == PhoneTile.Live && view != null) view(d.id, Modifier.fillMaxSize())
                    else Text("Connecting to ${d.name}…", color = PartDim, fontSize = 15.sp, modifier = Modifier.align(Alignment.Center))
                    Text(d.name, color = Color.White, fontSize = 13.sp, modifier = Modifier.align(Alignment.TopStart).background(Color(0x99000000), RoundedCornerShape(bottomEnd = 10.dp)).padding(8.dp, 4.dp))
                    Text("Hide", color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(bottomStart = 10.dp)).background(Color(0x99000000))
                        .clickable { act(d.id, app.ultimate.mesh.MeshDevices.Action.StopWatching) }.padding(12.dp, 8.dp))
                }
            } else Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C2430))
                .clickable { act(d.id, if (tile == PhoneTile.Watch) app.ultimate.mesh.MeshDevices.Action.Watch else app.ultimate.mesh.MeshDevices.Action.StartCamera) }
                .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(d.line, color = PartDim, fontSize = 13.sp, maxLines = 1)
                }
                Text(if (tile == PhoneTile.Watch) "Watch" else "Start its camera", color = PartAccent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}


/**
 * The dash cam as a small floating window over other apps (while it records and you leave Ultimate): the live picture,
 * how long it has recorded, and a red edge when the car ahead is less than a second away. Tap it to come back.
 */
@Composable
internal fun PopOutView(dash: DashState, road: RoadState) {
    val frame by DashCam.frame.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val close = road.view?.takeIf { road.available == true && DashHealth.fresh(now, it.atMs) }?.lead?.gapS?.let { it < 1f } == true
    Box(Modifier.fillMaxSize().background(Color.Black).semantics { contentDescription = "Dash cam, floating" }) {
        val f = frame?.takeIf { !it.isRecycled }
        if (f != null) Image(f.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(if (dash.recording) "Waiting for the picture…" else "Dash cam stopped", color = PartDim, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.Center))
        if (close) Box(Modifier.fillMaxSize().border(4.dp, Color(0xFFFF5252)))
        Row(Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (!dash.recording) PartDim else Color(0xFFFF4757).copy(alpha = if ((now / 500) % 2 == 0L) 1f else 0.35f)))
            Text(if (dash.recording) " REC ${DriveText.elapsed(now - dash.startedMs)}" else " Stopped", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
