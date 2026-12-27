package app.ultimate.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import kotlinx.coroutines.delay

/**
 * Ultimate+ on the watch: wrist gestures and big buttons that control the phone, over Bluetooth or, when the phone is
 * further away, Wi-Fi. Gestures start off on every visit and only listen while this screen is on.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val link = PhoneLink(this)
        // Say which version is here, so the phone can offer an update.
        link.send(WatchUpdateService.hello(this))
        setContent { WatchPage { WatchScreen(link) } }
    }

    override fun onResume() {
        super.onResume()
        // An update that waits for a tap comes first; it used to be easy to miss.
        if (UpdateNews.needsYou(UpdateNews.now.value)) { startActivity(android.content.Intent(this, UpdateActivity::class.java)); return }
        if (UpdateNews.now.value == null) Thread { if (WatchUpdateService.waiting(applicationContext) != null) runOnUiThread { if (!isFinishing) startActivity(android.content.Intent(this, UpdateActivity::class.java)) } }.start()
    }
}

@Composable
private fun WatchScreen(link: PhoneLink) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("watch", Context.MODE_PRIVATE) }
    var gestures by remember { mutableStateOf(false) }
    var rightWrist by remember { mutableStateOf(prefs.getBoolean("right_wrist", false)) }
    var phone by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var sent by remember { mutableStateOf<Boolean?>(null) }
    val detector = remember { WristGestures().apply { prefs.getString("calibration", null)?.let { configure(it) } } }
    detector.rightWrist = rightWrist
    // Heart rate goes to the phone only while this is on and the app is open.
    var shareHeart by remember { mutableStateOf(prefs.getBoolean("share_heart", false)) }
    val heartPermission = if (android.os.Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else android.Manifest.permission.BODY_SENSORS
    val askHeart = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        shareHeart = ok; prefs.edit().putBoolean("share_heart", ok).apply()
    }
    // Sharing runs in a small background service, so it keeps going with the app closed and the screen off.
    // Walking: the watch's step counter tells the phone when you start and stop walking or running.
    var shareWalking by remember { mutableStateOf(prefs.getBoolean("share_walking", false)) }
    val askSteps = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        shareWalking = ok; prefs.edit().putBoolean("share_walking", ok).apply()
    }
    fun toggleWalking(on: Boolean) {
        if (!on) { shareWalking = false; prefs.edit().putBoolean("share_walking", false).apply(); return }
        if (context.checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION) == android.content.pm.PackageManager.PERMISSION_GRANTED) { shareWalking = true; prefs.edit().putBoolean("share_walking", true).apply() }
        else askSteps.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
    }
    LaunchedEffect(shareHeart, shareWalking) {
        val heartOk = shareHeart && context.checkSelfPermission(heartPermission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val walkOk = shareWalking && context.checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (heartOk || walkOk) { HeartService.stop(context); HeartService.start(context) } else HeartService.stop(context)
    }
    val phoneRec by StepActivity.phoneRecording.collectAsState()
    fun toggleHeart(on: Boolean) {
        if (!on) { shareHeart = false; prefs.edit().putBoolean("share_heart", false).apply(); return }
        if (context.checkSelfPermission(heartPermission) == android.content.pm.PackageManager.PERMISSION_GRANTED) { shareHeart = true; prefs.edit().putBoolean("share_heart", true).apply() }
        else askHeart.launch(heartPermission)
    }
    // Proximity beacon: lets the phone feel how close the watch is (Spatial in Ultimate+).
    var beacon by remember { mutableStateOf(prefs.getBoolean("beacon", false)) }
    val askBeacon = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        beacon = ok; prefs.edit().putBoolean("beacon", ok).apply()
    }
    LaunchedEffect(beacon) { if (beacon) BeaconService.start(context) else BeaconService.stop(context) }
    fun toggleBeacon(on: Boolean) {
        if (!on) { beacon = false; prefs.edit().putBoolean("beacon", false).apply(); return }
        if (android.os.Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_ADVERTISE) == android.content.pm.PackageManager.PERMISSION_GRANTED) { beacon = true; prefs.edit().putBoolean("beacon", true).apply() }
        else askBeacon.launch(android.Manifest.permission.BLUETOOTH_ADVERTISE)
    }
    // Waving at the helper: a small service, so it works with this closed.
    var waves by remember { mutableStateOf(WaveService.on(context)) }
    val waved by WaveService.seen.collectAsState(); var tried by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { if (waves) WaveService.start(context) }
    var wand by remember { mutableStateOf(WandService.on(context)) }
    val spell by WandService.state.collectAsState()
    LaunchedEffect(Unit) { if (wand) WandService.start(context); if (TapsService.on(context)) TapsService.start(context) }
    var calibrated by remember { mutableStateOf(prefs.getString("calibration", null) != null) }
    // The phone asks for the live sensor stream while its Watch screen shows it, and renews the ask every few seconds.
    var streamUntil by remember { mutableStateOf(0L) }
    var streaming by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { streaming = System.currentTimeMillis() < streamUntil; delay(1_000) } }
    DisposableEffect(Unit) {
        val stop = link.listen { text ->
            when {
                text == "stream:on" -> { streamUntil = System.currentTimeMillis() + 8_000; streaming = true }
                text == "stream:off" -> { streamUntil = 0; streaming = false }
                text.startsWith("config:") -> if (detector.configure(text)) {
                    prefs.edit().putString("calibration", text).apply(); calibrated = true
                    last = "Calibrated by your phone" to System.currentTimeMillis(); buzz(context)
                }
                text == "calibration:reset" -> { prefs.edit().remove("calibration").apply(); detector.directions = null; detector.flickRate = 4.5f; detector.twistAxis = 'y'; calibrated = false }
            }
        }
        onDispose { stop() }
    }

    fun send(message: String, label: String) {
        last = label to System.currentTimeMillis()
        buzz(context)
        link.send(message) { ok -> sent = ok }
    }

    // Which phone is in reach, checked every few seconds so the screen says when the link drops.
    LaunchedEffect(Unit) { while (true) { link.phoneName { phone = it }; delay(5_000) } }

    // The sensors listen only while gestures are on or the phone is watching them, and this screen is showing.
    DisposableEffect(gestures, streaming) {
        val frames = StringBuilder(); var batchStart = 0L; var frameCount = 0
        val acc = FloatArray(3)
        val sm = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(e: SensorEvent) {
                val now = System.currentTimeMillis()
                if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) { acc[0] = e.values[0]; acc[1] = e.values[1]; acc[2] = e.values[2] }
                // The live stream: one frame per gyroscope reading with the latest acceleration, sent in batches of ~50 ms.
                if (streaming && e.sensor.type == Sensor.TYPE_GYROSCOPE) {
                    if (frameCount == 0) batchStart = now
                    if (frameCount > 0) frames.append('|')
                    frames.append(now - batchStart).append(',')
                        .append("%.2f,%.2f,%.2f,%.2f,%.2f,%.2f".format(java.util.Locale.ROOT, e.values[0], e.values[1], e.values[2], acc[0], acc[1], acc[2]))
                    frameCount++
                    if (now - batchStart >= 50) { link.stream("sensors:$frames"); frames.setLength(0); frameCount = 0 }
                }
                if (!gestures) return
                val g = when (e.sensor.type) {
                    Sensor.TYPE_GYROSCOPE -> detector.gyro(e.values[0], e.values[1], e.values[2], now)
                    Sensor.TYPE_LINEAR_ACCELERATION -> detector.accel(e.values[0], e.values[1], e.values[2], now)
                    else -> null
                } ?: return
                send("gesture:$g", WristGestures.LABELS[g] ?: g)
            }
        }
        if (gestures || streaming) {
            sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    // One screen, scrolled with the bezel or a finger: everything in reach without swiping between pages.
    val list = rememberScalingLazyListState()
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?" }
    // The phone answers our hello with the newer version, if it has one.
    val mine = remember { runCatching { @Suppress("DEPRECATION") context.packageManager.getPackageInfo(context.packageName, 0).let { if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() } }.getOrDefault(0L) }
    var newer by remember { mutableStateOf(UpdateNews.offer(context, mine)) }
    LaunchedEffect(Unit) { while (newer == null) { delay(2_000); newer = UpdateNews.offer(context, mine) } }
    Scaffold(timeText = { TimeText() }) {
        ScalingLazyColumn(Modifier.fillMaxWidth(), state = list, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { val me by Alfie.me.collectAsState(); androidx.compose.foundation.layout.Box(Modifier.size(64.dp).clickable(onClickLabel = "Play with ${me.name}") { context.startActivity(android.content.Intent(context, AlfieActivity::class.java)) }, Alignment.Center) { AlfieEyes(Modifier.size(56.dp)) } }
            item {
                Text(phone?.let { "Linked to $it" } ?: "Looking for your phone…", style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center,
                    color = if (phone != null) MaterialTheme.colors.secondary else MaterialTheme.colors.onSurfaceVariant)
            }
            item {
                val now = System.currentTimeMillis()
                val shown = last?.takeIf { now - it.second < 2_500 }
                Text(shown?.first ?: if (gestures) "Flick, twist or shake" else "Ultimate+", fontSize = if (shown != null) 22.sp else 18.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 4.dp),
                    color = if (shown != null) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface)
            }
            newer?.let { name -> item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, UpdateActivity::class.java).putExtra(UpdateActivity.ASK, true)) },
                    label = { Text("Update") }, secondaryLabel = { Text("Ultimate+ $name is ready") }, colors = androidx.wear.compose.material.ChipDefaults.primaryChipColors(backgroundColor = androidx.compose.ui.graphics.Color(0xFF3DDCD0), contentColor = androidx.compose.ui.graphics.Color(0xFF06201D)), modifier = Modifier.fillMaxWidth())
            } }
            if (streaming) item { Text("Showing live sensors on your phone", style = MaterialTheme.typography.caption3, color = MaterialTheme.colors.secondary, textAlign = TextAlign.Center) }
            if (sent == false) item { Text("The phone didn't answer. Is Ultimate+ installed there?", style = MaterialTheme.typography.caption3, textAlign = TextAlign.Center) }
            item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, KeepActivity::class.java)) },
                    label = { Text("Save this moment") }, secondaryLabel = { Text("Time, place, song, heart") },
                    colors = litChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, GlanceActivity::class.java)) },
                    label = { Text("Who needs me") }, secondaryLabel = { Text("Feel how many matter") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            if (FaceActivity.here) item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, FaceActivity::class.java)) },
                    label = { Text("Alfie watch face") }, secondaryLabel = { Text(FaceActivity.state(context).short) },
                    icon = { AlfieEyes(Modifier.size(30.dp)) },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, SceneActivity::class.java)) },
                    label = { Text("Blueprint") }, secondaryLabel = { Text("Share wrist motion") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                ToggleChip(waves, { on -> waves = on; tried = System.currentTimeMillis(); WaveService.set(context, on) }, label = { Text("Wave at Alfie") },
                    secondaryLabel = { Text(if (!waves) "He waves back on your phone" else if (tried > 0 && waved < tried) "Try it: wave now" else if (waved > 0 && waved >= tried) "He saw you!" else "On while your phone is") },
                    toggleControl = { androidx.wear.compose.material.Switch(waves) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
            }
            item {
                ToggleChip(wand, { on -> wand = on; WandService.set(context, on) }, label = { Text("Magic wand") },
                    secondaryLabel = { Text(if (!wand) "Cast spells at your phone" else spell?.text ?: "Twist there, back, there: it wakes", maxLines = 2) },
                    toggleControl = { androidx.wear.compose.material.Switch(wand) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
            }
            item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, TapsActivity::class.java)) },
                    label = { Text("Finger taps") }, secondaryLabel = { Text("Tap two times, your phone does it") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                // Your other phones and devices: ring, flashlight, start a camera.
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, DevicesActivity::class.java)) },
                    label = { Text("My devices") }, secondaryLabel = { Text("Ring, light, start a camera") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                // Your cameras, live, from the phone (also its own icon in the app list).
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, CamsActivity::class.java)) },
                    label = { Text("Cameras") }, secondaryLabel = { Text("See your cameras live") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, WaveActivity::class.java)) },
                    label = { Text("Air pointer") }, secondaryLabel = { Text("Point your arm, move the cursor") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                // The water trackpad: the phone's liquid cursor follows your finger here.
                androidx.wear.compose.material.Chip(onClick = { context.startActivity(android.content.Intent(context, PadActivity::class.java)) },
                    label = { Text("Trackpad") }, secondaryLabel = { Text("Move a cursor on your phone") },
                    colors = glassChip(), modifier = Modifier.fillMaxWidth())
            }
            item {
                ToggleChip(gestures, { gestures = it }, label = { Text("Wrist gestures") },
                    secondaryLabel = { Text(if (gestures) "On while this is open" else "Off") },
                    toggleControl = { androidx.wear.compose.material.Switch(gestures) }, modifier = Modifier.fillMaxWidth(),
                    colors = glassToggle())
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Round("⏮") { send("button:previous", "Previous") }
                    Round("⏯", primary = true) { send("button:playpause", "Play / pause") }
                    Round("⏭") { send("button:next", "Next") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Round("−") { send("button:volume_down", "Volume down") }
                    Round("🔦") { send("button:torch", "Flashlight") }
                    Round("+") { send("button:volume_up", "Volume up") }
                }
            }
            phoneRec?.let { rec ->
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Phone is recording", style = MaterialTheme.typography.caption2, color = androidx.compose.ui.graphics.Color(0xFF3DDCD0))
                        Text(if (rec.metres >= 1000) "%.2f km".format(rec.metres / 1000) else "%.0f m".format(rec.metres), style = MaterialTheme.typography.display3)
                        Text("%d:%02d".format(rec.seconds / 60, rec.seconds % 60), style = MaterialTheme.typography.caption1)
                    }
                }
            }
            item {
                ToggleChip(shareWalking, ::toggleWalking, label = { Text("Share walking") }, secondaryLabel = { Text(if (shareWalking) "Phone knows when you walk" else "Off") },
                    toggleControl = { androidx.wear.compose.material.Switch(shareWalking) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
            }
            item {
                ToggleChip(shareHeart, ::toggleHeart, label = { Text("Share heart rate") }, secondaryLabel = { Text(if (shareHeart) "With the phone, every 5 min" else "Off") },
                    toggleControl = { androidx.wear.compose.material.Switch(shareHeart) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
            }
            item {
                ToggleChip(beacon, ::toggleBeacon, label = { Text("Proximity beacon") }, secondaryLabel = { Text(if (beacon) "Phone can feel how close" else "Off") },
                    toggleControl = { androidx.wear.compose.material.Switch(beacon) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
            }
            item {
                ToggleChip(rightWrist, { rightWrist = it; prefs.edit().putBoolean("right_wrist", it).apply() }, label = { Text("Worn on the right wrist") },
                    toggleControl = { androidx.wear.compose.material.Switch(rightWrist) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
            }
            item {
                Text((if (calibrated) "Calibrated to your wrist. " else "Not calibrated yet: on the phone, Ultimate+ → Watch → Calibrate. ") +
                    "Ultimate+ $version; updates come from the phone.",
                    style = MaterialTheme.typography.caption3, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun Round(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Button(onClick, Modifier.size(ButtonDefaults.DefaultButtonSize), colors = if (primary) ButtonDefaults.primaryButtonColors() else ButtonDefaults.secondaryButtonColors()) {
        Text(label, fontSize = 20.sp)
    }
}

private fun buzz(c: Context) = runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(40, 180)) }
