package app.ultimate.wear

import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text

/** Send creatures in Lanefall from your wrist, so your thumbs can stay on building. */
class LanefallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val link = PhoneLink(this)
        setContent { WatchPage(0.3f, rings = false) { LanefallSender { link.send(it) } } }
    }
}

@Composable
internal fun LanefallSender(send: (String) -> Unit) {
    val c = LocalContext.current
    fun go(message: String) { runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) }; send(message) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(0.4f).background(Color(0x22FFFFFF)).clickable { go("lanefall:cheap") }.semantics { contentDescription = "Send a Mite" }, Alignment.Center) {
            Text("Send a Mite", color = Color.White, fontSize = 15.sp)
        }
        Box(Modifier.fillMaxWidth().weight(0.6f).background(Color(0xFF6B3A2A)).clickable { go("lanefall:big") }.semantics { contentDescription = "Send the biggest you can" }, Alignment.Center) {
            Text("Send the biggest\nyou can", Modifier.padding(horizontal = 22.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
        }
    }
}
