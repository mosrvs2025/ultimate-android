package app.ultimate.alfie

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import kotlinx.coroutines.delay

/** A model that comes separately because of its size: what it is for, one button to get it, and one to be rid of it. Several files count as one. */
@Composable
internal fun GetRow(title: String, files: List<ModelFile>, have: String, need: String, onReady: (Boolean) -> Unit = {}) {
    val c = LocalContext.current; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val ink = MaterialTheme.colorScheme.onBackground
    var here by remember { mutableStateOf(files.all { it.ready(c) }) }; var part by remember { mutableStateOf<Float?>(null) }; var said by remember { mutableStateOf(files.firstNotNullOfOrNull { it.cant(c) }) }; var going by remember { mutableIntStateOf(0) }
    val whole = files.sumOf { it.BYTES }.toFloat(); val can = files.all { it.cant(c) == null }
    LaunchedEffect(here) { onReady(here) }
    LaunchedEffect(going) { if (here) return@LaunchedEffect
        while (true) { var got = 0f; var busy = false; var waits = false
            for (f in files) { if (f.ready(c)) { got += f.BYTES; continue }
                when (val a = BrainGet.at(c, f)) {
                    is BrainGet.At.Going -> { busy = true; waits = waits || a.waits; got += a.part * f.BYTES }
                    is BrainGet.At.Broke -> { files.forEach { if (!it.ready(c)) BrainGet.stop(c, it) }; part = null; said = a.why; return@LaunchedEffect }
                    BrainGet.At.None -> Unit
                    BrainGet.At.Here -> if (f.check(c)) { BrainGet.done(c, f); got += f.BYTES } else { files.forEach { if (!it.ready(c)) BrainGet.stop(c, it) }; f.forget(c); part = null; said = "The file didn't arrive whole. Try again."; return@LaunchedEffect } } }
            if (files.all { it.ready(c) }) { part = null; here = true; said = null; return@LaunchedEffect }
            if (!busy) { part = null; return@LaunchedEffect }
            part = got / whole; said = if (waits) "Waiting for Wi-Fi" else null; delay(700) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(title, color = ink, fontSize = 16.sp); Text(if (here) have else need, color = dim, fontSize = 14.sp); said?.let { Text(it, color = ink, fontSize = 14.sp) }
        val p = part; when { here -> TextButton({ files.forEach { it.forget(c) }; here = false }) { Text("Remove it") }
            p != null -> { LinearProgressIndicator({ p }, Modifier.fillMaxWidth()); TextButton({ files.forEach { if (!it.ready(c)) BrainGet.stop(c, it) }; part = null; said = null; going++ }) { Text("Stop") } }
            can -> OutlinedButton({ if (files.first().room(c)) { said = null; files.forEach { if (!it.ready(c)) BrainGet.start(c, false, it) }; going++ } else said = "There isn't enough space on the phone." }) { Text("Get it over Wi-Fi") } } }
}
