package app.ultimate.wear

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay

/**
 * Your cameras on the watch: every camera and screen your phone can see, live. While this is on screen the watch asks the phone for
 * pictures every few seconds; when it goes, it says so and the phone stops (and would stop by itself soon anyway). Tap a camera to
 * fill the screen with it, tap again to go back to all of them.
 */
class CamsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { WatchPage { CamsScreen(PhoneLink(this@CamsActivity)) } }
    }

    companion object {
        /** Must match the phone's WatchCams.FRAME_PATH, ON, OFF and STATUS_PREFIX. */
        const val FRAME_PATH = "/ultimate/cam"
        const val ON = "cams:on"
        const val OFF = "cams:off"
        const val STATUS = "camstatus:"
        const val STALE_MS = 6_000L

        /** "id\tname\n" + JPEG, as the phone's WatchCams.encode writes it. */
        fun decode(bytes: ByteArray): Triple<String, String, ByteArray>? {
            val nl = bytes.indexOf('\n'.code.toByte()).takeIf { it in 1..200 } ?: return null
            val head = String(bytes, 0, nl).split('\t')
            if (head.size != 2 || head[0].isBlank()) return null
            return Triple(head[0], head[1].ifBlank { "Camera" }, bytes.copyOfRange(nl + 1, bytes.size))
        }
    }
}

private class Cam(val name: String, val image: ImageBitmap, val at: Long)

@Composable
private fun CamsScreen(link: PhoneLink) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cams = remember { mutableStateMapOf<String, Cam>() }
    var status by remember { mutableStateOf("Asking your phone…") }
    var answered by remember { mutableStateOf<Boolean?>(null) }
    var big by remember { mutableStateOf<String?>(null) }
    var clock by remember { mutableIntStateOf(0) }
    // Keep asking while this is on screen; the phone stops by itself a few seconds after the last ask.
    LaunchedEffect(Unit) { while (true) { link.send(CamsActivity.ON) { answered = it }; delay(4_000) } }
    LaunchedEffect(Unit) { while (true) { delay(1_000); clock++; val now = System.currentTimeMillis(); cams.keys.filter { now - cams[it]!!.at > CamsActivity.STALE_MS }.forEach { cams.remove(it) } } }
    DisposableEffect(Unit) {
        val client = Wearable.getMessageClient(context)
        val l = MessageClient.OnMessageReceivedListener { e ->
            when (e.path) {
                CamsActivity.FRAME_PATH -> CamsActivity.decode(e.data)?.let { (id, name, jpeg) ->
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { cams[id] = Cam(name, it.asImageBitmap(), System.currentTimeMillis()) }
                }
                PhoneLink.FROM_PHONE -> String(e.data).takeIf { it.startsWith(CamsActivity.STATUS) }?.let {
                    status = when (it.removePrefix(CamsActivity.STATUS)) {
                        "meshoff" -> "Octopus Mesh is off on your phone. Open it there to reach your cameras."
                        "none" -> "No cameras on. On a spare phone: Octopus Mesh › Use this phone as a camera."
                        "connecting" -> "Connecting to your cameras…"
                        else -> status
                    }
                }
            }
        }
        client.addListener(l)
        onDispose { client.removeListener(l); link.send(CamsActivity.OFF) }
    }
    val list = cams.entries.sortedBy { it.value.name }
    val shown = big?.let { cams[it] }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (shown != null) {
            Box(Modifier.fillMaxSize().clickable { big = null }) {
                Image(shown.image, shown.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Text(shown.name, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).background(Color(0x99000000), RoundedCornerShape(8.dp)).padding(6.dp, 2.dp), fontSize = 12.sp, color = Color.White)
            }
        } else if (list.isEmpty()) {
            Text(if (answered == false) "Can't reach your phone. Is Ultimate+ installed there and Bluetooth on?" else status,
                Modifier.align(Alignment.Center).padding(24.dp), textAlign = TextAlign.Center, fontSize = 14.sp, color = Color.White)
        } else if (list.size == 1) {
            val (id, c) = list.first()
            Box(Modifier.fillMaxSize().clickable { big = id }) {
                Image(c.image, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Text(c.name, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).background(Color(0x99000000), RoundedCornerShape(8.dp)).padding(6.dp, 2.dp), fontSize = 12.sp, color = Color.White)
            }
        } else ScalingLazyColumn(Modifier.fillMaxSize()) {
            item { Text("${list.size} cameras", fontSize = 13.sp, color = Color.White) }
            items(list, key = { it.key }) { (id, c) ->
                Box(Modifier.fillMaxWidth(0.9f).clip(RoundedCornerShape(16.dp)).clickable { big = id }) {
                    Image(c.image, c.name, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    Text(c.name, Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(5.dp, 1.dp), fontSize = 11.sp, color = Color.White)
                }
            }
        }
    }
}
