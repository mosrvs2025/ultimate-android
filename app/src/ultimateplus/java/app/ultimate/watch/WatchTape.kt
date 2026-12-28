package app.ultimate.watch

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import app.ultimate.R
import app.ultimate.UltimateApp
import app.ultimate.air.TapeWire
import app.ultimate.capture.Capture
import app.ultimate.capture.Phase
import app.ultimate.core.UltimateTheme
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.orb.Fresh
import app.ultimate.recorder.RecordQuality
import app.ultimate.recorder.RecorderManager

/**
 * The recorder, worked from the watch. Looking is always allowed; starting, marking and stopping need "Watch controls the phone". It never starts unseen:
 * the phone's screen comes on and says it is recording, and the recorder's own notification is there as always.
 */
object WatchTape {
    @Volatile private var waiting = 0L
    fun receive(app: UltimateApp, text: String, send: (String) -> Unit = { WatchLink.sendToWatch(app, it) }): Boolean {
        if (text != TapeWire.ASK && text != TapeWire.GO && text != TapeWire.MARK && text != TapeWire.STOP && text != TapeWire.KEEP) return false
        val able = WatchLink.enabled(app); val m = app.recorder
        Handler(Looper.getMainLooper()).post {
            if (able) when (text) {
                TapeWire.GO -> if (m.state.value is RecorderManager.State.Idle) { waiting = if (open(app)) 0 else System.currentTimeMillis(); Fresh.did(app, "tape") }
                TapeWire.MARK -> m.bookmark()
                TapeWire.STOP -> m.stop()
                TapeWire.KEEP -> if (Capture.state.value.rewind) Capture.keepBack(app)
            }
            send(TapeWire.write(now(m, able)))
        }
        return true
    }
    internal fun now(m: RecorderManager, able: Boolean): TapeWire.Tape = when (val s = m.state.value) {
        is RecorderManager.State.Recording -> { waiting = 0; TapeWire.Tape(if (s.paused) TapeWire.Is.Paused else TapeWire.Is.On, s.elapsedMs, s.bookmarks.size, ((s.levels.takeLast(4).maxOrNull() ?: 0f) * 100).toInt(), able) }
        RecorderManager.State.Saving -> TapeWire.Tape(TapeWire.Is.Saving, able = able)
        RecorderManager.State.Idle -> if (Capture.state.value.let { it.rewind && it.phase == Phase.Rolling }) Capture.state.value.let { TapeWire.Tape(TapeWire.Is.Rewind, it.ms, it.kept, able = able) }
            else if (System.currentTimeMillis() - waiting < 60_000) TapeWire.Tape(TapeWire.Is.TapPhone, able = able)
            else TapeWire.Tape(TapeWire.Is.Idle, able = able, saved = m.recordings.value.maxByOrNull { it.createdAt }?.takeIf { System.currentTimeMillis() - it.createdAt - it.durationMs < 60_000 }?.name.orEmpty())
    }
    /** True when the screen could open by itself; else a notification asks for a tap. */
    private fun open(app: UltimateApp): Boolean {
        val i = Intent(app, WatchTapeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val mine = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
        if ((mine.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND || android.provider.Settings.canDrawOverlays(app)) && runCatching { app.startActivity(i) }.isSuccess) return true
        val nm = app.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("watch-tape", "Recording from your watch", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(NOTE, NotificationCompat.Builder(app, "watch-tape").setSmallIcon(R.drawable.ic_stat).setContentTitle("Your watch wants to record").setContentText("Tap to start.").setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(PendingIntent.getActivity(app, NOTE, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        return false
    }
    const val NOTE = 52_210
}

/** Comes on when the watch starts a recording, also over the lock screen, so everyone near the phone can see it listens. Closing it leaves the recording running, with its notification. */
class WatchTapeActivity : ComponentActivity() {
    private var allowed by mutableStateOf(false)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); setShowWhenLocked(true); setTurnScreenOn(true); getSystemService(NotificationManager::class.java)?.cancel(WatchTape.NOTE)
        val m = (applicationContext as UltimateApp).recorder; allowed = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        setContent { UltimateTheme {
            val s by m.state.collectAsState(); val error by m.error.collectAsState(); var began by remember { mutableStateOf(savedInstanceState != null) }
            // The microphone may only start while this can be seen, so not before it is.
            LaunchedEffect(allowed) { if (allowed && !began) { began = true; androidx.lifecycle.Lifecycle.State.RESUMED.let { st -> while (!lifecycle.currentState.isAtLeast(st)) kotlinx.coroutines.delay(50) }; m.start(RecordQuality.Voice) } }
            LaunchedEffect(s) { if (began && allowed && s is RecorderManager.State.Idle) { kotlinx.coroutines.delay(2_500); finish() } }
            TapePage(s, allowed, error, { ask.launch(Manifest.permission.RECORD_AUDIO) }, m::bookmark, m::stop) { finish() }
        } }
    }
}

@Composable
internal fun TapePage(s: RecorderManager.State, allowed: Boolean, error: String?, onAllow: () -> Unit, onMark: () -> Unit, onStop: () -> Unit, onClose: () -> Unit) =
    Column(Modifier.fillMaxSize().background(Color(0xFF060A18)).safeDrawingPadding().padding(28.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        val r = s as? RecorderManager.State.Recording
        Text(when { !allowed -> "Your watch wants to record here"; r != null -> "Recording, from your watch"; s is RecorderManager.State.Saving -> "Saving…"; error != null -> error; else -> "Saved in Recorder" }, color = Color.White, fontSize = 20.sp, textAlign = TextAlign.Center)
        if (!allowed) { Text("Recorder needs the microphone.", color = Color(0xFFB8C4E0), textAlign = TextAlign.Center); Button(onAllow) { Text("Allow the microphone") } }
        if (r != null) {
            Text(TapeWire.clock(r.elapsedMs), color = Color(0xFFFF8B96), fontSize = 56.sp)
            Text(if (r.bookmarks.isEmpty()) "No marks yet" else "${r.bookmarks.size} mark${if (r.bookmarks.size == 1) "" else "s"}", color = Color(0xFFB8C4E0))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { OutlinedButton(onMark) { Text("Mark this") }; Button(onStop) { Text("Stop and save") } }
        }
        OutlinedButton(onClose) { Text(if (r != null) "Close, keep recording" else "Close") }
    }
