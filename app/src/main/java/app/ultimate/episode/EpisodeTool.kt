package app.ultimate.episode

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.journal.Journal
import app.ultimate.orb.Called
import app.ultimate.orb.Fresh
import app.ultimate.studio.StudioProject
import app.ultimate.voice.VoiceMouth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Your day as a short film. */
class EpisodeTool : Tool {
    override val id = "episode"
    override val title = "Today's Episode"
    override val tagline = "Your real day as a short film, told by your helper"
    override val icon: ImageVector = Icons.Rounded.LocalMovies
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Say \u201cplay today's episode\u201d")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val c = LocalContext.current; val app = c.applicationContext as UltimateApp; val today = remember { LocalDate.now() }
        EpisodeScreen(today, launch.query?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today, onExit, read = { EpisodeReader.read(c, it) }, speak = { s -> VoiceMouth.get(c).say(s) }, hush = { VoiceMouth.get(c).hush() }, talking = { VoiceMouth.get(c).speaking.value },
            make = { d, s, v, p -> EpisodeMaker(c).make(d, s, v, progress = p) }) { p, now ->
            val m = app.studioManager; m.loading.first { !it }; check(!m.work.value.active) { "Studio is busy with another film. Try again when it's done." }; m.open(p); m.loading.first { !it }; check(m.project.value.id == p.id) { m.error.value ?: "Studio couldn't open it" }
            Fresh.did(c, "episode"); if (now) m.export(); c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, "studio")) }
    }
}

private val NIGHT = Color(0xFF070A18); private val SOFT = Color.White.copy(alpha = 0.66f); private val GLOW = Color(0xFF7DE8D8)

