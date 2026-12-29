package app.ultimate.recorder

import app.ultimate.core.glassFill
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ultimate.speech.ConversationNotes
import app.ultimate.speech.TranscriptCompare
import app.ultimate.speech.TranscriptDoc
import app.ultimate.speech.TranscriptExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Notes about a conversation, picked out of its transcript on the phone: chapters, key points, questions, decisions, things to do and
 * quotes. None of it is written by a model: each note is a line that was said, with its time, and a tap plays it. Below, ask a
 * question and get the lines that answer it, or check another app's transcript against this one.
 */
@Composable
fun NotesPanel(d: TranscriptDoc, onSeek: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val notes = remember(d) { ConversationNotes.build(d) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }) {
            Text("Notes", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(if (open) "Hide" else "${notes.chapters.size} ${if (notes.chapters.size == 1) "part" else "parts"} · ${notes.actions.size} to do · ${notes.questions.size} ${if (notes.questions.size == 1) "question" else "questions"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (!open) return@Column
        Text("Picked out of the transcript on the phone. Every note is a line that was said, not a summary written by AI; tap one to hear it and check.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (notes.chapters.size > 1) Section("Parts") { notes.chapters.forEach { c -> NoteRow(c.startMs, c.title, onSeek) } }
        Section("Key points", notes.keyPoints, onSeek)
        Section("To do", notes.actions, onSeek)
        Section("Decisions", notes.decisions, onSeek)
        Section("Questions asked", notes.questions, onSeek)
        Section("Quotes", notes.quotes, onSeek)
        Ask(d, onSeek)
        Compare(d, onSeek)
    }
}

@Composable
private fun Section(title: String, items: List<ConversationNotes.Note>, onSeek: (Long) -> Unit) {
    if (items.isEmpty()) return
    Section(title) { items.forEach { NoteRow(it.startMs, it.text, onSeek) } }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    content()
}

@Composable
private fun NoteRow(ms: Long, text: String, onSeek: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onSeek(ms) }.padding(vertical = 4.dp)) {
        Text(TranscriptExport.clock(ms), Modifier.width(52.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Ask(d: TranscriptDoc, onSeek: (Long) -> Unit) {
    var q by remember { mutableStateOf("") }
    val found = remember(d, q) { if (q.isBlank()) emptyList() else ConversationNotes.ask(d, q) }
    Section("Ask this recording") {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("e.g. When is the deadline?") })
        if (q.isNotBlank() && found.isEmpty()) Text("Nothing said matches that.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        found.forEach { NoteRow(it.startMs, it.text, onSeek) }
        if (found.isNotEmpty()) Text("These are the lines that best match your question, as they were said.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Checks a transcript from elsewhere (SRT, WebVTT or timed text) against this one: where the words or the named speaker differ. */
@Composable
private fun Compare(d: TranscriptDoc, onSeek: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<List<TranscriptCompare.Difference>?>(null) }
    var cues by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            val parsed = text?.let { TranscriptCompare.parse(it) }.orEmpty()
            if (parsed.isEmpty()) { note = "That file has no timed lines. Use an SRT or WebVTT file, or text with [m:ss] times."; result = null }
            else { cues = parsed.size; result = TranscriptCompare.compare(d, parsed); note = null }
        }
    }
    Section("Check another transcript") {
        Text("Open a transcript made elsewhere (another app or an AI service) to see where its words or speakers differ from this one. Neither is assumed right: listen to check.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton({ pick.launch("*/*") }) { Text("Open a transcript file") }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        result?.let { diffs ->
            val speakers = diffs.count { it.speakerDiffers }
            Text("$cues lines compared: ${diffs.size} differ" + (if (speakers > 0) ", $speakers with a different speaker" else "") + ".", style = MaterialTheme.typography.bodySmall)
            diffs.take(100).forEach { x ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onSeek(x.startMs) }.padding(vertical = 4.dp)) {
                    Text(TranscriptExport.clock(x.startMs) + (if (x.speakerDiffers) " · they say ${x.theirs.speaker}, here ${x.ourSpeaker}" else "") + " · ${(x.wordMatch * 100).toInt()}% same words",
                        style = MaterialTheme.typography.labelSmall, color = if (x.speakerDiffers) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Theirs: " + x.theirs.text, style = MaterialTheme.typography.bodySmall)
                    Text("Here: " + x.ours.joinToString(" ") { d.lines[it].text }.ifEmpty { "(nothing heard here)" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (diffs.size > 100) Text("…and ${diffs.size - 100} more differences, from ${TranscriptExport.clock(diffs[100].startMs)} on.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
