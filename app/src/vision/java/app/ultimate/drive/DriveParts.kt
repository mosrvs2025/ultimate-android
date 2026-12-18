package app.ultimate.drive

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import android.provider.Telephony
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay

private val PartCard = Color(0xFF141A22)
private val PartDim = Color(0xFFA9B3C1)
private val PartAccent = Color(0xFF39D0C3)

/** What the dash cam sees right now (a few frames a second), with road watch's boxes on top. */
@Composable
internal fun LiveView(road: RoadState, mph: Boolean) {
    val frame by DashCam.frame.collectAsState()
    val f = frame ?: return
    val ar = f.width.toFloat() / f.height
    val shape = if (ar >= 1f) Modifier.fillMaxWidth().aspectRatio(ar) else Modifier.height(280.dp).aspectRatio(ar)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(shape.clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
            Image(f.asImageBitmap(), "What the dash cam sees", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            val v = road.view?.takeIf { System.currentTimeMillis() - it.atMs < 1_500 }
            if (v != null) Canvas(Modifier.fillMaxSize()) {
                v.seen.forEach { s ->
                    val lead = v.lead?.box == s
                    val c = if (!lead) Color.White.copy(alpha = 0.6f) else when {
                        (v.lead?.gapS ?: 9f) < 1f -> Color(0xFFFF5252)
                        (v.lead?.gapS ?: 9f) < 2f -> Color(0xFFFFC400)
                        else -> Color(0xFF00E676)
                    }
                    drawRect(c, Offset(s.left * size.width, s.top * size.height), Size(s.width * size.width, (s.bottom - s.top) * size.height), style = Stroke(if (lead) 3.dp.toPx() else 1.dp.toPx()))
                }
            }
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
            runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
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
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { runCatching { context.startActivity(a.intent) } }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
    Row(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(24.dp)).background(PartCard).clickable { runCatching { context.startActivity(app.intent) } }.padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Image(app.icon.asImageBitmap(), null, Modifier.size(44.dp))
        Text("Open ${app.label}", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(start = 14.dp))
    }
}
