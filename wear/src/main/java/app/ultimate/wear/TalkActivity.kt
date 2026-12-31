package app.ultimate.wear

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.morse.Morse
import app.ultimate.morse.MorseLog
import app.ultimate.morse.MorseRead
import app.ultimate.orb.AlfieFace
import app.ultimate.orb.Mood
import app.ultimate.talk.Adpcm
import app.ultimate.talk.Piece
import app.ultimate.talk.TalkQueue
import app.ultimate.talk.TalkWire
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Hold and talk into your wrist. It comes out of your other phones, or out of this one's phone when it is the only one. What they say comes out of the watch. */
class TalkActivity : ComponentActivity() {
    private val link by lazy { PhoneLink(this) }; private var may by mutableStateOf(false); private var no by mutableStateOf(false); private var speaking by mutableStateOf(false); private var hearing by mutableStateOf(false); private var level by mutableFloatStateOf(0f); private var said by mutableStateOf<String?>(null)
    @Volatile private var holding = false; @Volatile private var recorder: Thread? = null; @Volatile private var here = false; private var stop: (() -> Unit)? = null; private val lines = HashMap<String, TalkQueue>()
    override fun onCreate(b: Bundle?) { super.onCreate(b); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { WhileHere { while (true) { link.stream(TalkWire.HERE); delay(2_500) } }; WatchPage(0.95f) { TalkFace(speaking, hearing, level, if (!may) (if (no) "Allow the microphone in the watch's settings" else "Tap to let him hear you") else said, ::down, ::up) } } }
    private fun down() { if (!may) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7) else begin() }
    private fun up() { holding = false }
    override fun onResume() { super.onResume(); here = true; may = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; stop = link.listen { m -> TalkWire.read(m)?.let(::hear) } }
    override fun onPause() { here = false; holding = false; stop?.invoke(); stop = null; super.onPause() }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) { super.onRequestPermissionsResult(requestCode, permissions, grantResults); may = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED; no = !may }

    private fun loud(b: ShortArray, from: Int, n: Int): Float { var m = 0; for (i in from until from + n) m = maxOf(m, abs(b[i].toInt())); return (m / 10_000f).coerceAtMost(1f) }

    @SuppressLint("MissingPermission")
    private fun begin() { if (holding || recorder?.isAlive == true) return; holding = true; speaking = true; said = null; runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(30, 160)) }
        recorder = thread(name = "wrist-talk") { val id = UUID.randomUUID().toString().take(12); var n = 0; val pack = Adpcm.Packer(); var r: AudioRecord? = null
            try { r = AudioRecord(MediaRecorder.AudioSource.MIC, TalkWire.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(AudioRecord.getMinBufferSize(TalkWire.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), TalkWire.PIECE * 4)); check(r.state == AudioRecord.STATE_INITIALIZED); r.startRecording(); check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                val b = ShortArray(TalkWire.PIECE); while (holding && n < TalkWire.MOST_S * 5) { var got = 0; while (got < b.size && holding) { val k = r.read(b, got, minOf(480, b.size - got)); check(k >= 0); level = loud(b, got, k); got += k }; if (got > 0) link.stream(TalkWire.text(Piece(id, n++, false, pack.pack(b, got)))) }
            } catch (_: IllegalStateException) { said = "The microphone is busy" } catch (_: IllegalArgumentException) { said = "This watch can't record that way" }
            finally { holding = false; runCatching { r?.stop() }; r?.release(); level = 0f; speaking = false; if (n > 0) link.send(TalkWire.text(Piece(id, n, true, ByteArray(0)))) { ok -> said = if (ok) "Sent" else "Your phone isn't in reach" } } } }

    private fun hear(p: Piece) { val now = SystemClock.elapsedRealtime(); val q = synchronized(lines) { lines[p.talk]?.let { it.add(p, now); return }; if (lines.size > 6) lines.clear(); TalkQueue().also { it.add(p, now); lines[p.talk] = it } }
        hearing = true; thread(name = "wrist-hear") { val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(TalkWire.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(TalkWire.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), TalkWire.PIECE * 2)).setTransferMode(AudioTrack.MODE_STREAM).build()
            try { t.play(); while (here && !q.done(SystemClock.elapsedRealtime())) { val b = q.take(SystemClock.elapsedRealtime()); if (b == null) Thread.sleep(20) else { level = loud(b, 0, b.size); t.write(b, 0, b.size) } }; runCatching { t.stop() }; Thread.sleep(260) } finally { t.release(); level = 0f; hearing = false } } }
}

