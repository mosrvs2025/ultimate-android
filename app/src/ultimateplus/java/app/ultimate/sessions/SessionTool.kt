package app.ultimate.sessions

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ElevatedCard
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.Switch
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.health.LiveHeart
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

class SessionTool : Tool {
    override val id = "sound-session"
    override val title = "Sound sessions"
    override val tagline = "Stereo tones with a slow swell and optional watch rhythm"
    override val icon = Icons.Rounded.Headphones
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Listen with stereo headphones")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = Sessions(onExit)
}

private fun recent(): Int = LiveHeart.bpm.value?.takeIf {
    System.currentTimeMillis() - it.second in 0L..29_999L
}?.first ?: 0

private data class Setting(val hz: Int, val gap: Int, val tide: Boolean, val adapt: Boolean, val pulse: Boolean) {
    fun encode() = listOf(hz, gap, tide, adapt, pulse).joinToString(",")
}

private fun favorite(c: Context): Setting? {
    val fields = c.getSharedPreferences("session-taste", Context.MODE_PRIVATE)
        .getString("liked", null)?.split(",") ?: return null
    if (fields.size != 5) return null
    return Setting(fields[0].toIntOrNull()?.takeIf { it in 100..400 } ?: return null,
        fields[1].toIntOrNull()?.takeIf { it in 1..20 } ?: return null,
        fields[2].toBoolean(), fields[3].toBoolean(), fields[4].toBoolean())
}

@Composable private fun Sessions(exit: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val vibrator = remember { c.getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() } }
    var liked by remember { mutableStateOf(favorite(c)) }
    var setting by remember { mutableStateOf(liked ?: Setting(180, 6, true, false, false)) }
    var minutes by remember { mutableIntStateOf(5) }
    var remaining by remember { mutableIntStateOf(0) }
    var bpm by remember { mutableIntStateOf(recent()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var note by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { job?.cancel() }
    }
    LaunchedEffect(Unit) { while (isActive) { bpm = recent(); delay(1000) } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = { job?.cancel(); exit() }) { Text("Back") }
        Text("Sound sessions", style = MaterialTheme.typography.headlineMedium)
        Text("Use stereo headphones at low volume. Keep this page open. Sound only, no flashing light.")
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Left ${setting.hz} Hz     Right ${setting.hz + setting.gap} Hz")
                Text("${setting.gap} Hz difference", style = MaterialTheme.typography.titleLarge)
                Text(if (bpm == 0) "No recent watch reading · steady swell"
                    else "Watch · $bpm bpm" + if (setting.adapt) " · adjusting swell" else "")
                if (job != null) {
                    LinearProgressIndicator({ 1f - remaining / (minutes * 60f) }, Modifier.fillMaxWidth())
                    Text("${remaining / 60}m ${remaining % 60}s left")
                    Button(onClick = { job?.cancel() }) { Text("Stop") }
                }
            }
        }
        if (note.isNotEmpty()) Text(note)
        if (job == null) {
            if (rate) {
                Text("Would you use these settings again?")
                Button(onClick = {
                    liked = setting
                    c.getSharedPreferences("session-taste", Context.MODE_PRIVATE).edit()
                        .putString("liked", setting.encode()).apply()
                    rate = false
                }) { Text("Yes, remember this mix") }
                TextButton(onClick = { rate = false }) { Text("Skip") }
            } else {
                if (liked != null) TextButton(onClick = {
                    c.getSharedPreferences("session-taste", Context.MODE_PRIVATE).edit().remove("liked").apply()
                    liked = null
                }) { Text("Forget saved mix") }
                Text("Base tone · ${setting.hz} Hz")
                Slider(setting.hz.toFloat(), { setting = setting.copy(hz = it.roundToInt()) }, valueRange = 100f..400f)
                Text("Stereo difference · ${setting.gap} Hz")
                Slider(setting.gap.toFloat(), { setting = setting.copy(gap = it.roundToInt()) }, valueRange = 1f..20f, steps = 18)
                Option("Add a low drifting tone", setting.tide) { setting = setting.copy(tide = it) }
                Option("Follow watch heart rate", setting.adapt) { setting = setting.copy(adapt = it) }
                if (setting.adapt) Text("Turn on Share heart rate on the watch. Only the swell changes. Readings expire after 30 seconds and aren't saved here.")
                if (vibrator != null) Option("Phone pulse on each swell", setting.pulse) { setting = setting.copy(pulse = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in listOf(1, 5, 10, 20)) FilterChip(minutes == m, { minutes = m }, { Text("$m min") })
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    app.ultimate.orb.Fresh.did(c, "sessions")
                    remaining = minutes * 60
                    note = ""
                    job = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            play(c, setting, minutes * 60, vibrator) { remaining = it }
                            note = "Session complete"
                            rate = true
                        } catch (cancel: CancellationException) {
                            note = "Session stopped"
                            throw cancel
                        } catch (_: Exception) {
                            note = "Audio unavailable. Check your headphones and try again."
                        } finally { job = null }
                    }
                    job?.start()
                }) { Text("Start · $minutes min") }
            }
        }
    }
}

@Composable private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, change)
    }
}

private suspend fun play(c: Context, s: Setting, seconds: Int, vibrator: Vibrator?, tick: (Int) -> Unit) =
    withContext(Dispatchers.IO) {
        val manager = checkNotNull(c.getSystemService(AudioManager::class.java))
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val session = coroutineContext.job
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs).setOnAudioFocusChangeListener { if (it < 0) session.cancel() }.build()
        check(manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        try {
            val hz = SessionWave.RATE
            val stereo = AudioFormat.CHANNEL_OUT_STEREO
            val pcm = AudioFormat.ENCODING_PCM_16BIT
            val format = AudioFormat.Builder().setSampleRate(hz).setChannelMask(stereo).setEncoding(pcm).build()
            val track = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(9600, AudioTrack.getMinBufferSize(hz, stereo, pcm))).build()
            try {
                val wave = SessionWave(s.hz, s.gap, seconds)
                val block = ShortArray(1920)
                var lastPulse = -1
                var lastSecond = 0
                track.play()
                while (isActive) {
                    val n = wave.fill(block, if (s.adapt) recent() else 0, s.tide)
                    if (n == 0) break
                    var offset = 0
                    while (offset < n) {
                        ensureActive()
                        val wrote = track.write(block, offset, n - offset, AudioTrack.WRITE_BLOCKING)
                        check(wrote > 0)
                        offset += wrote
                    }
                    val heard = track.playbackHeadPosition
                    if (s.pulse && wave.pulseFrame > lastPulse && heard >= wave.pulseFrame) {
                        lastPulse = wave.pulseFrame
                        vibrator?.vibrate(VibrationEffect.createOneShot(45, 60))
                    }
                    if (heard / hz != lastSecond) {
                        lastSecond = heard / hz
                        withContext(Dispatchers.Main) { tick(seconds - lastSecond) }
                    }
                }
                ensureActive()
                withTimeout(3000) { while (track.playbackHeadPosition < seconds * hz) delay(15) }
            } finally {
                track.release()
            }
        } finally {
            manager.abandonAudioFocusRequest(focus)
        }
    }
