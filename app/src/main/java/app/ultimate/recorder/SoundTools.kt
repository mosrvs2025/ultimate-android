package app.ultimate.recorder

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What can be done to a recording's sound, each making a new file and leaving the original as it is: take out long silences or wind and noise here,
 * look at its spectrogram, or open it in Video to audio for speed, loudness (normalise), fades, filters and other formats.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoundTools(m: RecorderManager, rec: Recording, positionMs: Long) {
    val context = LocalContext.current
    val ult = context.applicationContext as UltimateApp
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<Float?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var spectro by remember(rec.uri) { mutableStateOf<Pair<Long, ImageBitmap>?>(null) }
    var drawing by remember { mutableStateOf(false) }
    val cleaning by m.cleaning.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Sound", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton({
                busy = 0f; note = null
                scope.launch {
                    m.removeSilences(rec) { busy = it }
                        .onSuccess { (r, saved) -> note = "Saved “${r.name}”, ${formatDuration(saved)} shorter. The original is unchanged." }
                        .onFailure { note = it.message }
                    busy = null
                }
            }, enabled = busy == null) { Text("Take out silences") }
            if (app.ultimate.audio.engine.HushNets.able()) OutlinedButton({
                note = null
                m.clean(rec) { r -> note = r.fold({ "Saved “${it.name}” without the wind and noise. The original is unchanged." }, { "Couldn't clean it: ${it.message}" }) }
            }, enabled = cleaning == null) { Text(if (cleaning?.first == rec.uri) "Cleaning…" else "Take out wind and noise") }
            OutlinedButton({
                drawing = true; note = null
                scope.launch {
                    val from = (positionMs - 15_000).coerceAtLeast(0)
                    spectro = runCatching { from to spectrogram(context, rec.uri, from, from + 30_000) }.onFailure { note = "Couldn't draw the spectrogram: ${it.message}" }.getOrNull()
                    drawing = false
                }
            }, enabled = !drawing) { Text(if (drawing) "Drawing…" else if (spectro == null) "Spectrogram" else "Spectrogram here") }
            ult.tools.firstOrNull { it.id == "audio" }?.let { audio ->
                OutlinedButton({ ult.shell.open(audio, ToolLaunch(uris = listOf(Uri.parse(rec.uri)))) }) { Text("Speed, loudness, format…") }
            }
        }
        (cleaning?.takeIf { it.first == rec.uri }?.second ?: busy)?.let { p -> LinearProgressIndicator({ p }, Modifier.fillMaxWidth()) }
        spectro?.let { (from, img) ->
            Image(img, "Spectrogram from ${formatDuration(from)}: low pitches at the bottom, high at the top, louder is brighter", Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillBounds)
            Text("${formatDuration(from)} to ${formatDuration(from + 30_000)} · 0 to 8 kHz, louder is brighter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** 30 seconds of the recording as a picture: time across, pitch up, loudness as brightness (dark blue through teal to white). */
private suspend fun spectrogram(context: android.content.Context, uri: String, fromMs: Long, toMs: Long): ImageBitmap = withContext(Dispatchers.Default) {
    val u = Uri.parse(uri)
    val source = app.ultimate.audio.engine.AudioProbe.probe(context, u).audio ?: error("no sound")
    val pcm = app.ultimate.audio.engine.AudioConverter(context).speechPcm(u, source, fromMs, minOf(toMs, source.durationMs), maxMs = toMs - fromMs + 1_000)
    val frames = Spectro.compute(pcm)
    if (frames.isEmpty()) error("too short")
    val w = frames.size; val h = frames[0].size
    val px = IntArray(w * h)
    for (x in 0 until w) for (b in 0 until h) {
        val v = ((frames[x][b] + 90f) / 80f).coerceIn(0f, 1f)
        val r = (v * v * 255).toInt(); val g = (v * 230 + 20).toInt().coerceAtMost(255); val bl = (90 + v * 165).toInt().coerceAtMost(255)
        px[(h - 1 - b) * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }
    Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}