@Composable internal fun TalkFace(speaking: Boolean, hearing: Boolean, level: Float, say: String?, onDown: () -> Unit, onUp: () -> Unit) { val me by Alfie.me.collectAsState(); val down by rememberUpdatedState(onDown); val up by rememberUpdatedState(onUp); val tint = if (hearing) Color(0xFF39D0C3) else Color(0xFFFF7A9A)
    Box(Modifier.fillMaxSize().semantics { role = Role.Button; contentDescription = if (speaking) "Stop talking" else "Talk"; onClick { if (speaking) up() else down(); true } }.pointerInput(Unit) { detectTapGestures(onPress = { down(); tryAwaitRelease(); up() }) }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val r = size.minDimension * 0.29f; if (speaking || hearing) for (i in 0..2) drawCircle(tint.copy(alpha = 0.6f - i * 0.17f), r * (1f + i * 0.17f + level * 0.2f), style = Stroke((4 - i).dp.toPx())) else drawCircle(tint.copy(alpha = 0.3f), r, style = Stroke(2.dp.toPx())) }
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) { AlfieFace(me.look, if (speaking) Mood.Listening else if (hearing) Mood.Talking else Mood.Calm, Modifier.size(minOf(maxWidth, maxHeight) * if (speaking) 0.42f else 0.46f), style = me.style, level = { level }) }
        Text(if (speaking) "Talk now" else if (hearing) "Listen" else say ?: "Hold and talk", Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).widthIn(max = 130.dp), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) } }

/** Tap words in Morse on your wrist. You feel each dot and dash; Send takes them to your other phones. */
class MorseActivity : ComponentActivity() {
    private val link by lazy { PhoneLink(this) }; private val log = MorseLog(15); private var heard by mutableStateOf<MorseRead.Heard?>(null); private var isDown by mutableStateOf(false); private var said by mutableStateOf<String?>(null)
    override fun onCreate(b: Bundle?) { super.onCreate(b); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); val shaker = getSystemService(Vibrator::class.java)
        setContent { WhileHere { while (true) { if (!log.empty) heard = log.read(SystemClock.elapsedRealtime()); delay(80) } }
            WatchPage(0.95f) { MorseFace(heard, isDown, said, { on -> isDown = on; said = null; log.set(on, SystemClock.elapsedRealtime()); runCatching { if (on) shaker?.vibrate(VibrationEffect.createOneShot(3_000, 120)) else shaker?.cancel() } }, { log.clear(); heard = null }) { t -> link.send(TalkWire.MORSE + Morse.clean(t)) { ok -> runOnUiThread { said = if (ok) "Sent" else "No phone in reach"; if (ok) { log.clear(); heard = null } } } } } } }
    override fun onPause() { if (isDown) { isDown = false; log.set(false, SystemClock.elapsedRealtime()) }; super.onPause() }
}

@Composable internal fun MorseFace(heard: MorseRead.Heard?, isDown: Boolean, said: String?, onKey: (Boolean) -> Unit, onClear: () -> Unit, onSend: (String) -> Unit) { val key by rememberUpdatedState(onKey); val t = heard?.text.orEmpty(); val lit = Color(0xFFFFE08A)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().semantics { role = Role.Button; contentDescription = "Morse key" }.pointerInput(Unit) { detectTapGestures(onPress = { key(true); tryAwaitRelease(); key(false) }) }) { Canvas(Modifier.fillMaxSize()) { val r = size.minDimension * 0.47f; if (isDown) drawCircle(lit.copy(alpha = 0.28f), r); drawCircle(lit.copy(alpha = if (isDown) 1f else 0.35f), r, style = Stroke((if (isDown) 6 else 3).dp.toPx())) } }
        Column(Modifier.align(Alignment.Center).padding(horizontal = 26.dp).padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(t.takeLast(24).ifEmpty { said ?: "Tap for a dot\nHold for a dash" }, fontSize = if (t.isEmpty()) 15.sp else 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(heard?.open?.replace('.', '•')?.replace('-', '—')?.takeIf { it.isNotEmpty() } ?: " ", color = lit, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        if (t.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Clear" to onClear, "Send" to { onSend(t) }).forEach { (w, go) -> Text(w, Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF2A3352)).clickable(role = Role.Button, onClick = go).padding(horizontal = 12.dp, vertical = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium) } } } }
