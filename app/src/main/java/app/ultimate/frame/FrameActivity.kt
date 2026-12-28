package app.ultimate.frame

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.dreams.DreamService
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultimate.core.UltimateTheme
import app.ultimate.core.alive.Button
import app.ultimate.orb.Fresh
import app.ultimate.orb.OverlayOwner
import kotlinx.coroutines.delay
import kotlin.math.abs

/** The frame, started by you. Swipe for the next picture, tap for the way out. The screen stays on while it shows. */
class FrameActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); enableEdgeToEdge(); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); bare()
        Fresh.did(this, "frame")
        setContent { UltimateTheme { var step by remember { mutableIntStateOf(0) }; var way by remember { mutableStateOf(false) }; LaunchedEffect(way, step) { if (way) { delay(4_000); way = false } }
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { way = !way } }.pointerInput(Unit) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (abs(x) > 48.dp.toPx()) step++ }) { _, d -> x += d } }) {
                Frame(step, ::dim); if (way) Button({ finish() }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp)) { Text("Close the frame") } } } } }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) bare() }
    private fun bare() = WindowCompat.getInsetsController(window, window.decorView).run { systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsetsCompat.Type.systemBars()) }
    private fun dim(rest: Boolean) { window.attributes = window.attributes.apply { screenBrightness = if (rest) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }

    companion object { fun open(c: Context) = c.startActivity(Intent(c, FrameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The same frame as Android's screen saver: it comes by itself on the charger, when you choose it in the phone's settings. Any touch ends it. */
class FrameDream : DreamService() {
    private var owner: OverlayOwner? = null
    override fun onAttachedToWindow() { super.onAttachedToWindow(); isFullscreen = true; isInteractive = false; val o = OverlayOwner().also { it.start(); owner = it }
        val v = ComposeView(this); for (x in listOf<View>(window.decorView, v)) { x.setViewTreeLifecycleOwner(o); x.setViewTreeSavedStateRegistryOwner(o); x.setViewTreeViewModelStoreOwner(o) }
        setContentView(v); v.setContent { UltimateTheme { Frame(onRest = { isScreenBright = !it }) } } }
    override fun onDetachedFromWindow() { owner?.stop(); owner = null; super.onDetachedFromWindow() }
}
