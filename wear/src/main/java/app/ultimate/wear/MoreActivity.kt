package app.ultimate.wear

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip

/** What this watch shares with the phone. Each is off until you turn it on, and needs Android's own permission. */
internal enum class Share(val key: String, val label: String, val says: String) {
    Heart("share_heart", "Heart rate", "Every 5 minutes"), Walking("share_walking", "Walking", "When you start and stop"), Near("beacon", "How close you are", "So the phone can feel it");
    val permission get() = when (this) {
        Heart -> if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else android.Manifest.permission.BODY_SENSORS
        Walking -> android.Manifest.permission.ACTIVITY_RECOGNITION
        Near -> if (Build.VERSION.SDK_INT >= 31) android.Manifest.permission.BLUETOOTH_ADVERTISE else null }
    fun allowed(c: Context) = permission?.let { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ?: true
    fun on(c: Context) = Wrist.prefs(c).getBoolean(key, false)
    companion object {
        /** Sharing runs in small background services, so it keeps going with the app closed and the screen off. Run at every opening and change. */
        fun follow(c: Context) {
            if (listOf(Heart, Walking).any { it.on(c) && it.allowed(c) }) { HeartService.stop(c); HeartService.start(c) } else HeartService.stop(c)
            if (Near.on(c)) BeaconService.start(c) else BeaconService.stop(c)
        }
    }
}

class MoreActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { WatchPage(0.8f) { MorePage() } } }
}

@Composable
private fun MorePage() {
    val c = LocalContext.current; var shared by remember { mutableStateOf(Share.entries.filter { it.on(c) }.toSet()) }; var right by remember { mutableStateOf(Wrist.prefs(c).getBoolean("right_wrist", false)) }; val taught by Wrist.taught.collectAsState()
    fun set(s: Share, on: Boolean) { Wrist.prefs(c).edit().putBoolean(s.key, on).apply(); shared = if (on) shared + s else shared - s; Share.follow(c) }
    var asking by remember { mutableStateOf<Share?>(null) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> asking?.let { set(it, ok) }; asking = null }
    val version = remember { runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() ?: "?" }
    MoreList(shared, right, remember(taught) { Wrist.calibrated(c) }, version, if (FaceActivity.here) remember { FaceActivity.state(c).short } else null, { s, on -> if (on && !s.allowed(c)) { asking = s; ask.launch(s.permission!!) } else set(s, on) },
        { right = it; Wrist.prefs(c).edit().putBoolean("right_wrist", it).apply(); Wrist.taught.value++ }, { c.startActivity(Intent(c, it)) })
}

private fun ScalingLazyListScope.head(text: String, says: String? = null) = item { androidx.compose.foundation.layout.Column(Modifier.padding(top = 10.dp, bottom = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Teal); if (says != null) Text(says, fontSize = 12.sp, color = Color(0xFFB8C4E0), textAlign = TextAlign.Center) } }

@Composable
internal fun MoreList(shared: Set<Share>, right: Boolean, calibrated: Boolean, version: String, face: String?, onShare: (Share, Boolean) -> Unit, onRight: (Boolean) -> Unit, onOpen: (Class<*>) -> Unit) {
    ScalingLazyColumn(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        head("Share with your phone", "Only your own phone gets it")
        Share.entries.forEach { s -> item { val on = s in shared; ToggleChip(on, { onShare(s, it) }, label = { Text(s.label) }, secondaryLabel = { Text(if (on) s.says else "Off") }, toggleControl = { Switch(on) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle()) } }
        head("Your wrist")
        item { ToggleChip(right, onRight, label = { Text("On my right wrist") }, toggleControl = { Switch(right) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle()) }
        item { Text(if (calibrated) "Flicks are tuned to your wrist." else "Flicks can be tuned to your wrist: on your phone, Watch, then Calibrate.", Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, textAlign = TextAlign.Center, color = Color(0xFFB8C4E0)) }
        head("More")
        item { Chip(onClick = { onOpen(BatteryActivity::class.java) }, label = { Text("Battery") }, secondaryLabel = { Text("What runs in the background") }, colors = glassChip(), modifier = Modifier.fillMaxWidth()) }
        if (face != null) item { Chip(onClick = { onOpen(FaceActivity::class.java) }, label = { Text("Alfie watch face") }, secondaryLabel = { Text(face) }, icon = { AlfieEyes(Modifier.size(30.dp)) }, colors = glassChip(), modifier = Modifier.fillMaxWidth()) }
        item { Chip(onClick = { onOpen(SceneActivity::class.java) }, label = { Text("Blueprint") }, secondaryLabel = { Text("Share wrist motion") }, colors = glassChip(), modifier = Modifier.fillMaxWidth()) }
        item { Text("Ultimate+ $version. Updates come from your phone.", Modifier.padding(12.dp, 6.dp), fontSize = 12.sp, textAlign = TextAlign.Center, color = Color(0xFF8E9BBB)) }
    }
}
