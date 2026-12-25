package app.ultimate.keeps

import app.ultimate.core.orSay
import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The moments you asked to keep, each one a living picture. */
class KeepsTool : Tool {
    override val id = "keeps"
    override val title = "Keepsakes"
    override val tagline = "Moments you saved, still beating"
    override val icon = Icons.Rounded.Favorite
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Say \u201csave this moment\u201d")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = KeepsScreen(Keeps.get(LocalContext.current), onExit, launch.query?.toLongOrNull())
}

private val SHADE = TextStyle(color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 14f))
internal fun stamp(at: Long, h24: Boolean): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).let { DateTimeFormatter.ofPattern("EEEE d MMMM yyyy").format(it) + ", " + DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a").format(it) }
/** The facts under it, each only if it is known. */
internal fun facts(k: Keepsake): List<String> = buildList {
    k.song?.let { add("\u266a $it") }; k.bpm?.let { add("\u2665 $it beats a minute") }
    listOfNotNull(k.moving?.let { if (it == "running") "Running" else "Walking" }, k.job?.let { "On $it" }).joinToString(", ").takeIf { it.isNotEmpty() }?.let { add(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeepsScreen(keeps: Keeps, onExit: () -> Unit, first: Long? = null, fixed: Long? = null, live: Boolean = true) {
    val c = LocalContext.current; val all by keeps.all.collectAsStateWithLifecycle(); var open by rememberSaveable { mutableStateOf(first?.takeIf { f -> keeps.all.value.any { it.at == f } }) }
    val snack = remember { SnackbarHostState() }; val scope = rememberCoroutineScope(); val zone = remember { ZoneId.systemDefault() }
    var now by remember { mutableLongStateOf(fixed ?: System.currentTimeMillis()) }; if (fixed == null) LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    fun take() { val k = keeps.save(); if (k != null) open = k.at else scope.launch { snack.showSnackbar(Keeps.LOST) } }
    // A place is only ever asked for here, when you tap.
    val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { take() }
    fun save() { val p = c.getSharedPreferences("keeps", Context.MODE_PRIVATE)
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && !p.getBoolean("askedPlace", false)) { p.edit().putBoolean("askedPlace", true).apply(); askPlace.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } else take() }
    fun remove(k: Keepsake) { open = null; keeps.remove(k.at); scope.launch { if (snack.showSnackbar("Moment deleted", "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == SnackbarResult.ActionPerformed) keeps.restore(k) else keeps.forget(k.at) } }

    val at = open
    if (at != null && all.any { it.at == at }) { BackHandler { open = null }; Pages(keeps, all, at, now, live, { open = null }, ::remove); return }
    BackHandler(onBack = onExit)
    Scaffold(topBar = { TopAppBar(title = { Text("Keepsakes") }, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
        LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // The sky as it is this minute: what a moment kept now would look like.
            item(span = { GridItemSpan(maxLineSpan) }) { val here = all.firstOrNull { it.lat != null }
                Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(30.dp))) {
                    KeepArt(remember(now) { Keepsake(now, lat = here?.lat, lon = here?.lon) }, Modifier.fillMaxSize(), live, orb = 0.4f)
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("This is your sky right now", style = SHADE, fontSize = 15.sp)
                        Button(::save, Modifier.widthIn(max = 420.dp).fillMaxWidth().height(54.dp)) { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(20.dp)); Text("  Save this moment", fontSize = 17.sp) }
                    }
                }
            }
            if (all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Each one keeps the time, the place, what was playing and your heart rate from your watch, whatever your phone knows right then. Say \u201csave this moment\u201d to your helper, tap Save this moment on your watch, or add the Save moment tile to your quick settings. They stay on this phone.",
                    Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(all, key = { it.at }) { k ->
                Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(26.dp)).clickable(onClickLabel = "Open") { open = k.at }) {
                    KeepArt(k, Modifier.fillMaxSize(), live, orb = 0.42f)
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)))).padding(16.dp, 22.dp, 16.dp, 12.dp)) {
                        Text(k.note.ifBlank { k.place.ifBlank { k.song ?: "A moment" } }, style = SHADE, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(listOfNotNull(KeepTalk.ago(k.at, now, zone), k.place.takeIf { it.isNotBlank() && k.note.isNotBlank() }, k.bpm?.let { "\u2665 $it" }).joinToString("  \u00b7  "), style = SHADE, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pages(keeps: Keeps, all: List<Keepsake>, at: Long, now: Long, live: Boolean, close: () -> Unit, remove: (Keepsake) -> Unit) {
    val pager = rememberPagerState(all.indexOfFirst { it.at == at }.coerceAtLeast(0)) { all.size }
    HorizontalPager(pager, Modifier.fillMaxSize().background(Color(0xFF060914)), key = { all[it].at }) { i -> val k = all[i]; Page(keeps, k, now, live && pager.settledPage == i, pager.settledPage == i, close) { remove(k) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Page(keeps: Keeps, k: Keepsake, now: Long, live: Boolean, front: Boolean, close: () -> Unit, remove: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val h24 = android.text.format.DateFormat.is24HourFormat(c)
    var held by remember { mutableStateOf(false) }; val warm by animateFloatAsState(if (held) 1f else 0f, spring(stiffness = 200f), label = "warm")
    val sound = remember(k.at) { KeepSound(c, keeps.sound(k.at)) }; var played by remember { mutableFloatStateOf(0f) }; var playing by remember { mutableStateOf(false) }; var hearing by remember { mutableStateOf<Float?>(null) }; var oops by remember { mutableStateOf<String?>(null) }
    var editing by rememberSaveable(k.at) { mutableStateOf(false) }; var note by rememberSaveable(k.at) { mutableStateOf(k.note) }; var place by rememberSaveable(k.at, k.place) { mutableStateOf(k.place) }
    // Your heartbeat from then, in your hand, for as long as you hold it.
    LaunchedEffect(held) { if (held) k.bpm?.let { Pulse.start(c, it) } else Pulse.stop(c) }
    LaunchedEffect(front) { if (!front) { sound.stop(); playing = false; held = false } }
    DisposableEffect(k.at) { onDispose { sound.stop(); Pulse.stop(c) } }
    LaunchedEffect(playing) { while (playing) { played = sound.at(); if (!sound.playing) { playing = false; played = 0f }; delay(40) } }
    fun record() { scope.launch { oops = null; hearing = 0f; val got = sound.record { hearing = it }; hearing = null; if (got == null) oops = "The microphone couldn't start. Something else may be using it." else if (got.isNotEmpty()) keeps.change(k.at) { it.copy(levels = got) } } }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) record() else oops = "Without the microphone there's no sound to keep." }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        KeepArt(if (hearing != null) k.copy(levels = sound.levels()) else k, Modifier.fillMaxSize(), live, { hearing ?: played }, { warm }, orb = 0.36f)
        Box(Modifier.align(Alignment.TopCenter).padding(top = maxHeight * 0.36f - 110.dp).size(220.dp).clip(CircleShape)
            .semantics { contentDescription = k.bpm?.let { "Hold to feel your heartbeat, $it beats a minute" } ?: "The moment" }
            .pointerInput(k.at) { detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }) })
        IconButton(close, Modifier.statusBarsPadding().padding(8.dp).background(Color.Black.copy(alpha = 0.28f), CircleShape)) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))).imePadding().navigationBarsPadding().padding(22.dp, 40.dp, 22.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (k.bpm != null && !editing) Text(if (held) "That's your heart, back then" else "Hold it to feel your heartbeat", style = SHADE, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp))
            if (editing) {
                val colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = Color.White, unfocusedLabelColor = Color.White.copy(alpha = 0.8f), focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = 0.6f), cursorColor = Color.White)
                OutlinedTextField(note, { note = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("What was happening?") }, maxLines = 4, colors = colors)
                OutlinedTextField(place, { place = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(if (k.lat != null) "Name this place (I'll know it next time)" else "Where was it?") }, singleLine = true, colors = colors)
                Button({ keeps.change(k.at) { it.copy(note = note.trim(), place = place.trim()) }; editing = false }, Modifier.fillMaxWidth()) { Text("Save") }
            } else {
                if (k.note.isNotBlank()) Text("\u201c${k.note}\u201d", style = SHADE, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(stamp(k.at, h24), style = SHADE, fontSize = if (k.note.isBlank()) 21.sp else 16.sp, fontWeight = FontWeight.SemiBold)
                if (k.place.isNotBlank()) Text(k.place, style = SHADE, fontSize = 16.sp)
                facts(k).forEach { Text(it, style = SHADE, fontSize = 15.sp) }
                if (SkyMath.height(k, ZoneId.systemDefault()) < 0) Text("Under a ${SkyMath.moonName(SkyMath.moon(k.at))}", style = SHADE, fontSize = 15.sp)
                KeepPhotos(k.at, now)
                hearing?.let { Text("Listening\u2026 ${(10 - it * 10).toInt().coerceAtLeast(0)}", style = SHADE, fontSize = 15.sp) }; oops?.let { Text(it, style = SHADE, fontSize = 14.sp) }
                FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (k.hasSound) Pill(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Stop" else "Hear it") { if (playing) { sound.stop(); playing = false; played = 0f } else if (sound.play()) playing = true else oops = "The sound couldn't be played." }
                    // Later than this it wouldn't be the sound of that moment.
                    else if (now - k.at < 10 * 60_000 && hearing == null) Pill(Icons.Rounded.Mic, "Add 10 s of sound") { if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record() else askMic.launch(Manifest.permission.RECORD_AUDIO) }
                    Pill(Icons.Rounded.Edit, if (k.note.isBlank()) "Add a few words" else "Edit") { note = k.note; place = k.place; editing = true }
                    Pill(Icons.Rounded.Share, "Share") { scope.launch { if (!share(c, k, h24)) oops = "No app here can take the picture." } }
                    if (k.lat != null && k.lon != null) Pill(Icons.Rounded.Map, "Map") { if (runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${k.lat},${k.lon}?q=${k.lat},${k.lon}"))) }.isFailure) oops = "There's no map app on this phone." }
                    Pill(Icons.Rounded.Delete, "Delete", remove)
                }
            }
        }
    }
}

@Composable private fun Pill(icon: ImageVector, label: String, onClick: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 11.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(18.dp), tint = Color.White); Text(label, color = Color.White, fontSize = 14.sp) }

