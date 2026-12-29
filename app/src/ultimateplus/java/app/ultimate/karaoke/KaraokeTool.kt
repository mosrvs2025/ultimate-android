package app.ultimate.karaoke

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MicExternalOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.UltimateApp
import app.ultimate.ai.ModelUse
import app.ultimate.alfie.GetRow
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.AudioEntry
import app.ultimate.audio.engine.AudioProbe
import app.ultimate.audio.model.OutFormat
import app.ultimate.audio.model.PcmMixer
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.orSay
import app.ultimate.orb.Fresh
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Takes the voice out of a song, or the music away from a voice, on this phone. */
class KaraokeTool : Tool {
    override val id = "karaoke"
    override val title = "Karaoke"
    override val tagline = "Take the voice out of any song and sing it yourself, or keep only the voice"
    override val icon = Icons.Rounded.MicExternalOn
    override val acceptedMimePrefixes = listOf("audio/")
    override val headline = MutableStateFlow("You sing, the band stays")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val c = LocalContext.current; LaunchedEffect(launch) { if (!launch.consumed) { launch.consumed = true; launch.uris.firstOrNull()?.let { Band.open(c, it) } } }; KaraokeApp(onExit) }
}

/** Two channels of 16-bit sound at 44.1 kHz in a file. */
internal class Tape(val file: File) : AutoCloseable { private val raf = RandomAccessFile(file, "r"); val frames = file.length() / 4; private var b = ByteArray(0)
    /** Silence outside the song. */
    @Synchronized fun read(from: Long, n: Int, into: ShortArray) { val a = from.coerceIn(0, frames); val e = (from + n).coerceIn(a, frames); val k = (e - a).toInt(); val skip = (a - from).toInt().coerceIn(0, n); into.fill(0, 0, n * 2)
        if (k > 0) { if (b.size < k * 4) b = ByteArray(k * 4); raf.seek(a * 4); raf.readFully(b, 0, k * 4); ByteBuffer.wrap(b, 0, k * 4).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(into, skip * 2, k * 2) } }
    override fun close() { runCatching { raf.close() }; file.delete() }
    class Writer(val file: File) : AutoCloseable { private val o = BufferedOutputStream(file.outputStream(), 1 shl 16); private var b = ByteArray(0); var frames = 0L; private set
        fun add(x: ShortArray, n: Int) { if (b.size < n * 2) b = ByteArray(n * 2); for (i in 0 until n) { val v = x[i].toInt(); b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte() }; o.write(b, 0, n * 2); frames += n / 2 }
        override fun close() = o.close() }
}

/** The song that is open. It goes on being split when you look at something else. */
internal object Band { private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private var job: Job? = null; const val LONGEST = 30 * 60_000L
    sealed interface At { data object None : At; data class Busy(val what: String, val part: Float) : At; data class Broke(val why: String) : At; class Open(val name: String, val song: Tape, val voice: Tape, val wave: List<Float>, val voiced: List<Float>) : At { val ms get() = song.frames * 1000 / Splitter.RATE } }
    var at by mutableStateOf<At>(At.None); var saving by mutableStateOf<Float?>(null); private set; var note by mutableStateOf<String?>(null); var saved by mutableStateOf<Uri?>(null)
    private fun dir(c: Context) = File(c.cacheDir, "karaoke").apply { mkdirs() }

    fun open(c: Context, uri: Uri, parts: () -> Parts = { ModelUse.mark(c, "karaoke"); SpleeterParts(VoiceFile.file(c), MusicFile.file(c)) }) { val app = c.applicationContext; val before = job; close(); at = At.Busy("Listening to the song", 0f)
        job = scope.launch { before?.join(); val d = dir(app); d.listFiles()?.forEach { it.delete() }; var song: Tape? = null; var voice: Tape? = null
            try { val p = AudioProbe.probe(app, uri); val src = p.audio ?: throw IOException("There is no sound I can read in that file."); if (src.durationMs > LONGEST) throw IOException("That is longer than half an hour. Cut it shorter first.")
                if (d.usableSpace < src.durationMs * 360 + 100_000_000) throw IOException("There isn't enough space on the phone to take it apart.")
                val f = File(d, "song"); Tape.Writer(f).use { w -> var mix: PcmMixer? = null; var from = 0 to 0
                    AudioConverter(app).decodeAll(uri, src, { x -> at = At.Busy("Listening to the song", x * 0.2f) }) { pcm, n, r, ch -> if (mix == null || from != r to ch) { mix = PcmMixer(ch, 2, r, Splitter.RATE); from = r to ch }; val (s, k) = mix!!.process(pcm, n); w.add(s, k) } }
                val s = Tape(f).also { song = it }; if (s.frames == 0L) throw IOException("There is no sound in that file.")
                val g = File(d, "voice"); val whole = Tape.Writer(g).use { w -> parts().use { m -> Splitter.voice(s.frames, m, s::read, w::add) { x -> at = At.Busy("Taking the voice out", 0.2f + 0.8f * x); isActive } } }
                if (!whole) throw CancellationException(); val v = Tape(g).also { voice = it }; val done = At.Open(p.name.substringBeforeLast('.'), s, v, wave(s), wave(v)); withContext(Dispatchers.Main) { if (isActive) { at = done; song = null; voice = null; Fresh.did(app, "karaoke") } }
            } catch (e: CancellationException) { throw e } catch (e: OutOfMemoryError) { at = At.Broke("The phone ran out of memory. Close some apps and try again.") } catch (e: Throwable) { at = At.Broke(if (e is IOException) e.message ?: "I couldn't read it." else "That didn't work. Is it a song this phone can play?") }
            finally { song?.close(); voice?.close() } } }
    fun close() { job?.cancel(); (at as? At.Open)?.let { it.song.close(); it.voice.close() }; at = At.None; note = null; saved = null }

