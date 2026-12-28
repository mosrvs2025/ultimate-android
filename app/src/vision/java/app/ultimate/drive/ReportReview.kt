package app.ultimate.drive

import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.Switch
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var open by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Back to trips",tint = Color.White) }
                Text("Drive report",color = Color.White,fontSize = 22.sp,fontWeight = FontWeight.SemiBold)
            }
            Quiet("Only on this phone, until you share it.")
            if (data.isEmpty()) Quiet(if (log == null) "Loading…" else "Nothing was written down on this trip.")
            else if (warnings.isEmpty()) Quiet("Drive gave no warnings on this trip.")
            else Head("Was Drive right?")
        }
        if (data.isNotEmpty()) {
            items(warnings) { (index,line) ->
                val rated = line.substringAfter(" | rated ","").trim()
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(sayWarning(line),color=Color.White,fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("right" to "Right","wrong" to "Wrong").forEach { (vote,word) ->
                    Tab(word,rated == vote,!busy) {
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
                    }
                } }
                }
            }
            item {
                Head("Add to it")
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(horizontal = 14.dp,vertical = 4.dp)) {
                    Pick("The exact route",if (t.route.isEmpty()) "Not kept for this trip" else "Everywhere you drove, including home",gps,t.route.isNotEmpty()) { gps = it }
                    Pick("Wi-Fi names",if (names.isEmpty()) "Not kept for this trip" else "${names.size} networks heard on the way",wifi,names.isNotEmpty()) { wifi = it }
                    Pick("A number plate","You type it. Nothing is read from the camera",plate,true) { plate = it }
                    if (plate) OutlinedTextField(label,{ label = it.filter { ch -> ch.isLetterOrDigit() }.take(16) },Modifier.fillMaxWidth().padding(bottom = 10.dp),label = { Text("Plate",color = Quiet) },
                        singleLine=true, colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White,focusedBorderColor=Teal,unfocusedBorderColor=Quiet))
                }
                Spacer(Modifier.height(10.dp))
                val track = audio
                if (track == null) Tab("Attach a sound file",false,!busy) { pick.launch(arrayOf("audio/*")) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tab("Remove the sound · ${android.text.format.Formatter.formatShortFileSize(c,track.size.toLong())}",true,!busy) { audio = null }
                    val player = remember(track) { android.media.MediaPlayer() }
                    DisposableEffect(player) { onDispose { player.release() } }
                    Tab("Listen",false,true) {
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
                    }
                }
                if (audio != null) Quiet("A sound file can carry its own details, like where it was made.")
                if (error.isNotEmpty()) Text(error,color=Color(0xFFFFB300),fontSize = 14.sp,modifier = Modifier.padding(4.dp))
                Spacer(Modifier.height(14.dp))
                Button(enabled=!busy,modifier = Modifier.fillMaxWidth().height(52.dp),colors = ButtonDefaults.buttonColors(containerColor = Teal,contentColor = Color(0xFF06201E)),onClick={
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
                }) { Text("Share the report",fontSize = 16.sp,fontWeight = FontWeight.SemiBold) }
                TextButton({ open = !open },Modifier.fillMaxWidth()) { Text(if (open) "Hide what's in it" else "See exactly what's in it",color = Teal) }
            }
            if (open) items(chunks) { Text(it,color=Quiet,fontSize = 12.sp,fontFamily = FontFamily.Monospace) }
        }
    }
}

private val Card = Color(0xFF141A22)
private val Teal = Color(0xFF39D0C3)
private val Quiet = Color(0xFFA9B3C1)

@Composable private fun Head(t: String) = Text(t,color = Teal,fontSize = 15.sp,fontWeight = FontWeight.Medium,modifier = Modifier.padding(start = 4.dp,top = 14.dp,bottom = 6.dp))
@Composable private fun Quiet(t: String) = Text(t,color = Quiet,fontSize = 14.sp,modifier = Modifier.padding(horizontal = 4.dp))

@Composable private fun Tab(t: String, on: Boolean, enabled: Boolean, tap: () -> Unit) =
    Box(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (on) Teal else Teal.copy(alpha = 0.18f)).clickable(enabled = enabled,onClick = tap).padding(horizontal = 20.dp),contentAlignment = Alignment.Center) {
        Text(t,color = if (on) Color(0xFF06201E) else Color.White,fontSize = 15.sp)
    }

@Composable private fun Pick(t: String, sub: String, on: Boolean, enabled: Boolean, set: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { set(!on) }.padding(vertical = 8.dp),verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(t,color = if (enabled) Color.White else Quiet,fontSize = 16.sp); Text(sub,color = Quiet,fontSize = 13.sp) }
        Switch(on,{ set(it) },enabled = enabled)
    }

/** "+65000 ms | Warning · Seat belt reminder" as you'd say it. */
internal fun sayWarning(line: String): String {
    val min = Regex("(\\d+) ms").find(line)?.groupValues?.get(1)?.toLongOrNull()?.div(60_000)
    return (when { min == null -> ""; min < 1 -> "At the start · "; min < 60 -> "$min min in · "; else -> "${min / 60} h ${min % 60} min in · " }) + line.substringAfter("| Warning · ").substringBefore(" | rated ")
}
