package app.ultimate.sessions

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.health.LiveHeart
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Fresh
import app.ultimate.orb.Mood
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

internal data class Setting(val hz: Int, val gap: Int, val tide: Boolean, val adapt: Boolean, val pulse: Boolean) {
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
    val full = remember { mutableFloatStateOf(0f) }
    var bpm by remember { mutableIntStateOf(recent()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var note by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { job?.cancel() }
    }
    LaunchedEffect(Unit) { while (isActive) { bpm = recent(); delay(1000) } }
    SessionFace(setting, { setting = it }, minutes, { minutes = it }, job != null, remaining, { full.floatValue }, bpm, note, liked != null, rate, vibrator != null,
        onBack = { job?.cancel(); exit() },
        onKeep = { yes ->
            if (yes) { liked = setting; c.getSharedPreferences("session-taste", Context.MODE_PRIVATE).edit().putString("liked", setting.encode()).apply() }
            rate = false },
        onForget = { c.getSharedPreferences("session-taste", Context.MODE_PRIVATE).edit().remove("liked").apply(); liked = null },
        onGo = {
            if (job != null) job?.cancel() else {
                Fresh.did(c, "sessions")
                remaining = minutes * 60; note = ""; rate = false
                job = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        play(c, setting, minutes * 60, vibrator, { full.floatValue = it }) { remaining = it }
                        note = "That was it"
                        rate = true
                    } catch (cancel: CancellationException) {
                        note = "Stopped"
                        throw cancel
                    } catch (_: Exception) {
                        note = "The sound didn't start. Check your headphones and try again."
                    } finally { job = null; full.floatValue = 0f }
                }
                job?.start()
            }
        })
}

/** Alfie breathes with the tone. What most people never touch is behind Fine tune. */
@Composable internal fun SessionFace(s: Setting, onSet: (Setting) -> Unit, minutes: Int, onMinutes: (Int) -> Unit, on: Boolean, left: Int, full: () -> Float, bpm: Int, note: String, saved: Boolean, rate: Boolean, buzz: Boolean, onBack: () -> Unit, onKeep: (Boolean) -> Unit, onForget: () -> Unit, onGo: () -> Unit) {
    val c = LocalContext.current; val dim = MaterialTheme.colorScheme.onSurfaceVariant; var tune by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Sound sessions", style = MaterialTheme.typography.titleLarge) }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(if (on) 380.dp else 250.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { val f = full(); val r = size.minDimension / 2 * (0.58f + 0.4f * f); drawCircle(Brush.radialGradient(listOf(Calm.copy(alpha = 0.18f + 0.3f * f), Color.Transparent), radius = r), r)
                    for (i in 0..2) drawCircle(Calm.copy(alpha = (0.7f - i * 0.22f) * (0.35f + 0.65f * f)), r * (1f - i * 0.12f * f), style = Stroke((3f - i * 0.7f).dp.toPx())) }
                BuddyFace(Buddy.look(c), if (on) Mood.Sleepy else Mood.Calm, Modifier.size(130.dp).graphicsLayer { val k = 0.94f + 0.14f * full(); scaleX = k; scaleY = k }) }
            if (on) { Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.headlineMedium)
                Text(if (!s.adapt) "Breathe with him" else if (bpm > 0) "Following your pulse, $bpm" else "Waiting for your watch, steady until then", color = dim) }
            else { if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.titleMedium)
                if (rate) { Text("Use this sound again next time?", color = dim); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ onKeep(true) }) { Text("Yes, keep it") }; TextButton({ onKeep(false) }) { Text("No") } } }
                else Text("Put on stereo headphones, turned down low, and breathe with him.", color = dim, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (m in listOf(1, 5, 10, 20)) FilterChip(minutes == m, { onMinutes(m) }, { Text("$m min") }) }
                Option("Follow my pulse", s.adapt) { onSet(s.copy(adapt = it)) }
                if (s.adapt) Text("Turn on Share heart rate on your watch. It only changes how fast the sound swells, and nothing is kept.", Modifier.fillMaxWidth(), color = dim, style = MaterialTheme.typography.bodySmall)
                TextButton({ tune = !tune }) { Text(if (tune) "Less" else "Fine tune") }
                if (tune) { Text("Tone, ${s.hz} hertz", Modifier.fillMaxWidth()); Slider(s.hz.toFloat(), { onSet(s.copy(hz = it.roundToInt())) }, valueRange = 100f..400f)
                    Text("Your right ear hears ${s.gap} hertz more", Modifier.fillMaxWidth()); Slider(s.gap.toFloat(), { onSet(s.copy(gap = it.roundToInt())) }, valueRange = 1f..20f, steps = 18)
                    Option("A low tone that drifts", s.tide) { onSet(s.copy(tide = it)) }
                    if (buzz) Option("A soft buzz with each swell", s.pulse) { onSet(s.copy(pulse = it)) }
                    if (saved) TextButton(onForget) { Text("Forget the sound I kept") } } } }
        Button(onGo, Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text(if (on) "Stop" else "Start") }
    }
}

private val Calm = Color(0xFF8FB8FF)

@Composable private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, change)
    }
}

private suspend fun play(c: Context, s: Setting, seconds: Int, vibrator: Vibrator?, swell: (Float) -> Unit, tick: (Int) -> Unit) =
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
                    swell(wave.full().toFloat())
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