    internal fun wave(t: Tape, n: Int = 72): List<Float> { val b = ShortArray(1024); return List(n) { i -> val a = t.frames * i / n; val len = t.frames / n; var top = 0; for (k in 0 until 8) { t.read(a + len * k / 8, 512, b); for (j in b) top = max(top, abs(j.toInt())) }; top / 32768f } }

    /** Saves what the slider says, or the two halves apart. */
    fun save(c: Context, x: Float?) { val o = at as? At.Open ?: return; if (saving != null) return; saving = 0f; note = null; val app = c.applicationContext as UltimateApp
        scope.launch { try { val all = if (x != null) listOf(x) else listOf(0f, 1f); var last: Uri? = null
                all.forEachIndexed { i, y -> val name = AudioConverter.baseName(o.name) + when { y < 0.02f -> " (music)"; y > 0.98f -> " (voice)"; else -> " (mix)" }; val song = ShortArray(8192); val voice = ShortArray(8192); val out = ShortArray(8192)
                    val r = AudioConverter(app).savePcm(name, OutFormat.M4a, 256, -1, Splitter.RATE, 2, o.song.frames, { p -> saving = (i + p) / all.size }) { emit -> var pos = 0L; while (pos < o.song.frames) { kotlinx.coroutines.yield(); val n = min(4096L, o.song.frames - pos).toInt(); o.song.read(pos, n, song); o.voice.read(pos, n, voice); Fader.mix(song, voice, n * 2, y, out); emit(out, n * 2); pos += n } }
                    app.audioStore.add(AudioEntry(UUID.randomUUID().toString(), System.currentTimeMillis(), o.name, r.displayName, r.uri.toString(), r.bytes, r.durationMs, r.format, r.bitrate, r.sampleRate, r.channels, r.peaks, edited = true)); last = r.uri }
                saved = last; note = if (x == null) "Saved both in Music, in the folder Ultimate" else "Saved in Music, in the folder Ultimate"
            } catch (e: Throwable) { note = "I couldn't save it. ${e.message.orEmpty().take(90)}" } finally { saving = null } } }
}

/** Plays both halves together. Moving the slider is heard at once. */
internal class Duo(private val o: Band.At.Open) { @Volatile var x = 0f; @Volatile private var run = 0; var playing by mutableStateOf(false); private set; @Volatile private var pos = 0L; @Volatile private var track: AudioTrack? = null; @Volatile private var began = 0L
    val at: Float get() { val t = track; val f = if (playing && t != null) began + (runCatching { t.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)) else pos; return (f.toFloat() / o.song.frames).coerceIn(0f, 1f) }
    fun play() { if (playing) return; val me = ++run; playing = true; if (pos >= o.song.frames) pos = 0; began = pos
        thread(name = "karaoke") { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO); val s = ShortArray(1764); val v = ShortArray(1764); val out = ShortArray(1764); var p = began; var t: AudioTrack? = null
            try { t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(Splitter.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(max(AudioTrack.getMinBufferSize(Splitter.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), 17_640)).setTransferMode(AudioTrack.MODE_STREAM).build(); track = t; t.play()
                while (run == me && p < o.song.frames) { val n = min(882L, o.song.frames - p).toInt(); o.song.read(p, n, s); o.voice.read(p, n, v); Fader.mix(s, v, n * 2, x, out); if (t.write(out, 0, n * 2) < 0) break; p += n }
                while (run == me && (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL) < p - began) Thread.sleep(10)
            } catch (_: Exception) { } finally { if (run == me) { pos = p; playing = false; track = null }; runCatching { t?.pause(); t?.flush(); t?.release() } } } }
    fun pause() { if (!playing) return; pos = (at * o.song.frames).toLong(); run++; playing = false; track = null }
    fun go(to: Float) { val was = playing; pause(); pos = (to.coerceIn(0f, 1f) * o.song.frames).toLong(); if (was) play() } }

