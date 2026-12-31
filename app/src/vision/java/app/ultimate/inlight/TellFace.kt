package app.ultimate.inlight

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.alfie.LocalChat
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.TextButton
import app.ultimate.journal.HearIt
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Mood
import app.ultimate.speech.Transcriber
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Your own voice, kept on this phone. */
private class Clip(c: Context) { val file = File(c.cacheDir, "inner-light.m4a"); private val r = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(c) else @Suppress("DEPRECATION") MediaRecorder())
    fun start() { file.delete(); try { r.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); r.setAudioSamplingRate(44_100); r.setAudioEncodingBitRate(96_000); r.setOutputFile(file.path); r.prepare(); r.start() } catch (e: Exception) { r.release(); throw e } }
    fun level() = runCatching { (r.maxAmplitude / 9_000f).coerceIn(0f, 1f) }.getOrDefault(0f)
    /** False when nothing was recorded. */ fun stop(): Boolean { val ok = runCatching { r.stop() }.isSuccess; r.release(); return ok && file.length() > 0 } }

internal enum class Telling { Ask, Listening, Writing, Story, Draw }

/** Nothing to fill in: you tell Alfie, and he writes it down, paints it and answers. */
@Composable
internal fun TellFace(trip: Trip, end: LightEngine.End, facts: String, before: List<Told>, said: String?, say: (String) -> Unit, onBad: () -> Unit, onSkip: () -> Unit, onSave: (mood: Int?, words: String, alfie: String?, art: Bitmap?, voice: File?) -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var at by remember { mutableStateOf(Telling.Ask) }; var clip by remember { mutableStateOf<Clip?>(null) }; var voice by remember { mutableStateOf<File?>(null) }; var level by remember { mutableFloatStateOf(0f) }; var seconds by remember { mutableIntStateOf(0) }
    var words by remember { mutableStateOf("") }; var alfie by remember { mutableStateOf<String?>(null) }; var thinking by remember { mutableStateOf(false) }; var drawn by remember { mutableStateOf<Bitmap?>(null) }; var mood by remember { mutableStateOf<Int?>(null) }; var why by remember { mutableStateOf<String?>(null) }; var stopped by remember { mutableStateOf(false) }
    fun story(t: String) { words = t; at = Telling.Story; if (t.isBlank()) return; val told = Told.of(t)
        told.bad?.let { val l = Told.bad(it); alfie = l; stopped = true; onBad(); say(l); return }
        val sure = Told.line(told, before); alfie = sure
        val brain = LocalChat.engine?.takeIf { it.ready(c) }; if (brain == null) { say(sure ?: "I wrote it down."); return }
        thinking = true; scope.launch { val l = try { withTimeoutOrNull(60_000) { brain.plain(c, Told.SELF, t.take(1_200), 90) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }; thinking = false
            alfie = listOfNotNull(sure, l?.trim()?.ifEmpty { null }).joinToString(" ").ifEmpty { null }; say(alfie ?: "I wrote it down.") } }
    fun done() { val k = clip ?: return; clip = null; level = 0f; if (!k.stop()) { why = "Nothing was recorded. Try again"; at = Telling.Ask; return }; voice = k.file; at = Telling.Writing
        scope.launch { val t = try { Transcriber(c).transcribe(Uri.fromFile(k.file)).joinToString(" ") { it.text }.also { why = if (it.isBlank()) "I couldn't make out words. Your recording is here, and you can type." else null } } catch (e: CancellationException) { throw e } catch (e: Transcriber.Unavailable) { why = e.message + " Your recording is here."; "" } catch (_: Exception) { why = "I couldn't write that down. Your recording is here."; "" }; story(t) } }
    fun listen() { why = null; val k = runCatching { Clip(c) }.getOrNull(); if (k == null || runCatching { k.start() }.isFailure) { why = "The microphone is busy in another app"; return }; clip = k; seconds = 0; at = Telling.Listening }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else why = "Without the microphone you can still type or draw" }
    fun talk() { app.ultimate.voice.VoiceMouth.get(c).hush(); if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen() else mic.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(clip) { val k = clip ?: return@LaunchedEffect; val from = System.currentTimeMillis(); while (true) { delay(60); level += (k.level() - level) * 0.35f; seconds = ((System.currentTimeMillis() - from) / 1000).toInt(); if (seconds >= 300) done() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (clip != null) done() }; DisposableEffect(Unit) { onDispose { clip?.stop() } }
    if (at == Telling.Draw) { DrawFace({ at = if (words.isBlank() && voice == null) Telling.Ask else Telling.Story }) { drawn = it; at = Telling.Story }; return }
    if (at != Telling.Story) TalkFace(at, end, facts, why, { level }, seconds, { if (at == Telling.Ask) talk() else if (at == Telling.Listening) done() }, { at = Telling.Story }, { at = Telling.Draw }, onSkip)
    else StoryFace(trip, words, { words = it }, alfie, thinking, drawn, mood, { mood = it }, voice, why ?: said, stopped, { story(words) }, { at = Telling.Draw }, onSkip) { val told = Told.of(words); if (told.bad != null && !stopped) { story(words); return@StoryFace }; onSave(mood, words, alfie, drawn ?: if (told.shapes.isEmpty() && told.inks.isEmpty()) null else picture(told.shapes, inks(told, trip)), voice) } }

private fun inks(t: Told, trip: Trip) = t.inks.map { Color(it.argb) }.ifEmpty { trip.inks }

/** The whole screen is the button: your eyes may still be half closed. */
@Composable
internal fun TalkFace(at: Telling, end: LightEngine.End, facts: String, why: String?, level: () -> Float, seconds: Int, onTap: () -> Unit, onType: () -> Unit, onDraw: () -> Unit, onSkip: () -> Unit) { val c = LocalContext.current
    Column(Modifier.fillMaxSize().clickable(enabled = at != Telling.Writing, onClickLabel = if (at == Telling.Ask) "Tell Alfie" else "Done", indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, onClick = onTap).systemBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (at == Telling.Ask) end.title else "", Modifier.padding(top = 10.dp), color = Dim, fontSize = 16.sp)
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Moving(listOf(Shape.Rings), if (at == Telling.Listening) listOf(Color(0xFFFF7AC6), Color(0xFFFFC978)) else listOf(Color(0xFF8FB8FF), Color(0xFFC4B5FD)), Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { val s = 0.86f + 0.22f * level(); scaleX = s; scaleY = s }, 0.8f)
            BuddyFace(Buddy.look(c), when (at) { Telling.Listening -> Mood.Listening; Telling.Writing -> Mood.Thinking; else -> Mood.Curious }, Modifier.size(150.dp)) }
        Text(when (at) { Telling.Listening -> "I'm listening"; Telling.Writing -> "Writing it down"; else -> "What did you see?" }, color = Pale, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(when (at) { Telling.Listening -> "%d:%02d   Tap anywhere when you're done".format(seconds / 60, seconds % 60); Telling.Writing -> "It stays on this phone"; else -> "Tap anywhere and tell me. Colors, shapes, how it felt" }, Modifier.padding(top = 8.dp), color = Dim, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (at == Telling.Ask) { (why ?: facts.ifEmpty { null })?.let { Text(it, Modifier.padding(top = 8.dp), color = Gold, fontSize = 14.sp, textAlign = TextAlign.Center) }; Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(4.dp)) { TextButton(onType) { Text("Type") }; TextButton(onDraw) { Text("Draw") }; TextButton(onSkip) { Text("Skip") } } } else Spacer(Modifier.height(66.dp)) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoryFace(trip: Trip, words: String, onWords: (String) -> Unit, alfie: String?, thinking: Boolean, drawn: Bitmap?, mood: Int?, onMood: (Int?) -> Unit, voice: File?, note: String?, stopped: Boolean, onTell: () -> Unit, onDraw: () -> Unit, onSkip: () -> Unit, onSave: () -> Unit) { val c = LocalContext.current; val told = remember(words) { Told.of(words) }; val seen = told.shapes.isNotEmpty() || told.inks.isNotEmpty()
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 18.dp)) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        if (drawn != null || seen) Box(Modifier.fillMaxWidth().padding(top = 12.dp).aspectRatio(1.05f).clip(RoundedCornerShape(32.dp)).background(Color(0xFF05040C)), Alignment.Center) { if (drawn != null) Image(drawn.asImageBitmap(), "Your drawing", Modifier.fillMaxSize()) else Moving(told.shapes, inks(told, trip), Modifier.fillMaxSize()) }
        else Spacer(Modifier.height(20.dp))
        if (alfie != null || thinking) Row(verticalAlignment = Alignment.CenterVertically) { BuddyFace(Buddy.look(c), if (thinking) Mood.Thinking else if (stopped) Mood.Calm else Mood.Happy, Modifier.size(58.dp)); Text(alfie ?: "Let me think about that", Modifier.padding(start = 12.dp).weight(1f), color = if (stopped) Gold else Pale, fontSize = 17.sp, lineHeight = 24.sp) }
        note?.let { Text(it, color = Gold, fontSize = 14.sp) }
        OutlinedTextField(words, onWords, Modifier.fillMaxWidth(), textStyle = TextStyle(color = Pale, fontSize = 16.sp, lineHeight = 23.sp), label = { Text(if (voice != null) "What you said" else "What you saw") })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { if (alfie == null && !thinking && words.isNotBlank()) app.ultimate.core.alive.OutlinedButton(onTell) { Text("Tell Alfie") }; voice?.let { HearIt(it) }; TextButton(onDraw) { Text(if (drawn == null) "Draw it instead" else "Draw it again") } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Rough", "Low", "Okay", "Good", "Great").forEachIndexed { i, t -> FilterChip(mood == i + 1, { onMood(if (mood == i + 1) null else i + 1) }, { Text(t, fontSize = 13.sp) }) } } }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Button(onSave, Modifier.weight(1f), enabled = words.isNotBlank() || drawn != null || voice != null || mood != null) { Text("Keep it") }; TextButton(onSkip) { Text("Don't keep") } } } }
