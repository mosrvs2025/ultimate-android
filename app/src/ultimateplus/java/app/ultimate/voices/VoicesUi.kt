package app.ultimate.voices

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.ultimate.ai.ModelUse
import app.ultimate.alfie.GetRow
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.AudioProbe
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.orb.Fresh
import app.ultimate.speech.TranscriptDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What was heard in one recording, so another number of people is an instant away. Only in memory. */
internal class Listened(val heard: List<Heard>, val samples: Long)

internal object Listener {
    private const val BLOCK_MS = 5 * 60_000L

    /** Goes through a recording five minutes at a time, so its length doesn't matter for memory. */
    suspend fun listen(read: suspend (fromMs: Long, toMs: Long) -> ShortArray, durationMs: Long, h: Hearing, on: (Float) -> Unit): Listened = withContext(Dispatchers.Default) {
        val samples = durationMs * Voices.RATE / 1000; val n = Voices.pieces(samples); val out = ArrayList<Heard>(); val per = (BLOCK_MS / 5000).toInt(); var p = 0
        while (p < n) {
            val from = p * 5000L; val x = read(from, min(durationMs, from + BLOCK_MS + 5000)); val last = min(n, p + per)
            for (q in p until last) {
                ensureActive()
                val o = (q - p) * Voices.STEP; val ten = FloatArray(Voices.TEN) { val i = o + it; if (i < x.size) x[i] / 32768f else 0f }
                out += Voices.hear(h, q, ten); on((q + 1f) / n)
            }
            p = last
        }
        Listened(out, samples)
    }

    private fun min(a: Long, b: Long) = kotlin.math.min(a, b)
    private fun min(a: Int, b: Int) = kotlin.math.min(a, b)
}

/** Fills in who said each line, by listening for which voices are the same. They are Speaker 1, 2, 3 until the person names them. */
@Composable
fun VoicesRow(doc: TranscriptDoc, onDoc: (TranscriptDoc) -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var ready by remember { mutableStateOf(TurnsFile.ready(c) && SoundFile.ready(c)) }
    var asked by remember { mutableStateOf(false) }
    var part by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var got by remember(doc.uri) { mutableStateOf<Listened?>(null) }
    var before by remember(doc.uri) { mutableStateOf<TranscriptDoc?>(null) }
    var people by remember(doc.uri) { mutableIntStateOf(0) }
    var said by remember(doc.uri) { mutableStateOf<String?>(null) }
    val now by rememberUpdatedState(doc)

    suspend fun apply(l: Listened, n: Int) {
        val d = now
        val next = withContext(Dispatchers.Default) { Voices.turns(l.heard, Voices.group(l.heard, n), l.samples).let { t -> if (t.isEmpty()) null else Voices.write(d, t) } }
        if (next == null) { said = "No voices were found clearly enough."; return }
        if (before == null) before = d
        said = if (next.speakers.size == 1) "It sounds like one person." else "${next.speakers.size} voices found. Tap a name to say who it is."
        onDoc(next); Fresh.did(c, "voices")
    }

    fun go() {
        part = 0f; said = null
        job = scope.launch {
            try {
                val uri = Uri.parse(doc.uri); val source = withContext(Dispatchers.IO) { AudioProbe.probe(c, uri).audio } ?: error("This file has no sound.")
                val conv = AudioConverter(c)
                val l = withContext(Dispatchers.Default) {
                    ModelUse.mark(c, "voices"); OnnxHearing(TurnsFile.file(c), SoundFile.file(c)).use { h -> Listener.listen({ a, b -> conv.speechPcm(uri, source, a, b) }, source.durationMs, h) { part = it } }
                }
                got = l; apply(l, people)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { said = e.message ?: "That didn't work." } finally { part = null; job = null }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val p = part
        when {
            p != null -> { Text("Telling the voices apart… ${(p * 100).toInt()}%", style = MaterialTheme.typography.bodySmall); LinearProgressIndicator({ p }, Modifier.fillMaxWidth()); TextButton({ job?.cancel() }) { Text("Stop") } }
            !ready && asked -> GetRow("Tell voices apart", listOf(TurnsFile, SoundFile), "Ready.", "A 33 MB download, once. After that it works without internet, and recordings never leave your phone.") { ready = it }
            got == null -> OutlinedButton({ if (ready) go() else asked = true }) { Text("Find who said what") }
        }
        got?.takeIf { p == null }?.let { l ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("People:", style = MaterialTheme.typography.bodySmall, color = dim)
                (listOf(0) + (1..6)).forEach { n -> FilterChip(people == n, { people = n; scope.launch { apply(l, n) } }, { Text(if (n == 0) "Work it out" else "$n") }) }
            }
        }
        said?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        before?.let { b -> if (p == null) TextButton({ onDoc(now.copy(speakers = b.speakers, lines = if (b.lines.size == now.lines.size) now.lines.mapIndexed { i, l -> l.copy(speaker = b.lines[i].speaker) } else b.lines)); before = null; said = null; got = null; people = 0 }) { Text("Undo the names") } }
    }
}

/** What the page says about speakers in this edition. */
const val VOICES_NOTE = "Voices can be told apart by how they sound, but Ultimate never knows who someone is: names are yours to give. It can be wrong, above all when people talk at once."
