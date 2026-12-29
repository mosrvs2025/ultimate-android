package app.ultimate.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.plate.Heard
import app.ultimate.plate.Hue
import app.ultimate.plate.PlateLook
import app.ultimate.plate.PlateScene
import app.ultimate.plate.listenForTones
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sand on your wrist, moved by the sound around you. The watch listens by itself, only while this is open, and keeps nothing. */
class PlateActivity : ComponentActivity() {
    private var may by mutableStateOf(false); private var no by mutableStateOf(false); private var awake by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { val scene = remember { PlateScene(2_200, 80) }; var look by remember { mutableStateOf(PlateLook.Sand) }; var heard by remember { mutableStateOf(Heard.Quiet) }; var busy by remember { mutableStateOf(false) }; var frame by remember { mutableLongStateOf(0L) }
            LaunchedEffect(may, awake) { heard = Heard.Quiet; if (may && awake) busy = !listenForTones { heard = it } }
            LaunchedEffect(awake) { var before = 0L; while (awake) { val t = withFrameNanos { it }; if (before != 0L && t - before < 24_000_000L) continue; val dt = if (before == 0L) 0.03f else ((t - before) / 1e9f).coerceIn(0.004f, 0.05f); before = t; withContext(Dispatchers.Default) { scene.advance(heard, look, (t / 1_000_000L % 600_000L) / 1000f, dt) }; frame = t } }
            PlatePage(scene, frame, heard, if (!may) (if (no) "Allow the microphone in the watch's settings" else "Tap to let it hear") else if (busy) "The microphone is busy" else null) {
                if (!may) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7) else look = PlateLook.entries[(look.ordinal + 1) % PlateLook.entries.size] } } }
    override fun onResume() { super.onResume(); may = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; awake = true }
    override fun onPause() { awake = false; super.onPause() }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) { super.onRequestPermissionsResult(requestCode, permissions, grantResults); may = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED; no = !may }
}

@Composable internal fun PlatePage(scene: PlateScene, frame: Long, heard: Heard, say: String?, onTap: () -> Unit) {
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (say == null) "Sand, light or water" else "Allow", onClick = onTap).semantics { contentDescription = "A plate that shows sound" }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { @Suppress("UNUSED_EXPRESSION") frame; with(scene) { draw(PlateScene.square(size), true) } }
        val top = heard.tones.firstOrNull(); val t = say ?: top?.let { "${Hue.note(it.hz)} · ${it.hz.roundToInt()} Hz" }
        if (t != null) Text(t, Modifier.align(if (say != null) Alignment.Center else Alignment.BottomCenter).padding(horizontal = 26.dp, vertical = 14.dp).background(Color(0xCC05070E), androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp), fontSize = if (say != null) 16.sp else 13.sp, color = Color.White, textAlign = TextAlign.Center) }
}