/** Watch first: the scenes are drawn live from the day itself, so there is nothing to wait for. A film is only made when you want one. */
@Composable
internal fun EpisodeScreen(today: LocalDate, first: LocalDate, onExit: () -> Unit, zone: ZoneId = ZoneId.systemDefault(), read: suspend (LocalDate) -> DayFacts, speak: (String) -> Unit = {}, hush: () -> Unit = {}, talking: () -> Boolean = { false },
    make: suspend (LocalDate, List<Scene>, Boolean, (Float) -> Unit) -> StudioProject = { _, _, _, _ -> error("no") }, done: suspend (StudioProject, Boolean) -> Unit = { _, _ -> }) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var day by rememberSaveable { mutableStateOf(first.toString()) }; val d = LocalDate.parse(day); var look by remember { mutableIntStateOf(0) }
    var all by remember { mutableStateOf<List<Scene>?>(null) }; val out = remember(day) { mutableStateListOf<String>() }; var at by remember(day) { mutableIntStateOf(0) }; var s by remember(day) { mutableFloatStateOf(2.6f) }; var playing by remember { mutableStateOf(false) }; var voice by rememberSaveable { mutableStateOf(true) }
    var making by remember { mutableStateOf<Float?>(null) }; var oops by remember { mutableStateOf<String?>(null) }; var may by remember { mutableStateOf(EpisodeReader.mayLook(c)) }; var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(day, look) { all = null; all = Episode.of(read(d), zone) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { val m = EpisodeReader.mayLook(c); if (m != may) { may = m; look++ } }
    val scenes = all.orEmpty(); val show = scenes.filter { it.id !in out }; val now = show.getOrNull(at.coerceIn(0, maxOf(0, show.lastIndex)))
    val fonts = remember { EpisodeReader.fonts(c) }
    fun stop() { if (playing) { playing = false; hush() } }
    fun go(i: Int, from: Float = 0f) { at = i; s = from }
    fun turn(n: Long) { stop(); day = d.plusDays(n).toString(); oops = null }
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun film(export: Boolean) { stop(); oops = null; making = 0f; job[0] = scope.launch { try { val p = make(d, show, voice) { making = it }; done(p, export) } catch (e: CancellationException) { throw e } catch (e: Exception) { oops = e.message?.takeIf { it.length < 140 } ?: "The film couldn't be made" } finally { making = null } } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> may = r.values.all { it }; asked = true; if (may) look++ }
    BackHandler { if (making != null) job[0]?.cancel() else if (playing) stop() else onExit() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { stop() }; DisposableEffect(Unit) { onDispose { hush() } }
    val view = LocalView.current; DisposableEffect(playing || making != null) { view.keepScreenOn = playing || making != null; onDispose { view.keepScreenOn = false } }

    // Each scene stays until it is over and he has finished his line.
    if (playing && now != null) LaunchedEffect(now.id) { if (voice && now.say.isNotEmpty()) speak(now.say); val long = Episode.seconds(now); var t0 = 0L; val from = s
        while (true) { withFrameNanos { t -> if (t0 == 0L) t0 = t; val e = from + (t - t0) / 1e9f; s = if (e >= long - 0.4f && e < long + 6f && voice && talking()) long - 0.4f else if (e < long) e else minOf(maxOf(s, long - 0.4f) + 0.017f, long + 0.1f) }; if (s >= long) break }
        if (at < show.lastIndex) go(at + 1) else { playing = false; go(0, 2.6f) } }

    Column(Modifier.fillMaxSize().background(NIGHT).systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ stop(); onExit() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Spacer(Modifier.weight(1f))
            IconButton({ turn(-1) }, enabled = making == null) { Icon(Icons.Rounded.ChevronLeft, "Day before", tint = Color.White) }; Text(Journal.ago(d, today), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 96.dp)); IconButton({ turn(1) }, enabled = making == null && d < today) { Icon(Icons.Rounded.ChevronRight, "Day after", tint = if (d < today) Color.White else Color.White.copy(alpha = 0.2f)) }
            Spacer(Modifier.weight(1f)); IconButton({ voice = !voice; if (!voice) hush() }) { Icon(if (voice) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (voice) "Voice on" else "Voice off", tint = Color.White) } }
        Box(Modifier.weight(1f).padding(horizontal = 16.dp).aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(26.dp)).background(Color(0xFF0D1230)), contentAlignment = Alignment.Center) {
            if (all == null) Text("Gathering the day\u2026", color = SOFT, fontSize = 15.sp)
            else if (now == null) Column(Modifier.padding(26.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { Text("No story yet", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold); Text("A shift, a photo, a page in your journal or a moment you keep is all it takes.", color = SOFT, fontSize = 15.sp, textAlign = TextAlign.Center) }
            else { Still(now, zone, fonts, Modifier.fillMaxSize().clickable(role = Role.Button, onClickLabel = if (playing) "Stop" else "Play") { if (playing) stop() else { oops = null; if (at == 0) go(0) else go(at); playing = true } }) { s }
                if (!playing) Box(Modifier.padding(top = 190.dp).size(76.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(46.dp)) }
                if (playing) Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(14.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { show.forEachIndexed { i, x -> Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(if (i < at) 1f else if (i > at) 0f else (s / Episode.seconds(x)).coerceIn(0f, 1f)).background(Color.White)) } } } } }
        if (scenes.isNotEmpty() && !playing) LazyRow(Modifier.padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { itemsIndexed(scenes, key = { _, x -> x.id }) { _, x -> val off = x.id in out; val on = x.id == now?.id
            Box(Modifier.width(54.dp).height(96.dp).clip(RoundedCornerShape(12.dp)).background(if (on) GLOW else Color.Transparent).padding(if (on) 2.dp else 0.dp).clip(RoundedCornerShape(11.dp)).clickable(enabled = making == null, role = Role.Button, onClickLabel = if (off) "Put it back" else if (on) "Leave it out" else "Look at it") { if (off) out.remove(x.id) else if (!on) go(show.indexOf(x), Episode.seconds(x) * 0.6f) else if (show.size > 1) { out.add(x.id); go(minOf(at, show.size - 2), 2.6f) } }
                .semantics { contentDescription = x.label; stateDescription = if (off) "Left out" else "In the film" }, contentAlignment = Alignment.Center) { Still(x, zone, fonts, Modifier.fillMaxSize().alpha(if (off) 0.25f else 1f)) { Episode.seconds(x) * 0.6f }; if (off) Icon(Icons.Rounded.VisibilityOff, null, tint = Color.White) } } }
        Column(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            oops?.let { Text(it, color = Color(0xFFFFA25C), fontSize = 14.sp) }; val m = making
            if (m != null) { Text("Filming your day\u2026 ${(m * 100).toInt()}%", color = Color.White, fontSize = 15.sp); LinearProgressIndicator({ m }, Modifier.fillMaxWidth(), color = GLOW); Button({ job[0]?.cancel() }, Modifier.fillMaxWidth().height(48.dp)) { Text("Stop") } }
            else if (!playing) { if (!may) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { if (asked) c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))) else ask.launch(EpisodeReader.needs().toTypedArray()) }, verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.AddPhotoAlternate, null, tint = GLOW); Text(if (asked) "  Allow photos and videos in settings" else "  Add that day's photos and videos", color = GLOW, fontSize = 15.sp) }
                if (show.isNotEmpty()) { if (scenes.size > 1) Text("Tap a scene to see it, and again to leave it out.", color = SOFT, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ film(true) }, Modifier.weight(1f).height(54.dp)) { Text("Save film") }; Button({ film(false) }, Modifier.weight(1f).height(54.dp)) { Text("Edit first") } } } } }
    }
}

/** One scene, at whatever second it is. */
@Composable
private fun Still(x: Scene, zone: ZoneId, fonts: Pair<Typeface, Typeface>, modifier: Modifier, at: () -> Float) { val c = LocalContext.current; var pic by remember(x.id) { mutableStateOf<Bitmap?>(null) }; if (x is Scene.Picture) LaunchedEffect(x.id) { pic = EpisodeReader.picture(c, x) }
    val art = remember(x, pic) { SceneArt(x, zone, fonts.first, fonts.second, pic) }; val long = remember(x) { Episode.seconds(x) }; Canvas(modifier.clipToBounds()) { art.draw(this, at(), long) } }
