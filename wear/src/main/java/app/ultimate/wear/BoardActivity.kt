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

/** A clicker for your board: tap the bottom for the next frame, the top to go back. */
class BoardActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val link = PhoneLink(this)
        setContent { WatchPage(0.3f, rings = false) { BoardClicker { link.send(it) } } }
    }
}

@Composable
internal fun BoardClicker(send: (String) -> Unit) {
    val c = LocalContext.current
    fun go(message: String) { runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) }; send(message) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(0.38f).background(Color(0x22FFFFFF)).clickable { go("board:prev") }.semantics { contentDescription = "Previous frame" }, Alignment.Center) {
            Text("‹ Back", color = Color.White, fontSize = 16.sp)
        }
        Box(Modifier.fillMaxWidth().weight(0.62f).background(Color(0xFF3A3378)).clickable { go("board:next") }.semantics { contentDescription = "Next frame" }, Alignment.Center) {
            Text("Next ›\nOpen Board on your phone", Modifier.padding(horizontal = 24.dp), color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}
