package app.ultimate.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.ultimate.drive.DashStart
import app.ultimate.drive.DriveDetector
import app.ultimate.drive.DriveSignal
import app.ultimate.drive.DriveText
import app.ultimate.drive.WhenDriving

/**
 * "You're driving" on the home screen. While home is showing, it notices a drive from your car's Bluetooth, or from GPS speed
 * when Ultimate already has location (it never asks for it here). Then, as Drive mode's "When you start driving" says: it opens
 * Drive mode by itself (with the dash cam, if you chose that), or offers it in a big card; "Do nothing" shows nothing.
 */
@SuppressLint("MissingPermission")
@Composable
fun DrivingCard(onOpenDrive: (source: String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val detector = remember { DriveDetector() }
    var driving by remember { mutableStateOf(false) }
    var mps by remember { mutableStateOf<Float?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    val car by DriveSignal.car.collectAsState()

    LaunchedEffect(car) { detector.onCar(car != null); driving = detector.state.driving }
    // A drive that ended (or a new one) can be offered again.
    LaunchedEffect(driving) { if (!driving) { dismissed = false; opened = false } }

    DisposableEffect(owner) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val l = LocationListener { loc -> if (loc.hasSpeed()) { mps = loc.speed; detector.onSpeed(System.currentTimeMillis(), loc.speed); driving = detector.state.driving } }
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    // A car already connected (before Ultimate started, or before an update) is noticed too.
                    if (DriveSignal.whenDriving(context) != WhenDriving.Nothing) DriveSignal.checkConnected(context)
                    val located = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (located && DriveSignal.whenDriving(context) != WhenDriving.Nothing) runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000L, 0f, l, Looper.getMainLooper()) }
                }
                Lifecycle.Event.ON_PAUSE -> { resumed = false; runCatching { lm.removeUpdates(l) } }
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); runCatching { lm.removeUpdates(l) } }
    }

    var interrupted by remember { mutableStateOf<Long?>(null) }
    var live by remember { mutableStateOf(false) }
    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        while (true) {
            live = DriveSignal.dashLive
            val missed = DriveSignal.dashInterrupted(context)
            if (missed != null && interrupted == null) {
                dismissed = false
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DriveSignal.inspectExit(context,missed) }
            }
            interrupted = missed
            kotlinx.coroutines.delay(1500)
        }
    }
    val whenDriving = remember(driving, resumed) { DriveSignal.whenDriving(context) }
    val dash = remember(driving, resumed) { DriveSignal.dashStart(context) }
    val mph = remember(resumed) { DriveSignal.mph(context) }
    LaunchedEffect(driving, resumed, whenDriving) {
        if (driving && resumed && whenDriving == WhenDriving.Open && !opened && DriveSignal.dashInterrupted(context) == null) { opened = true; onOpenDrive(if (dash == DashStart.Auto) "car+cam" else "car") }
    }

    val recover = interrupted != null && !live && dash != DashStart.Off
    val show = resumed && !dismissed && whenDriving != WhenDriving.Nothing &&
        (recover || (driving && whenDriving == WhenDriving.Ask))
    AnimatedVisibility(show, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xF0101820)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF39D0C3)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DirectionsCar, null, tint = Color(0xFF05070A))
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(when { recover -> "Recording interrupted"; live -> "Dash cam active"; else -> "You're driving" }, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                        Text(if (recover) "Check saved clips for gaps" else if (live) "Return to your active drive" else car?.let { c -> "Connected to ${c.name ?: "your car"}" } ?: mps?.let { "${DriveText.speed(it, mph)} ${DriveText.unit(mph)}" } ?: "",
                            color = Color(0xFFA9B3C1), fontSize = 15.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CardButton(if (live) "Back to Drive" else "Drive mode", Color(0xFF39D0C3), Color(0xFF05070A), Modifier.weight(1.2f)) { opened = true; dismissed = true; onOpenDrive("car") }
                    if (!live && dash != DashStart.Off) CardButton(if (recover) "Resume" else "+ dash cam", Color(0xFFFF4757), Color.White, Modifier.weight(1f)) { opened = true; dismissed = true; onOpenDrive("car+cam") }
                }
                Text("Not now", color = Color(0xFFA9B3C1), fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { if (recover) DriveSignal.forgetInterrupted(context); dismissed = true }.padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun CardButton(t: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(60.dp).clip(RoundedCornerShape(20.dp)).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(t, color = fg, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

