package app.ultimate.insights

import app.ultimate.core.glassFill
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.UltimateApp
import app.ultimate.checkup.engine.Collector
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.ultimate.core.GooeySwitch
import app.ultimate.BuildConfig
import app.ultimate.alfie.LocalChat
import app.ultimate.orb.Called
import app.ultimate.orb.Fresh

/** Builds the usage report: pick what goes in, add notes, preview it, then share, save or copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsSheet(app: UltimateApp, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var includeApps by rememberSaveable { mutableStateOf(true) }
    var notes by rememberSaveable { mutableStateOf("") }
    var usage by remember { mutableStateOf(Collector(app).hasUsageAccess()) }
    var text by remember { mutableStateOf<String?>(null) }
    var words by rememberSaveable { mutableStateOf(false) }; var checks by remember { mutableStateOf<List<AlfieCheck>>(emptyList()) }; var testing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope(); val brain = remember { if (BuildConfig.HAS_ORB) LocalChat.engine?.takeIf { it.ready(context) } else null }
    val turns by AlfieLog.turns.collectAsState(); LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AlfieLog.load(context) } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { usage = Collector(app).hasUsageAccess() }
    // Rebuild a moment after the last change, so typing notes does not rescan the phone on every key.
    LaunchedEffect(includeApps, notes, usage, words, checks, turns) {
        delay(if (text == null) 0 else 400)
        text = InsightsReport.markdown(InsightsCollector.collect(app, includeApps, notes, words, checks))
    }
    val full = text?.let { InsightsReport.PROMPT + "\n\n" + it }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Help shape Ultimate", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "A report of which tools you use, any crashes, how Alfie does, and the other apps on your phone. Give it to Claude to plan what to build next. Nothing leaves your phone unless you share it.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (brain != null) {
                Button({ testing = 0 to 0; Fresh.did(context, "report"); scope.launch { try { checks = brain.checkup(context) { a, b -> testing = a to b } } finally { testing = null } } }, Modifier.fillMaxWidth(), enabled = testing == null) {
                    Text(testing?.let { (a, b) -> if (a == 0) "Waking ${Called.now} up" else "Question $a of $b" } ?: if (checks.isEmpty()) "Test ${Called.now} on this phone" else "Test again") }
                Text(if (checks.isEmpty()) "Six made-up questions, about a minute or two. It shows how fast he is here and what he gets wrong." else "${checks.count { it.ok != false }} of ${checks.size} went well. The times are in the report below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val last = turns.filter { it.heard.isNotBlank() }.takeLast(5).reversed()
            if (last.isNotEmpty()) {
                Text("Did one of these go wrong? Tap it.", fontWeight = FontWeight.Medium)
                last.forEach { t -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = if (t.wrong) "It was fine" else "It went wrong") { AlfieLog.wrong(context, t.at, !t.wrong) }.padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("\u201c${t.heard}\u201d", maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Text("He took it for ${t.took}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (t.wrong) Text("Went wrong", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error) } }
            }
            if (turns.any { it.heard.isNotBlank() }) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Include what I said to ${Called.now}"); Text("Your words and the answers. It helps most, but it can be private, so read it first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                GooeySwitch(words, { words = it })
            }
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("What do you wish Ultimate did?") }, minLines = 2, maxLines = 6)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Include my other apps")
                    Text("Names and categories, to find apps Ultimate could replace", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GooeySwitch(includeApps, { includeApps = it })
            }
            AnimatedVisibility(includeApps && !usage) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Allow usage access to add how much you use each app.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    TextButton({ context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) { Text("Allow") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ full?.let { copy(context, it) } }, Modifier.weight(1f), enabled = full != null) { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Copy") }
                OutlinedButton({ full?.let { save(context, it)?.let { Toast.makeText(context, "Saved to Downloads/Ultimate", Toast.LENGTH_SHORT).show() } } }, Modifier.weight(1f), enabled = full != null) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Save") }
                Button({ full?.let { share(context, it) } }, Modifier.weight(1f), enabled = full != null) { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Share") }
            }
            Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).glassFill(MaterialTheme.colorScheme.surfaceVariant).verticalScroll(rememberScrollState()).padding(12.dp)) {
                val t = text
                if (t == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else SelectionContainer { Text(t, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
            }
            if (full != null) Text("About ${full.length / 4} tokens", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultimate report", text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

/** Writes the report to Downloads/Ultimate as Markdown and returns its uri. */
private fun save(context: Context, text: String): Uri? = runCatching {
    val name = "ultimate-report-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())}.md"
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "text/markdown")
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/Ultimate")
    }
    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
    context.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
    uri
}.getOrNull()

/** Shares the report as a .md file (with the text too, for apps that only take text). */
private fun share(context: Context, text: String) {
    val uri = save(context, text)
    val send = Intent(Intent.ACTION_SEND).setType("text/markdown").putExtra(Intent.EXTRA_SUBJECT, "Ultimate usage report").putExtra(Intent.EXTRA_TEXT, text)
    if (uri != null) send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share report"))
}
