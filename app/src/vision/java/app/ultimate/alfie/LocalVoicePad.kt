package app.ultimate.alfie

import app.ultimate.core.alive.Button
import app.ultimate.core.alive.OutlinedButton
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.*
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun LocalVoicePad(send: (String) -> Unit) {
    val c = LocalContext.current
    var words by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var reader by remember { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    var mic by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val supported = remember { Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c) }
    DisposableEffect(Unit) {
        val engine = runCatching { TextToSpeech(c) { ready = it == TextToSpeech.SUCCESS } }.getOrNull()
        reader = engine
        onDispose { mic?.destroy(); engine?.stop(); engine?.shutdown() }
    }
    fun listen() {
        if (Build.VERSION.SDK_INT < 31 || !supported || listening) return
        reader?.stop()
        mic?.destroy()
        try {
            val sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
            mic = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    if (mic !== sr) return
                    listening = false
                    val line = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (line.isNullOrBlank()) status = "Try again." else { words = line.take(800); status = "Review before sending." }
                }
                override fun onError(error: Int) {
                    if (mic === sr) { listening = false; status = "Check your offline speech language and microphone ($error)." }
                }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            listening = true
            status = ""
            sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        } catch (_: RuntimeException) { listening = false; status = "On-device speech unavailable." }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen() else status = "Microphone permission declined. You can type instead."
    }
    Text(if (supported) "On-device dictation" else "On-device dictation unavailable here. Type to try playback.")
    if (supported) Button(onClick = {
        if (listening) { val old = mic; mic = null; old?.cancel(); old?.destroy(); listening = false }
        else if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }) { Text(if (listening) "Cancel listening" else "Start listening") }
    OutlinedTextField(words, { words = it.take(800) }, Modifier.fillMaxWidth(), label = { Text("Your words") })
    if (status.isNotBlank()) Text(status)
    OutlinedButton(onClick = {
        val engine = reader
        if (engine == null || engine.voice?.isNetworkConnectionRequired != false ||
            engine.speak(words, TextToSpeech.QUEUE_FLUSH, null, "alfie-preview") == TextToSpeech.ERROR)
            status = "Choose an installed offline voice in Android settings."
    }, enabled = ready && words.isNotBlank() && !listening) { Text("Read aloud") }
    Button(onClick = { send(words) }, enabled = words.isNotBlank() && !listening) { Text("Send to local chat") }
}