/** Your heartbeat as taps: the two thumps, over and over. */
internal object Pulse {
    fun pattern(bpm: Int): Pair<LongArray, IntArray> { val whole = 60_000L / bpm.coerceIn(30, 220); val gap = minOf(120L, whole / 4); return longArrayOf(0, 34, gap, 24, (whole - 58 - gap).coerceAtLeast(20)) to intArrayOf(0, 220, 0, 120, 0) }
    private fun of(c: Context): Vibrator? = c.getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() }
    fun start(c: Context, bpm: Int) { val (t, a) = pattern(bpm); runCatching { of(c)?.vibrate(VibrationEffect.createWaveform(t, a, 0)) } }
    fun stop(c: Context) { runCatching { of(c)?.cancel() } }
}

/** Ten seconds of a moment's sound: recorded only while you watch it being recorded, played from the app's own storage. */
internal class KeepSound(private val c: Context, private val file: File) {
    private var rec: MediaRecorder? = null; private var player: MediaPlayer? = null; private val heard = ArrayList<Int>()
    val playing get() = runCatching { player?.isPlaying }.getOrNull() == true
    fun levels(): List<Int> = heard.toList()
    fun at(): Float = runCatching { player?.let { it.currentPosition / it.duration.toFloat() } }.getOrNull() ?: 0f

