package app.ultimate.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import app.ultimate.core.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

class BackupTool : Tool {
    override val id = "backup"
    override val title = "Back up and restore"
    override val tagline = "Everything you'd miss, in one locked file"
    override val icon = Icons.Rounded.SettingsBackupRestore
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("One file, your password")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val app = LocalContext.current.applicationContext as UltimateApp; BackupScreen(app.backup, onExit, locked = { app.youLock.locked }, unlock = app.youLock::unlock) }
}

/** Long enough that guessing it from the file is hopeless for anyone without a lot of money, and typed the same twice. */
internal fun problem(a: String, b: String): String? = when { a.length < 8 -> "At least 8 characters"; a != b -> "The two aren't the same yet"; else -> null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupScreen(backup: Backup, onExit: () -> Unit, again: (Context) -> Unit = ::restart, work: kotlin.coroutines.CoroutineContext = Dispatchers.IO, locked: () -> Boolean = { false }, unlock: (Context) -> Unit = {}) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    var has by remember { mutableStateOf<Pair<List<Part>, Long>?>(null) }; LaunchedEffect(Unit) { has = withContext(work) { backup.look() } }
    var busy by remember { mutableStateOf<String?>(null) }; var said by remember { mutableStateOf<String?>(null) }
    var one by remember { mutableStateOf("") }; var two by remember { mutableStateOf("") }; var show by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf<Uri?>(null) }; var key by remember { mutableStateOf("") }; var found by remember { mutableStateOf<BackupInfo?>(null) }; var wrong by remember { mutableStateOf<String?>(null) }
    fun day(t: Long) = DateFormat.getMediumDateFormat(c).format(Date(t)) + ", " + DateFormat.getTimeFormat(c).format(Date(t))

    val make = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> if (u != null) scope.launch {
        busy = "Locking it up\u2026"; said = null; found = null; from = null
        val r = withContext(work) { runCatching { val f = java.io.File(c.cacheDir, "backup.tmp")
            try {
                backup.write(f.outputStream(), one.toCharArray())
                // It only leaves the app once it has been opened again with the same password.
                val i = f.inputStream().use { backup.check(it, one.toCharArray()) }; backup.decline()
                val sent = (c.contentResolver.openOutputStream(u, "w") ?: error("that place can't be written to")).use { o -> f.inputStream().use { it.copyTo(o) } }
                check(sent == f.length()) { "only part of it was written" }; i
            } finally { f.delete() } }.onFailure { runCatching { android.provider.DocumentsContract.deleteDocument(c.contentResolver, u) } } }
        busy = null; r.onSuccess { app.ultimate.orb.Fresh.did(c, "backup"); said = "Saved, after I opened it once to be sure it works. ${it.files} files, ${formatBytes(it.bytes)}. Keep the password: without it nobody can open this, and I can't either."; one = ""; two = "" }.onFailure { said = "It couldn't be saved: ${it.message ?: "something went wrong"}." }
    } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { from = u; found = null; wrong = null; key = "" } }
    fun open() { val u = from ?: return; scope.launch { busy = "Opening it\u2026"; wrong = null
        val r = withContext(work) { runCatching { (c.contentResolver.openInputStream(u) ?: error("That file can't be read.")).use { backup.check(it, key.toCharArray()) } } }
        busy = null; r.onSuccess { found = it; key = "" }.onFailure { wrong = it.message ?: "That file can't be read." } } }
    fun leave() { if (busy == null) { if (found != null) backup.decline(); onExit() } }
    BackHandler { leave() }

    Scaffold(topBar = { TopAppBar(title = { Text("Back up and restore") }, navigationIcon = { IconButton({ leave() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val wide = Modifier.widthIn(max = 620.dp).fillMaxWidth(); val soft = MaterialTheme.colorScheme.onSurfaceVariant
            busy?.let { Card(wide) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(12.dp)) { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth()) } } }
            found?.let { i -> Card(wide) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(8.dp)) {
                Text("From ${i.phone.ifBlank { "a phone" }}", style = MaterialTheme.typography.titleLarge); Text("${day(i.at)} \u00b7 version ${i.version}", color = soft)
                Contents.of(i.parts).forEach { Text("\u2022 ${it.label}") }
                Text("These replace what is on this phone now, and Ultimate starts again. You can undo it afterwards.")
                Button({ if (backup.accept()) again(c) else wrong = "It couldn't be put back." }, Modifier.fillMaxWidth()) { Text("Put it back") }; TextButton({ backup.decline(); found = null; from = null }, Modifier.fillMaxWidth()) { Text("Not now") }
            } } }
            Card(wide) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(10.dp)) {
                Text("Make a backup", style = MaterialTheme.typography.titleLarge)
                has?.let { (parts, size) -> if (parts.isEmpty()) Text("There's nothing to back up yet.", color = soft) else { parts.forEach { Text("\u2022 ${it.label}", color = soft) }; Text("About ${formatBytes(size)}", color = soft) } }
                val hide = if (show) VisualTransformation.None else PasswordVisualTransformation(); val keys = KeyboardOptions(keyboardType = KeyboardType.Password)
                OutlinedTextField(one, { one = it }, Modifier.fillMaxWidth(), label = { Text("Choose a password") }, singleLine = true, visualTransformation = hide, keyboardOptions = keys)
                OutlinedTextField(two, { two = it }, Modifier.fillMaxWidth(), label = { Text("The same again") }, singleLine = true, visualTransformation = hide, keyboardOptions = keys, supportingText = { if (one.isNotEmpty()) problem(one, two)?.let { Text(it) } })
                TextButton({ show = !show }) { Text(if (show) "Hide it" else "Show what I typed") }
                // Health data goes in too, so a locked You page has to be opened by its owner first.
                if (locked()) Button({ unlock(c) }, Modifier.fillMaxWidth()) { Text("Unlock You first") } else Button({ make.launch("Ultimate ${java.time.LocalDate.now()}.ultbackup") }, Modifier.fillMaxWidth(), enabled = busy == null && problem(one, two) == null && has?.first?.isNotEmpty() == true) { Text("Save it somewhere") }
                said?.let { Text(it) }
                Text("You pick where it goes. On this phone only, it's lost with the phone, so a computer or your own cloud is better.", color = soft)
            } }
            Card(wide) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(10.dp)) {
                Text("Put one back", style = MaterialTheme.typography.titleLarge); Text("On a new phone, or after starting over.", color = soft)
                if (from != null && found == null) {
                    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("Its password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), isError = wrong != null)
                    Button(::open, Modifier.fillMaxWidth(), enabled = busy == null && key.isNotEmpty()) { Text("Open it") }
                }
                wrong?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton({ pick.launch(arrayOf("*/*")) }, enabled = busy == null) { Text(if (from == null) "Choose the file" else "Choose another file") }
            } }
            var undo by remember { mutableStateOf(backup.undoable) }
            undo?.let { u -> Card(wide) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(8.dp)) {
                Text("Undo the last one", style = MaterialTheme.typography.titleLarge); Text("Goes back to how this phone was on ${day(u.at)}.", color = soft)
                Button({ if (backup.undo()) again(c) }, Modifier.fillMaxWidth(), enabled = busy == null) { Text("Undo it") }; TextButton({ backup.forgetUndo(); undo = null }) { Text("I don't need it anymore") }
            } } }
            Text("Not in it: your mood journal (it's locked to this phone, but the You page can export it), the lock on You, links to your other phones, SSH keys, Discord links and AI keys, kept notifications, chat and voice models, 3D scans, and your photos, videos and recordings themselves.", wide, color = soft, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Starts the app afresh, so nothing old is still in memory when the backup goes in. */
private fun restart(c: Context) {
    c.startActivity(Intent.makeRestartActivityTask(android.content.ComponentName(c, MainActivity::class.java))); Runtime.getRuntime().exit(0)
}
