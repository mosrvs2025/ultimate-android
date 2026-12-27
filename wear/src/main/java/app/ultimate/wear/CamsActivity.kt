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
import androidx.compose.foundation.layout.size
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
        setContent { WatchPage { CamsScreen(PhoneLink(this@CamsActivity), intent.getBooleanExtra(OPEN_PHONE, false) && savedInstanceState == null) } }
    }

    companion object {
        /** Must match the phone's WatchCams.FRAME_PATH, ON, OFF and STATUS_PREFIX. */
        const val FRAME_PATH = "/ultimate/cam"
        const val ON = "cams:on"
        const val OFF = "cams:off"
        const val STATUS = "camstatus:"
        const val PHONE = "cams:phone"; const val FLIP = "cams:flip"; const val SNAP = "cams:snap"; const val PHONE_ID = "phone"
        /** Open straight at the phone's own camera. */
        const val OPEN_PHONE = "phone"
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
private fun CamsScreen(link: PhoneLink, phoneNow: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cams = remember { mutableStateMapOf<String, Cam>() }
    var status by remember { mutableStateOf("Asking your phone…") }
    var answered by remember { mutableStateOf<Boolean?>(null) }
    var big by remember { mutableStateOf<String?>(null) }
    var clock by remember { mutableIntStateOf(0) }
    var opening by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }; LaunchedEffect(said) { if (said != null) { delay(2_500); said = null } }
    fun phone() { status = "Opening your phone's camera…"; opening = true; big = CamsActivity.PHONE_ID; link.send(CamsActivity.PHONE) }
    LaunchedEffect(Unit) { if (phoneNow) phone() }; LaunchedEffect(opening) { if (opening) { delay(12_000); opening = false } }
    // Keep asking while this is on screen; the phone stops by itself a few seconds after the last ask.
    LaunchedEffect(Unit) { while (true) { link.send(CamsActivity.ON) { answered = it }; delay(4_000) } }
    LaunchedEffect(Unit) { while (true) { delay(1_000); clock++; val now = System.currentTimeMillis(); cams.keys.filter { now - cams[it]!!.at > CamsActivity.STALE_MS }.forEach { cams.remove(it) } } }
    DisposableEffect(Unit) {
        val client = Wearable.getMessageClient(context)
        val l = MessageClient.OnMessageReceivedListener { e ->
            when (e.path) {
                CamsActivity.FRAME_PATH -> CamsActivity.decode(e.data)?.let { (id, name, jpeg) ->
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { cams[id] = Cam(name, it.asImageBitmap(), System.currentTimeMillis()); if (id == CamsActivity.PHONE_ID) opening = false }
                }
                PhoneLink.FROM_PHONE -> String(e.data).takeIf { it.startsWith(CamsActivity.STATUS) }?.let {
                    status = when (it.removePrefix(CamsActivity.STATUS)) {
                        "meshoff" -> if (opening) status else "For other cameras, start Octopus Mesh on your phone."
                        "none" -> if (opening) status else "A spare phone can be one too: Octopus Mesh › Use this phone as a camera."
                        "tapphone" -> "Look at your phone and tap the notification"
                        "busy" -> { opening = false; "Your phone's camera is already in use" }
                        "saved" -> { said = "Saved on your phone"; status }
                        "notsaved" -> { said = "That photo didn't work"; status }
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
            if (big == CamsActivity.PHONE_ID) PhoneEye(shown.image, shown.name, said, { link.send(CamsActivity.SNAP); said = "Taking it…" }, { link.send(CamsActivity.FLIP) })
            else Box(Modifier.fillMaxSize().clickable { big = null }) {
                Image(shown.image, shown.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Text(shown.name, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).background(Color(0x99000000), RoundedCornerShape(8.dp)).padding(6.dp, 2.dp), fontSize = 12.sp, color = Color.White)
            }
        } else if (list.isEmpty()) {
            NoCams(if (answered == false) "Can't reach your phone. Is Ultimate+ installed there and Bluetooth on?" else status, answered != false && !opening, ::phone)
        } else if (list.size == 1) {
            val (id, c) = list.first()
            Box(Modifier.fillMaxSize().clickable { big = id }) {
                Image(c.image, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Text(c.name, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).background(Color(0x99000000), RoundedCornerShape(8.dp)).padding(6.dp, 2.dp), fontSize = 12.sp, color = Color.White)
            }
        } else ScalingLazyColumn(Modifier.fillMaxSize()) {
            if (list.none { it.key == CamsActivity.PHONE_ID }) item { Pill("See through my phone", Color(0xE61C7F8C), ::phone) }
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

/** Nothing to see yet: your own phone is one tap away. */
@Composable
internal fun NoCams(status: String, offer: Boolean, onPhone: () -> Unit) = androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    if (offer) { androidx.compose.foundation.Canvas(Modifier.size(44.dp)) { glyph(Planet.Cameras, center, size.minDimension * 0.42f, Teal) }; Pill("See through my phone", Color(0xE61C7F8C), onPhone) }
    Text(status, textAlign = TextAlign.Center, fontSize = if (offer) 12.sp else 15.sp, lineHeight = if (offer) 14.sp else 18.sp, color = if (offer) Color(0xFFB8C4E0) else Color.White)
}

/** The phone's own camera, with a shutter: prop the phone up, look here, and take the photo from your wrist. */
@Composable
internal fun PhoneEye(image: ImageBitmap, name: String, said: String?, onSnap: () -> Unit, onFlip: () -> Unit) = Box(Modifier.fillMaxSize()) {
    Image(image, "What $name sees", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    if (said != null) Text(said, Modifier.align(Alignment.TopCenter).padding(top = 22.dp).background(Color(0xB3000000), RoundedCornerShape(12.dp)).padding(10.dp, 4.dp), fontSize = 13.sp, color = Color.White)
    androidx.compose.foundation.Canvas(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).size(54.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = "Take a photo", onClick = onSnap)) { drawCircle(Color.White, size.minDimension * 0.36f); drawCircle(Color.White, size.minDimension * 0.46f, style = androidx.compose.ui.graphics.drawscope.Stroke(size.minDimension * 0.06f)) }
    Text("Flip", Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).clickable(onClick = onFlip).padding(12.dp, 14.dp), fontSize = 13.sp, color = Color.White)
}