    /** How loud it was, ten times a second; empty when it was stopped, null when the microphone wouldn't start. */
    suspend fun record(tell: (Float) -> Unit): List<Int>? {
        stop(); heard.clear(); val part = File(file.path + ".part")
        @Suppress("DEPRECATION") val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(c) else MediaRecorder()
        if (runCatching { r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); r.setAudioSamplingRate(44_100); r.setAudioEncodingBitRate(128_000); r.setOutputFile(part.path); r.prepare(); r.start() }.isFailure) { r.release(); part.delete(); return null }
        rec = r; var whole = false
        try { for (i in 1..100) { delay(100); if (rec == null) return emptyList(); heard += (kotlin.math.sqrt(r.maxAmplitude / 32_767f) * 100).toInt().coerceIn(0, 100); tell(i / 100f) }; whole = true }
        finally { if (rec != null) { rec = null; if (runCatching { r.stop() }.isFailure) whole = false; r.release() }; if (!whole) part.delete() }
        return withContext(Dispatchers.IO) { if (part.renameTo(file)) heard.toList() else null }
    }
    fun play(): Boolean { stop(); return runCatching { player = MediaPlayer().apply { setDataSource(file.path); prepare(); start() } }.isSuccess }
    fun stop() { rec?.let { r -> rec = null; runCatching { r.stop() }; r.release(); File(file.path + ".part").delete() }; player?.let { runCatching { it.stop() }; it.release() }; player = null }
}

