package app.ultimate.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay

/** Your other devices on Octopus Mesh, from the phone: ring one, light its flashlight, start its camera, or see the cameras. */
class DevicesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchPage { DevicesScreen(PhoneLink(this@DevicesActivity)) } }
    }

    data class Device(val id: String, val name: String, val online: Boolean, val camOn: Boolean, val torchOn: Boolean, val ringing: Boolean, val lends: Boolean, val line: String)

    companion object {
        /** Must match the phone's WatchDeviceList. */
        const val ASK = "devices?"
        const val LIST = "devices:"
        const val OFF = "devices:meshoff"
        const val START = "devices:start"
        const val NO_CODE = "devices:nocode"
        const val PHONE = "phone"

        fun decode(text: String): List<Device>? {
            if (!text.startsWith(LIST) || text == OFF) return null
            return text.removePrefix(LIST).lines().mapNotNull { l ->
                val p = l.split('\t').takeIf { it.size == 8 && it[0].isNotBlank() } ?: return@mapNotNull null
                Device(p[0], p[1], p[2] == "1", p[3] == "1", p[4] == "1", p[5] == "1", p[6] == "1", p[7])
            }
        }
    }
}

@Composable
private fun DevicesScreen(link: PhoneLink) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var devices by remember { mutableStateOf<List<DevicesActivity.Device>?>(null) }
    var status by remember { mutableStateOf("Asking your phone…") }
    var meshOff by remember { mutableStateOf(false) }
    var mesh by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { link.send(DevicesActivity.ASK) { ok -> if (!ok) status = "Your phone didn't answer. Is it close, with Ultimate+ on it?" }; delay(3_000) } }
    DisposableEffect(Unit) {
        val client = Wearable.getMessageClient(context)
        val l = MessageClient.OnMessageReceivedListener { e ->
            if (e.path != PhoneLink.FROM_PHONE) return@OnMessageReceivedListener
            val t = String(e.data)
            when (t) {
                "mesh:on" -> mesh = "on"; "mesh:off" -> mesh = "off"; "mesh:new" -> mesh = "new"
                DevicesActivity.OFF -> { devices = null; meshOff = true; status = "Octopus Mesh is off on your phone." }
                DevicesActivity.NO_CODE -> { meshOff = false; status = "Set up Octopus Mesh on your phone first (type a pairing code there once)." }
                else -> DevicesActivity.decode(t)?.let { devices = it; meshOff = false; status = "" }
            }
        }
        client.addListener(l)
        onDispose { client.removeListener(l) }
    }
    fun act(verb: String, id: String) = link.send("device:$verb:$id")
    ScalingLazyColumn(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("My devices", style = MaterialTheme.typography.title3) }
        if (status.isNotEmpty()) item { Text(status, style = MaterialTheme.typography.caption3, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp)) }
        items(devices.orEmpty(), key = { it.id }) { d ->
            androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Chip(onClick = { if (d.id == DevicesActivity.PHONE) context.startActivity(android.content.Intent(context, CamsActivity::class.java).putExtra(CamsActivity.OPEN_PHONE, true)) else if (d.camOn) context.startActivity(android.content.Intent(context, CamsActivity::class.java)) else if (d.online) act("camera", d.id) },
                    label = { Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = { Text(if (d.id == DevicesActivity.PHONE) d.line + " · see its camera" else if (!d.online) d.line else if (d.camOn) "Camera on · tap to watch" else "Tap to start its camera", maxLines = 1) },
                    colors = if (d.online) litChip() else glassChip(), enabled = d.online, modifier = Modifier.fillMaxWidth())
                if (d.online && d.lends) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactChip(onClick = { act(if (d.ringing) "ringstop" else "ring", d.id) }, label = { Text(if (d.ringing) "Stop" else "Ring") })
                    CompactChip(onClick = { act(if (d.torchOn) "torchoff" else "torchon", d.id) }, label = { Text(if (d.torchOn) "Light off" else "Light") })
                }
            }
        }
        if (meshOff || mesh == "off") item {
            Chip(onClick = { status = "Starting…"; link.send(DevicesActivity.START) }, label = { Text("Start Octopus Mesh") }, secondaryLabel = { Text("For your other phones") },
                colors = litChip(), modifier = Modifier.fillMaxWidth())
        }
        if (devices != null && mesh != "off" && devices.orEmpty().none { it.id != DevicesActivity.PHONE }) item {
            Text("Got another phone or tablet? Open Octopus Mesh on it" + (if (mesh == "new") " and on this one" else "") + ", with the same code, and it shows up here.", Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.caption3, textAlign = TextAlign.Center) }
    }
}
