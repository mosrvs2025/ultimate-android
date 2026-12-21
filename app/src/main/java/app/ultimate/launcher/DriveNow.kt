package app.ultimate.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.drive.DashStart
import app.ultimate.drive.DriveDetector
import app.ultimate.drive.DriveSignal
import app.ultimate.drive.WhenDriving
import app.ultimate.moments.DriveFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Notices a drive while the home screen shows: from your car's Bluetooth, or from GPS speed when Ultimate already has location (it
 * never asks for it here), and knows whether the dash cam is on or stopped without Stop. As Drive mode's "When you start driving"
 * says, it opens Drive mode by itself through [onOpenDrive] (once per drive), or leaves it to the driving moment; "Do nothing"
 * returns null.
 */
@SuppressLint("MissingPermission")
@Composable
internal fun rememberDrive(onOpenDrive: (source: String) -> Unit): DriveFacts? {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val detector = remember { DriveDetector() }
    var driving by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    val car by DriveSignal.car.collectAsState()

    LaunchedEffect(car) { detector.onCar(car != null); driving = detector.state.driving }
    // The next drive can open Drive mode again.
    LaunchedEffect(driving) { if (!driving) opened = false }

    DisposableEffect(owner) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val l = LocationListener { loc -> if (loc.hasSpeed()) { detector.onSpeed(System.currentTimeMillis(), loc.speed); driving = detector.state.driving } }
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    // A drive that ended while home was away isn't still going.
                    detector.expire(System.currentTimeMillis()); driving = detector.state.driving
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
    var live by remember { mutableStateOf(DriveSignal.dashLive) }
    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        while (true) {
            live = DriveSignal.dashLive
            val missed = DriveSignal.dashInterrupted(context)
            if (missed != null && interrupted == null) withContext(Dispatchers.IO) { DriveSignal.inspectExit(context, missed) }
            interrupted = missed
            delay(1_500)
        }
    }
    val whenDriving = remember(driving, resumed) { DriveSignal.whenDriving(context) }
    val dash = remember(driving, resumed) { DriveSignal.dashStart(context) }
    LaunchedEffect(driving, resumed, whenDriving) {
        if (driving && resumed && whenDriving == WhenDriving.Open && !opened && DriveSignal.dashInterrupted(context) == null) { opened = true; onOpenDrive(if (dash == DashStart.Auto) "car+cam" else "car") }
    }

    val active = driving || live
    var since by remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) { since = if (active) System.currentTimeMillis() else 0L }
    return remember(active, driving, live, interrupted, since, car, whenDriving, dash) {
        if (whenDriving == WhenDriving.Nothing || (active && since == 0L) || (!active && interrupted == null)) null
        else DriveFacts(since, driving, car?.let { it.name ?: "your car" }, live, interrupted, offerCam = dash != DashStart.Off)
    }
}
