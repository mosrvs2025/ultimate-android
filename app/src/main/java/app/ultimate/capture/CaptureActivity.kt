package app.ultimate.capture

import app.ultimate.core.orSay
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.UltimateTheme
import app.ultimate.core.motionOn
import kotlinx.coroutines.delay

/** Between your tap and the recording: asks what is missing, lets Android ask about the screen, counts down over whatever is open, and is gone. */
class CaptureActivity : ComponentActivity() {
    private lateinit var mode: Mode
    private var on by mutableStateOf(false)
    private var rewind = false

    private val allow = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { go() }
    private val screen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode != Activity.RESULT_OK || d == null) finish()
        else start(Intent(this, CaptureService::class.java).setAction(CaptureService.SCREEN).putExtra(CaptureService.CODE, r.resultCode).putExtra(CaptureService.DATA, d).putExtra(CaptureService.REWIND, rewind))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        mode = Mode.entries.firstOrNull { it.name == intent.getStringExtra(MODE) } ?: Mode.Screen
        rewind = intent.getBooleanExtra(CaptureService.REWIND, false)
        setContent { UltimateTheme { if (on) CountDown(mode, onCancel = { Capture.stop(this) }, onDone = { finish() }) } }
        if (savedInstanceState != null) return
        // Asked again while it runs: that means stop, or with Rewind, save what just happened.
        if (Capture.state.value.busy) { Capture.press(this, tidy = true); finish(); return }
        val missing = needs(mode, Capture.look(this).let { if (rewind) it.copy(face = false) else it }).filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) go() else allow.launch(missing.toTypedArray())
    }

    private fun go() {
        if (mode == Mode.Screen) { runCatching { screen.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent()) }.onFailure { say("This phone can't record its screen"); finish() }; return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            say("Allow the camera to film")
            // Refused for good: Android won't ask again, so show where it is switched on.
            if (!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) }.orSay(this)
            finish(); return
        }
        start(Intent(this, CaptureService::class.java).setAction(CaptureService.FILM))
    }

    private fun start(i: Intent) { if (runCatching { ContextCompat.startForegroundService(this, i) }.isSuccess) { if (rewind) finish() else on = true } else { say("Android didn't let it start"); finish() } }
    private fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    companion object {
        const val MODE = "mode"
        /** What to ask for; everything but the camera for filming may be refused, and is then left out. */
        fun needs(mode: Mode, l: CaptureLook): List<String> = buildList {
            if (if (mode == Mode.Screen) l.hear != Hear.Nothing else l.cameraSound) add(Manifest.permission.RECORD_AUDIO)
            if (mode == Mode.Camera || l.face) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

internal val REC = Color(0xFFFF5A4F)
internal val WARM = Color(0xFFFFB199)

/** 3, 2, 1 in a closing ring. For the camera an iris that shuts: from then on it films without needing the screen. */
@Composable
internal fun CountDown(mode: Mode, onCancel: () -> Unit, onDone: () -> Unit) {
    val s by Capture.state.collectAsStateWithLifecycle(); val moving = motionOn(); val ring = remember { Animatable(1f) }; val pop = remember { Animatable(1f) }; var seen by remember { mutableStateOf(false) }
    LaunchedEffect(s.left, s.phase) {
        if (s.busy) seen = true
        if (mode == Mode.Screen) {
            if (s.phase == Phase.Count) { if (moving) { ring.snapTo(1f); pop.snapTo(1.5f); pop.animateTo(1f, spring(0.5f, 500f)); ring.animateTo(0f, tween(500, easing = LinearEasing)) } else delay(650); if (s.left <= 1) onDone() }
            else if (seen || s.busy) onDone() else { delay(3_000); onDone() }
        } else when (s.phase) {
            Phase.Rolling -> { if (moving) ring.animateTo(0f, tween(750)); delay(1_300); onDone() }
            Phase.Idle -> { delay(if (seen) 0 else 3_000); onDone() }
            else -> Unit
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).clickable(remember { MutableInteractionSource() }, null, onClick = onCancel), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 9.dp.toPx(); val r = size.minDimension / 2 - w
                    drawCircle(Brush.radialGradient(listOf(REC.copy(alpha = 0.45f), Color.Transparent)), size.minDimension / 2)
                    drawCircle(Color.White.copy(alpha = 0.16f), r, style = Stroke(w))
                    drawArc(Brush.linearGradient(listOf(WARM, REC)), -90f, 360f * if (mode == Mode.Screen) ring.value else 1f, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round))
                    if (mode == Mode.Camera) drawCircle(REC, r * (0.18f + 0.6f * ring.value))
                }
                if (mode == Mode.Screen) Text("${s.left.coerceAtLeast(1)}", Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.Bold)
            }
            val on = mode == Mode.Camera && s.phase == Phase.Rolling
            Text(if (mode == Mode.Screen) "Recording your screen" else if (on) "Filming" else "Getting the camera ready", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(if (on) "Lock your phone or open anything.\nIt keeps going until you stop it." else "Tap to cancel", color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
        }
    }
}
