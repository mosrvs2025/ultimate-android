package app.ultimate.alfie

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

class ChatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xff8ce5cf))) {
                Surface { Chat() }
            }
        }
    }

    @Composable private fun Chat() {
        val scope = rememberCoroutineScope()
        val memory = remember { Conversation() }
        val rows = remember { mutableStateListOf<Pair<Boolean,String>>() }
        val list = rememberLazyListState()
        var text by remember { mutableStateOf(intent.getStringExtra("draft").orEmpty().take(800)) }
        var ready by remember { mutableStateOf(Gemma.file(this).isFile) }
        var busy by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        var manage by remember { mutableStateOf(false) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                busy = "Checking model…"
                error = ""
                try {
                    Gemma.install(this@ChatActivity,uri)
                    ready = true
                    manage = false
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = "Import failed. Check free space and use the 555 MB int4 .task file." }
                catch (e: LinkageError) { error = "This build cannot run local chat on this device." }
                finally { busy = "" }
            }
        }
        LaunchedEffect(rows.size,busy) { if (rows.isNotEmpty()) list.scrollToItem(rows.lastIndex) }
        Column(Modifier.fillMaxSize().background(Color(0xff10151f)).systemBarsPadding().imePadding().padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton({ finish() }) { Text("Back") }
                Text(app.ultimate.orb.Called.now,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                if (ready) TextButton({ manage = !manage },enabled=busy.isEmpty()) { Text(if (manage) "Chat" else "Settings") }
            }
            if (!ready || manage) {
                LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    item { Text(if (ready) "Gemma 3 · on this phone" else "Let’s talk offline",style=MaterialTheme.typography.headlineMedium) }
                    item { Text("Say “Chat about…” to skip commands. Here, ${app.ultimate.orb.Called.now} only chats. No app actions or access to your records. AI can be wrong.") }
                    if (!ready) {
                        item { Text("1   Get gemma3-1b-it-int4.task (555 MB) from the publisher. The site may require sign-in and acceptance of Gemma’s terms. You can also copy it from a computer.") }
                        item { OutlinedButton({
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://huggingface.co/litert-community/Gemma3-1B-IT/blob/main/gemma3-1b-it-int4.task"))) }
                                .onFailure { error = "No browser found. Transfer the file from a computer." }
                        },enabled=busy.isEmpty()) { Text("Open model page ↗") } }
                        item { Text("2   Import only the trusted original. Allow space for a private copy. Model compatibility is checked, authenticity is not.") }
                        item { Button({ picker.launch(arrayOf("*/*")) },enabled=busy.isEmpty()) { Text("Choose model file") } }
                    } else {
                        item { Text("Recent turns stay in memory while this chat is open. After five minutes idle, the next answer starts fresh. Clear removes the displayed turns too.") }
                        item { OutlinedButton({ memory.clear(); rows.clear(); text = ""; manage = false; error = "" }) { Text("Clear conversation") } }
                        item { TextButton({ scope.launch {
                            busy = "Removing…"
                            if (Gemma.remove(this@ChatActivity)) {
                                ready = false; manage = false; memory.clear(); rows.clear(); error = ""
                            } else error = "Could not remove model."
                            busy = ""
                        } },enabled=busy.isEmpty()) { Text("Remove private model copy") } }
                    }
                }
            } else {
                Text("On device · AI can be wrong · chat only",color=MaterialTheme.colorScheme.primary)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if (rows.isEmpty()) item {
                        Column {
                            Text("What’s on your mind?",style=MaterialTheme.typography.headlineSmall)
                            listOf("Could a rock ever be conscious?", "Give me a wild idea for a music video", "I need to talk through something").forEach { prompt ->
                                TextButton({ text = prompt }) { Text(prompt) }
                            }
                        }
                    }
                    items(rows) { (mine,words) ->
                        Box(Modifier.fillMaxWidth(),contentAlignment=if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                            Text(words,Modifier.fillMaxWidth(.9f).background(if (mine) Color(0xff184641) else Color(0xff252c3c),RoundedCornerShape(20.dp)).padding(14.dp))
                        }
                    }
                }
                OutlinedTextField(text,{ text=it.take(800) },modifier=Modifier.fillMaxWidth(),maxLines=4,placeholder={ Text("Talk to ${app.ultimate.orb.Called.now}") })
                Button({
                    val question = text.trim()
                    text = ""
                    rows.add(true to question)
                    busy = "Thinking on this phone…"
                    error = ""
                    scope.launch {
                        try {
                            val response = LocalChat.engine?.answer(this@ChatActivity,question,memory)
                            if (response == null) error = "No reply. Try a shorter message or check the model."
                            else rows.add(false to response)
                            while (rows.size > 60) rows.removeAt(0)
                        } finally { busy = "" }
                    }
                },Modifier.fillMaxWidth(),enabled=text.isNotBlank() && busy.isEmpty()) { Text("Send") }
            }
            if (busy.isNotEmpty()) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(busy) }
            if (error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
}
