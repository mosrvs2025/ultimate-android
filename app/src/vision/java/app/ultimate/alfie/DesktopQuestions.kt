package app.ultimate.alfie

import app.ultimate.core.alive.Button
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private suspend fun askDesktop(host: String, key: String, prompt: String): String = withContext(Dispatchers.IO) {
    val link = URL("https://$host/ask").openConnection() as HttpsURLConnection
    try {
        link.instanceFollowRedirects = false
        link.connectTimeout = 8000
        link.readTimeout = 90000
        link.requestMethod = "POST"
        link.doOutput = true
        link.setRequestProperty("Authorization", "Bearer $key")
        link.setRequestProperty("Content-Type", "application/json")
        link.outputStream.use { it.write(JSONObject().put("prompt", prompt).toString().toByteArray()) }
        when (link.responseCode) {
            200 -> link.inputStream.bufferedReader().use { reader ->
                val data = CharArray(65536)
                var n = 0
                while (n < data.size) {
                    val count = reader.read(data, n, data.size - n)
                    if (count < 0) break
                    n += count
                }
                JSONObject(String(data, 0, n)).getString("message").take(6000)
            }
            401 -> "Check the session key on your PC."
            429 -> "Your PC is answering another question."
            503 -> "Check Ollama and the model on your PC."
            else -> "The companion didn't accept that request."
        }
    } finally { link.disconnect() }
}

@Composable
internal fun DesktopQuestions() {
    val prefs = LocalContext.current.getSharedPreferences("alfieOrbit", 0)
    // The address is kept so it is typed once. The key is not.
    var host by remember { mutableStateOf(prefs.getString("pc", "").orEmpty()) }
    var key by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text("Ask a bigger AI on your own computer. It needs a one-time setup there: Ollama, Tailscale and our small script, companion.py, which shows you the key. Only the question you type goes to it, and the key is forgotten when you leave this page.")
    OutlinedTextField(host, { host = it.trim().lowercase().take(253) }, Modifier.fillMaxWidth(), label = { Text("Your computer in Tailscale, like my-pc.tailnet.ts.net") }, singleLine = true, enabled = !busy)
    OutlinedTextField(key, { key = it.trim().take(64) }, Modifier.fillMaxWidth(), label = { Text("The key it shows") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !busy)
    OutlinedTextField(prompt, { prompt = it.take(1200); reply = "" }, Modifier.fillMaxWidth(), label = { Text("Question for my PC") }, enabled = !busy)
    val valid = OrbitRules.canSend(host, key, prompt)
    Button(onClick = {
        busy = true
        reply = ""
        scope.launch {
            try { reply = askDesktop(host, key, prompt); prefs.edit().putString("pc", host).apply() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { reply = "Couldn't reach the companion. Check Tailscale, Serve and the PC." }
            finally { busy = false }
        }
    }, enabled = valid && !busy) { Text(if (busy) "Waiting for your PC…" else "Send to my PC") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (reply.isNotEmpty()) Text(reply)
}
