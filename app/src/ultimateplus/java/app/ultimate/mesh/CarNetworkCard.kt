package app.ultimate.mesh

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.ultimate.core.QrScanner
import app.ultimate.mesh.home.CarNet
import app.ultimate.send.QrCode

/** The permission Android needs to make a car network: Nearby devices on Android 13+, location before. */
internal fun carNetPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION

/**
 * No shared Wi-Fi (in the car, say)? One phone makes a car network and shows a QR; the other scans it here (or with its camera app)
 * and joins. Then the phones find each other and can stream cameras as on home Wi-Fi. Nothing starts until you tap.
 */
@Composable
fun CarNetworkCard(view: CarNetwork.State, onHost: () -> Unit, onJoin: (CarNet.Join) -> Unit, onStop: () -> Unit) {
    var scanning by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Car network", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        when (view) {
            is CarNetwork.State.Hosting -> {
                Text("This phone is making a Wi-Fi network for your phones only (no internet on it). On the other phone: Octopus Mesh → Car network → Join, and scan this. Its camera app can join it too.",
                    style = MaterialTheme.typography.bodySmall)
                Box(Modifier.size(220.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp)) { QrCode(CarNet.qr(view.join), Modifier.fillMaxSize()) }
                Text("${view.join.ssid} · ${view.join.pass}", Modifier.align(Alignment.CenterHorizontally), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Text("Show this only to your own phones. It stops when you tap Stop.", style = MaterialTheme.typography.labelSmall)
                OutlinedButton(onStop) { Text("Stop the car network") }
            }
            is CarNetwork.State.Joined -> {
                Text("Joined ${view.ssid}. Your phones on it show up under Your devices.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onStop) { Text("Leave the car network") }
            }
            CarNetwork.State.Starting -> Text("Making the network…", style = MaterialTheme.typography.bodySmall)
            is CarNetwork.State.Joining -> { Text("Joining ${view.ssid}… Android may ask you to confirm.", style = MaterialTheme.typography.bodySmall); OutlinedButton(onStop) { Text("Cancel") } }
            CarNetwork.State.Off, is CarNetwork.State.Failed -> {
                (view as? CarNetwork.State.Failed)?.let { Text(it.why, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Text("No shared Wi-Fi? Make a network on one phone and join it from the others. Mobile data keeps working.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onHost) { Text("Make one here") }
                    OutlinedButton({ scanning = true }) { Text("Join") }
                }
            }
        }
    }
    if (scanning) QrScanner("Scan the car network QR on your other phone", accept = { CarNet.decode(it) != null },
        wrongKind = "That isn't a Wi-Fi network code. On the other phone: Octopus Mesh → Car network → Make one here.",
        onResult = { t -> scanning = false; CarNet.decode(t)?.let(onJoin) }, onClose = { scanning = false })
}

/** The card wired to this phone's [CarNetwork], asking for the one permission it needs on the tap. */
@Composable
fun CarNetworkSection() {
    val context = LocalContext.current
    val car = remember { CarNetwork.get(context) }
    val st by car.state.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) car.host() }
    CarNetworkCard(st, onHost = {
        if (context.checkSelfPermission(carNetPermission()) == PackageManager.PERMISSION_GRANTED) car.host() else ask.launch(carNetPermission())
    }, onJoin = car::join, onStop = car::stop)
}