@Composable
internal fun KaraokeApp(onExit: () -> Unit) { val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val at = Band.at; var ready by remember { mutableStateOf(VoiceFile.ready(c) && MusicFile.ready(c)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) Band.open(c, u) }
    fun back() { if (at is Band.At.None) onExit() else Band.close() }; BackHandler { back() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text((at as? Band.At.Open)?.name ?: "Karaoke", color = ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        when (at) {
            is Band.At.Open -> SongPage(at)
            is Band.At.Busy -> Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) { Text(at.what, color = ink, fontSize = 20.sp); Spacer(Modifier.height(16.dp)); LinearProgressIndicator({ at.part }, Modifier.fillMaxWidth(0.8f)); Spacer(Modifier.height(16.dp)); Text("It all happens on this phone. You can do something else meanwhile.", color = dim, fontSize = 14.sp, textAlign = TextAlign.Center); OutlinedButton({ Band.close() }) { Text("Stop") } }
            else -> { Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Pick a song. The voice and the music come apart, and you decide how much of each you hear.", color = dim, fontSize = 16.sp); (at as? Band.At.Broke)?.let { Text(it.why, color = ink, fontSize = 16.sp) }
                    GetRow("What takes a song apart", listOf(VoiceFile, MusicFile), "On this phone. Songs never leave it.", "A 39 MB download, once. After that it works without internet, and songs never leave your phone.") { ready = it } }
                Button({ pick.launch(arrayOf("audio/*", "video/*")) }, Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = ready) { Text("Pick a song") } } } } }

@Composable
internal fun ColumnScope.SongPage(o: Band.At.Open, start: Float = 0f) { val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val main = MaterialTheme.colorScheme.primary; val other = MaterialTheme.colorScheme.tertiary
    val duo = remember(o) { Duo(o) }; var x by remember(o) { mutableFloatStateOf(start) }; SideEffect { duo.x = x }; var at by remember(o) { mutableFloatStateOf(0f) }; var drag by remember(o) { mutableStateOf<Float?>(null) }
    LaunchedEffect(duo.playing) { while (duo.playing) { withFrameMillis { }; at = duo.at }; at = duo.at }; DisposableEffect(o) { onDispose { duo.pause() } }; LifecycleEventEffect(Lifecycle.Event.ON_STOP) { duo.pause() }
    val here = drag ?: at; val time = { p: Float -> (o.ms * p / 1000).toInt().let { "%d:%02d".format(it / 60, it % 60) } }
    Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
        // The music above, the voice below, each as strong as you hear it.
        Canvas(Modifier.fillMaxWidth().height(200.dp).semantics { contentDescription = "The music above, the voice below" }) { val w = size.width / o.wave.size; val mid = size.height / 2; fun bar(i: Int, v: Float, up: Boolean, color: Color, a: Float) { val h = max(3.dp.toPx(), v * mid * 0.92f); drawRoundRect(color.copy(alpha = a * (if (i / o.wave.size.toFloat() <= here) 1f else 0.4f)), Offset(i * w + w * 0.18f, if (up) mid - 2.dp.toPx() - h else mid + 2.dp.toPx()), Size(w * 0.64f, h), CornerRadius(w)) }
            for (i in o.wave.indices) { bar(i, o.wave[i], true, main, 0.15f + 0.85f * Fader.music(x)); bar(i, o.voiced[i], false, other, 0.15f + 0.85f * Fader.voice(x)) } }
        Slider(here, { drag = it }, Modifier.semantics { contentDescription = "Place in the song" }, onValueChangeFinished = { drag?.let { duo.go(it); at = it }; drag = null })
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(time(here), color = dim, fontSize = 13.sp); Text(time(1f), color = dim, fontSize = 13.sp) }
        Button({ if (duo.playing) duo.pause() else duo.play() }) { Icon(if (duo.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text(if (duo.playing) "Pause" else "Play") } }
    Text(Fader.word(x), color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
    Slider(x, { x = if (abs(it - 0.5f) < 0.03f) 0.5f else it }, Modifier.semantics { contentDescription = "Music or voice" }); Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text("Music", color = dim, fontSize = 13.sp); Text("Voice", color = dim, fontSize = 13.sp) }
    Band.saving?.let { p -> LinearProgressIndicator({ p }, Modifier.fillMaxWidth()) }; Band.note?.let { Text(it, color = ink, fontSize = 14.sp) }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ Band.save(c, x) }, Modifier.weight(1f), enabled = Band.saving == null && abs(x - 0.5f) > 0.02f) { Text("Save this") }
        val u = Band.saved; if (u != null && Band.saving == null) OutlinedButton({ runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = ClipData.newRawUri("", u) }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(c) }, Modifier.weight(1f)) { Text("Share") } else OutlinedButton({ Band.save(c, null) }, Modifier.weight(1f), enabled = Band.saving == null) { Text("Save both apart") } } }