/** Photos and glasses pictures taken within ten minutes of it, looked up each time, so ones that arrive later join too. */
@Composable
private fun KeepPhotos(at: Long, now: Long) {
    val c = LocalContext.current; val need = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    var may by remember { mutableStateOf(c.checkSelfPermission(need) == PackageManager.PERMISSION_GRANTED) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it }
    var found by remember(at) { mutableStateOf<List<Pair<Uri, Bitmap>>>(emptyList()) }
    if (may) LaunchedEffect(at, now) { found = withContext(Dispatchers.IO) { runCatching { photos(c, at) }.getOrDefault(emptyList()) } }
    if (!may) Pill(Icons.Rounded.PhotoLibrary, "Show photos from around then") { ask.launch(need) }
    else if (found.isNotEmpty()) LazyRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(found, key = { it.first.toString() }) { (u, b) ->
        Image(b.asImageBitmap(), "A photo from around then", Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).clickable { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.orSay(c) }, contentScale = ContentScale.Crop) } }
}
private fun photos(c: Context, at: Long): List<Pair<Uri, Bitmap>> {
    val near = 10 * 60_000L; val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    return c.contentResolver.query(base, arrayOf(MediaStore.Images.Media._ID), "${MediaStore.Images.Media.DATE_TAKEN} BETWEEN ? AND ? AND ${MediaStore.Images.Media.RELATIVE_PATH} NOT LIKE '%Screenshots%'", arrayOf("${at - near}", "${at + near}"), "${MediaStore.Images.Media.DATE_TAKEN} ASC")?.use { q ->
        generateSequence { if (q.moveToNext()) q.getLong(0) else null }.take(12).toList() }.orEmpty().mapNotNull { id -> val u = android.content.ContentUris.withAppendedId(base, id); runCatching { u to c.contentResolver.loadThumbnail(u, android.util.Size(320, 320), null) }.getOrNull() }
}

private suspend fun share(c: Context, k: Keepsake, h24: Boolean): Boolean = runCatching {
    val f = withContext(Dispatchers.Default) { val b = KeepCard.draw(k, stamp(k.at, h24), listOfNotNull(k.place.takeIf { it.isNotBlank() }) + facts(k)); File(File(c.cacheDir, "exports").apply { mkdirs() }, "moment.png").also { o -> o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() } }
    val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, u) }, null))
}.isSuccess
