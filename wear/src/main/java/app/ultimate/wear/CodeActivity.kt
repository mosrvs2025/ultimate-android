package app.ultimate.wear

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.air.CodeWire
import app.ultimate.air.WristCode
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.flow.MutableStateFlow

/** The code your phone put here. It stays, so it also works without the phone. */
internal object WristCodes {
    val now = MutableStateFlow<WristCode?>(null)
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("code", Context.MODE_PRIVATE)
    fun load(c: Context): WristCode? { if (now.value == null) now.value = prefs(c).getString("qr", null)?.let(CodeWire::read); return now.value }
    fun fromPhone(c: Context, text: String): Boolean { val w = CodeWire.read(text) ?: return false; prefs(c).edit().putString("qr", text).apply(); now.value = w; return true }
}

/** Your QR code, large and bright, for someone else's camera. */
class CodeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); WristCodes.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); window.attributes = window.attributes.apply { screenBrightness = 1f }
        setContent { val code by WristCodes.now.collectAsState(); CodePage(code) }
    }
}

@Composable
internal fun CodePage(code: WristCode?) = Box(Modifier.fillMaxSize().background(if (code == null) Color.Black else Color.White), Alignment.Center) {
    if (code == null) { Text("Make a QR code on your phone and tap Show on my watch.", Modifier.padding(24.dp), fontSize = 14.sp, textAlign = TextAlign.Center); return@Box }
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "QR code, ${code.name}" }) {
        // As large as fits in the circle, on whole pixels so its edges stay sharp.
        val u = floor(size.minDimension * 0.67f / code.n).coerceAtLeast(1f); val x0 = ceil((size.width - u * code.n) / 2); val y0 = ceil((size.height - u * code.n) / 2)
        for (y in 0 until code.n) for (x in 0 until code.n) if (code.dark(x, y)) drawRect(Color.Black, Offset(x0 + x * u, y0 + y * u), Size(u, u))
    }
    Text(code.name, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp, start = 60.dp, end = 60.dp), fontSize = 11.sp, color = Color(0xFF333A4A), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}
