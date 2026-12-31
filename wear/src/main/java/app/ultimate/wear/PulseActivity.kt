package app.ultimate.wear

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import kotlin.math.floor

/** Your pulse, for as long as this page is open: it goes to your phone, and One Glass beats with it on every screen. */
class PulseActivity : ComponentActivity(), SensorEventListener {
    private val heard = ArrayList<Int>(); private var bpm by mutableStateOf<Int?>(null); private var may by mutableStateOf(true); private val link by lazy { PhoneLink(this) }; private var sent = 0L; private var last = 0
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    override fun onCreate(b: Bundle?) { super.onCreate(b); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); may = KeepActivity.mayMeasure(this); setContent { WatchPage(0.95f) { PulseFace(bpm, may) { requestPermissions(arrayOf(if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else android.Manifest.permission.BODY_SENSORS), 9) } } } }
    private fun listen() { if (may) sensors?.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { sensors?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } }
    override fun onSensorChanged(e: SensorEvent) { val v = e.values.firstOrNull()?.toInt() ?: return; if (v !in 25..240) return; heard += v; if (heard.size > 5) heard.removeAt(0); val n = heard.sorted()[heard.size / 2]; bpm = n; val now = System.currentTimeMillis()
        if (n != last && now - sent > 900 || now - sent > 4_000) { sent = now; last = n; link.stream("hr:$n") } }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    /** Refused for good, the watch asks no more; then its settings are the only way. */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) { super.onRequestPermissionsResult(requestCode, permissions, grantResults); val p = permissions.firstOrNull() ?: return
        if (grantResults.firstOrNull() != android.content.pm.PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(p)) runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) } }
    override fun onResume() { super.onResume(); may = KeepActivity.mayMeasure(this); listen() }
    override fun onPause() { sensors?.unregisterListener(this); heard.clear(); bpm = null; super.onPause() }
}

@Composable internal fun PulseFace(bpm: Int?, may: Boolean, onAsk: () -> Unit) {
    var p by remember { mutableFloatStateOf(0f) }; val rate by rememberUpdatedState(bpm ?: 40); LaunchedEffect(Unit) { var was = 0L; while (true) withFrameNanos { if (was != 0L) p += (it - was) / 1e9f * rate / 60f; was = it } }
    Box(Modifier.fillMaxSize().then(if (may) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Allow", onClick = onAsk)), Alignment.Center) {
        val heart = Color(0xFFFF5C7A); val path = remember { Path() }
        Canvas(Modifier.fillMaxSize()) { val now = p - floor(p); val b = KeepState.beat(now) * (if (bpm == null) 0.3f else 1f); val m = Offset(size.width / 2, size.height * 0.42f); val r = size.minDimension * 0.17f * (1 + 0.13f * b)
            for (i in 0..2) { val g = (now + i) / 3; drawCircle(heart.copy(alpha = (1 - g) * (if (bpm == null) 0.12f else 0.45f)), r * (1.2f + 2.6f * g), m, style = Stroke(5f * (1.2f - g))) }
            drawCircle(Brush.radialGradient(listOf(heart.copy(alpha = 0.35f + 0.3f * b), Color.Transparent), m, r * 2.3f), r * 2.3f, m)
            path.rewind(); path.moveTo(m.x, m.y + r); path.cubicTo(m.x - r * 1.9f, m.y - r * 0.2f, m.x - r * 0.9f, m.y - r * 1.4f, m.x, m.y - r * 0.45f); path.cubicTo(m.x + r * 0.9f, m.y - r * 1.4f, m.x + r * 1.9f, m.y - r * 0.2f, m.x, m.y + r); path.close()
            drawPath(path, Brush.radialGradient(listOf(Color(0xFFFFC2CE), heart, Color(0xFF7A1238)), m - Offset(r * 0.4f, r * 0.6f), r * 2.2f)) }
        Column(Modifier.align(Alignment.BottomCenter).padding(24.dp, 0.dp, 24.dp, 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(bpm?.toString() ?: "Heartbeat", fontSize = if (bpm != null) 32.sp else 20.sp, fontWeight = FontWeight.Bold)
            Text(when { !may -> "Tap to let the watch\nfeel your pulse"; bpm == null -> "Feeling for it…\nHold still"; else -> "Open One Glass\non your phone" }, fontSize = 13.sp, lineHeight = 16.sp, color = Color(0xFFD6CDF2), textAlign = TextAlign.Center) } }
}
