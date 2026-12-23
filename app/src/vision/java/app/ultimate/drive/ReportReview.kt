package app.ultimate.drive

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.zip.*

@Composable
internal fun ReportReview(t: Trip, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val src = ReviewLog.file(c,t.startMs)
    var log by remember { mutableStateOf<String?>(null) }
    var names by remember { mutableStateOf(emptyList<String>()) }
    var gps by remember { mutableStateOf(false) }
    var wifi by remember { mutableStateOf(false) }
    var plate by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf<ByteArray?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            audio = withContext(Dispatchers.IO) {
                runCatching {
                    val input = c.contentResolver.openInputStream(uri) ?: kotlin.error("Missing")
                    input.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = stream.read(buffer)
                            if (n < 0) break
                            require(out.size()+n <= 5_000_000)
                            out.write(buffer,0,n)
                        }
                        out.toByteArray().also { require(it.isNotEmpty()) }
                    }
                }.getOrNull()
            }
            error = if (audio == null) "Choose a readable audio file under 5 MB." else ""
            busy = false
        }
    }
    LaunchedEffect(t.startMs) {
        names = withContext(Dispatchers.IO) { WifiLog.read(c,t.startMs).map { it.name }.filter { it.isNotBlank() }.distinct() }
        log = withContext(Dispatchers.IO) { runCatching { src.readText() }.getOrDefault("") }
    }
    val data = log.orEmpty()
    val warnings = remember(data) { data.lines().withIndex().filter { it.value.contains("| Warning ·") } }
    val preview = remember(data,gps,wifi,plate,label,audio,names) {
        reportText(data,t.route.takeIf { gps },names.takeIf { wifi }) +
            (if (plate && label.isNotBlank()) "Manual plate $label\n" else "") +
            (audio?.let { "Selected original audio · ${it.size} bytes including metadata\n" } ?: "")
    }
    val chunks = remember(preview) { preview.lines().chunked(40).map { it.joinToString("\n") } }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Button(onClick = close) { Text("Back to trips") }
            Text("Drive report · private until shared",color=Color.White)
            if (data.isEmpty()) Text(if (log == null) "Loading…" else "Diagnostics unavailable for this trip.",color=Color.White)
            else if (warnings.isEmpty()) Text("No reminders or speech requests logged.",color=Color.White)
        }
        if (data.isNotEmpty()) {
            items(warnings) { (index,line) ->
                Text(line,color=Color.White)
                listOf("wrong","right").forEach { vote ->
                    Button(enabled=!busy,onClick = {
                        val updated = data.lines().toMutableList()
                        updated[index] = line.substringBefore(" | rated ") + " | rated $vote"
                        val body = updated.joinToString("\n")
                        scope.launch {
                            busy = true
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val tmp = src.resolveSibling(src.name+".tmp")
                                    tmp.writeText(body)
                                    tmp.renameTo(src)
                                }.getOrDefault(false)
                            }
                            if (ok) log = body else error = "Could not save rating"
                            busy = false
                        }
                    }) { Text("That was $vote") }
                }
            }
            item {
                Text("Optional details · off by default",color=Color.White)
                if (t.route.isEmpty()) Text("Route unavailable",color=Color.White)
                else Button({ gps = !gps }) { Text(if (gps) "Remove exact route" else "Include exact route") }
                if (names.isEmpty()) Text("Wi-Fi names unavailable",color=Color.White)
                else Button({ wifi = !wifi }) { Text(if (wifi) "Remove Wi-Fi names" else "Include Wi-Fi names") }
                Button({ plate = !plate }) { Text(if (plate) "Remove plate" else "Add plate manually") }
                if (plate) OutlinedTextField(label,{ label = it.filter { ch -> ch.isLetterOrDigit() }.take(16) },
                    singleLine=true, colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
                Text("No camera images or automatic plate extraction. Only attach consented audio. Original files may contain private metadata.",color=Color.White)
                val track = audio
                if (track == null) Button({ pick.launch(arrayOf("audio/*")) },enabled=!busy) { Text("Attach audio file") }
                else {
                    Button({ audio = null },enabled=!busy) { Text("Remove audio · ${track.size} bytes") }
                    val player = remember(track) { android.media.MediaPlayer() }
                    DisposableEffect(player) { onDispose { player.release() } }
                    Button({
                        runCatching {
                            player.reset()
                            player.setDataSource(object : android.media.MediaDataSource() {
                                override fun close() = Unit
                                override fun getSize() = track.size.toLong()
                                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                                    if (position !in track.indices.first.toLong() until track.size.toLong()) return -1
                                    val i = position.toInt()
                                    val count = minOf(size,track.size-i)
                                    track.copyInto(buffer,offset,i,i+count)
                                    return count
                                }
                            })
                            player.setOnPreparedListener { it.start() }
                            player.setOnErrorListener { _,_,_ -> error = "Audio preview unavailable"; true }
                            player.prepareAsync()
                        }.onFailure { error = "Audio preview unavailable" }
                    }) { Text("Listen to attachment") }
                }
                Text("File preview",color=Color.Cyan)
                if (error.isNotEmpty()) Text(error,color=Color.Yellow)
                Button(enabled=!busy,onClick={
                    val body = preview
                    scope.launch {
                        busy = true
                        try {
                            val file = withContext(Dispatchers.IO) {
                                val dir = File(c.cacheDir,"exports/drive").apply { mkdirs() }
                                dir.listFiles()?.filter { System.currentTimeMillis()-it.lastModified()>86400000L }?.forEach { it.delete() }
                                if (track == null) File.createTempFile("Drive-",".txt",dir).apply { writeText(body) }
                                else File.createTempFile("Drive-",".zip",dir).apply {
                                    ZipOutputStream(outputStream()).use { z ->
                                        z.putNextEntry(ZipEntry("report.txt"))
                                        z.write(body.toByteArray())
                                        z.putNextEntry(ZipEntry("attachment.audio"))
                                        z.write(track)
                                    }
                                }
                            }
                            val uri = FileProvider.getUriForFile(c,c.packageName+".files",file)
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = if (track == null) "text/plain" else "application/zip"
                                putExtra(Intent.EXTRA_STREAM,uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            c.startActivity(Intent.createChooser(send,"Share drive report"))
                        } catch (e: Exception) { error = "Could not share. Check storage and receiving apps." }
                        finally { busy = false }
                    }
                }) { Text(if (track == null) "Share text file…" else "Share ZIP with audio…") }
            }
            items(chunks) { Text(it,color=Color.White) }
        }
    }
}
